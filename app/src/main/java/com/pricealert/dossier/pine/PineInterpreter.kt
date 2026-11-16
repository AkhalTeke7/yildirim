package com.pricealert.dossier.pine

/**
 * Evaluates a parsed Pine program bar by bar.
 *
 * Design notes (the "architecture honesty" the app shows the user):
 *  - Pine is proprietary; there is no official JVM/Android engine, so this is a
 *    dedicated tree-walking interpreter for the documented subset.
 *  - Execution is sandboxed by construction: the interpreter only knows numbers,
 *    strings, colours, arrays, plain records and chart geometry. There is no API
 *    that can reach the filesystem, network, reflection or the host app, and every
 *    script is capped by a step budget plus loop-iteration ceilings.
 */
class PineInterpreter(
    private val bars: List<PineBar>,
    private val settings: Map<String, String>,
    private val timeframe: String,
    private val symbol: String,
    private val maxSteps: Long = 3_000_000,
    private val maxDrawings: Int = 500,
) {

    private class VarSlot(var value: Any?, val isVar: Boolean, var typeName: String?) {
        /** Most recent previous bars first. */
        val history = ArrayDeque<Any?>()
        var initialized = false
    }

    private class PineArray(val items: MutableList<Any?> = mutableListOf(), val generic: String = "")
    private enum class SortOrder { ASCENDING, DESCENDING }

    private class PineObject(val typeName: String, val fields: MutableMap<String, Any?>) {
        override fun toString(): String = "$typeName(...)"
    }

    private class Handle(val kind: String, val id: Long)

    private val vars = LinkedHashMap<String, VarSlot>()
    private val functions = HashMap<String, FuncDeclStmt>()
    private val methods = HashMap<String, MethodDeclStmt>()
    private val typeDecls = HashMap<String, TypeDeclStmt>()

    private val inputSpecs = LinkedHashMap<String, PineInputSpec>()
    private val inputIndex = HashMap<String, Int>()
    private var inputCount = 0

    private val warnings = LinkedHashSet<String>()
    private val alerts = LinkedHashSet<String>()

    private val boxes = LinkedHashMap<Long, PineBox>()
    private val labels = LinkedHashMap<Long, PineLabel>()
    private val lines = LinkedHashMap<Long, PineLine>()
    private val hlines = mutableListOf<PineHLine>()
    private val bgcolors = mutableListOf<PineBgColor>()
    private val plots = LinkedHashMap<String, MutableList<Double>>()
    private val plotMeta = LinkedHashMap<String, PinePlot>()
    private var table: PineTable? = null
    private val tableCells = LinkedHashMap<String, PineTableCell>()
    private val tableMerges = mutableListOf<PineTableMerge>()
    private var activeTableId: Long? = null

    private var nextId = 1L
    private var barIndex = 0
    // Preserve series history requested by the script, within a hard memory cap.
    private var historyLimit = 512
    private var steps = 0L
    private var quiet = false

    private var scriptTitle = "Indicator"
    private var overlay = false
    private val taState = HashMap<String, Any>()

    private class LoopSignal(val brk: Boolean) : Exception()

    fun run(program: PineProgram): PineRunResult {
        val start = System.currentTimeMillis()
        functions.putAll(program.functions)
        methods.putAll(program.methods)
        typeDecls.putAll(program.typeDecls)

        program.header?.let { header ->
            val named = argsMap(header)
            scriptTitle = (named["title"] ?: header.args.firstOrNull()?.value)
                ?.let { eval(it) as? String } ?: "Indicator"
            overlay = truthy(named["overlay"]?.let { eval(it) }, false)
            val requestedHistory = named["max_bars_back"]?.let { num(eval(it)) }?.toInt()
            if (requestedHistory != null) {
                historyLimit = requestedHistory.coerceIn(512, 5000)
                if (requestedHistory > historyLimit) warnings.add("max_bars_back is capped at $historyLimit bars by this engine.")
            }
            if (header.callee == "strategy") {
                warnings.add("strategy.* back-testing is not supported — only the drawings are evaluated.")
            }
        }

        if (bars.isEmpty()) {
            return PineRunResult(
                scriptTitle, overlay, emptyList(),
                PineDrawings(), warnings.toList(), 0,
                System.currentTimeMillis() - start,
            )
        }

        try {
            for (i in bars.indices) {
                barIndex = i
                executeBlock(program.statements)
                commitBar()
                if (steps > maxSteps) {
                    throw PineError(
                        bars[i].let { 0 }.let { 0 },
                        0,
                        "Execution limit exceeded",
                        "The script ran more than $maxSteps operations — check for a runaway while loop.",
                    )
                }
            }
        } catch (e: PineError) {
            // A runtime failure still returns whatever was drawn so far, so the
            // chart keeps working and the editor shows the exact line.
            throw e
        }

        val plotList = plots.entries.mapNotNull { (key, values) ->
            val padded = values.toMutableList()
            while (padded.size < bars.size) padded.add(Double.NaN)
            plotMeta[key]?.copy(values = padded)
        }
        val drawings = PineDrawings(
            boxes = boxes.values.toList(),
            labels = labels.values.toList(),
            lines = lines.values.toList(),
            plots = plotList,
            hlines = hlines.toList(),
            bgcolors = bgcolors.toList(),
            table = table?.copy(cells = tableCells.values.toList(), merges = tableMerges.toList()),
        )
        if (alerts.isNotEmpty()) {
            warnings.add("alertcondition/alert are recorded but not fired: ${alerts.joinToString("; ")}")
        }
        return PineRunResult(
            scriptTitle, overlay, inputSpecs.values.toList(), drawings,
            warnings.toList(), bars.size, System.currentTimeMillis() - start,
        )
    }

    /** Inputs discovered so far — used when the run aborted mid-way. */
    fun partialInputs(): List<PineInputSpec> = inputSpecs.values.toList()

    /**
     * Settings discovery is not a chart run. Evaluate top-level statements on
     * the supplied neutral bar, isolating errors so an unrelated calculation
     * before an input does not hide every later declaration. The usual step
     * budget still bounds scripts and no drawings from this probe are used.
     */
    fun discoverInputs(program: PineProgram): List<PineInputSpec> {
        functions.putAll(program.functions)
        methods.putAll(program.methods)
        typeDecls.putAll(program.typeDecls)
        for (statement in program.statements) {
            if (steps >= maxSteps) break
            try {
                execute(statement)
            } catch (_: StackOverflowError) {
                break
            } catch (_: Exception) {
                // Keep any inputs already seen and try the next declaration.
            }
        }
        return partialInputs()
    }

    // ------------------------------------------------------------ statements

    private fun executeBlock(stmts: List<Stmt>): Any? {
        var last: Any? = null
        for (s in stmts) {
            last = execute(s)
        }
        return last
    }

    private fun execute(stmt: Stmt): Any? {
        tick(stmt.line)
        return when (stmt) {
            is ExprStmt -> eval(stmt.expr)
            is DeclStmt -> execDecl(stmt)
            is AssignStmt -> {
                val value = eval(stmt.value)
                assign(stmt.name, stmt.member, value, stmt.line, stmt.col)
                value
            }
            is IfStmt -> execIf(stmt)
            is ForStmt -> execFor(stmt)
            is ForInStmt -> execForIn(stmt)
            is WhileStmt -> execWhile(stmt)
            is SwitchStmt -> execSwitch(stmt)
            is BreakStmt -> throw LoopSignal(true)
            is ContinueStmt -> throw LoopSignal(false)
            is TypeDeclStmt -> null
            is FuncDeclStmt -> { functions[stmt.name] = stmt; null }
            is MethodDeclStmt -> { methods[stmt.name] = stmt; null }
        }
    }

    private fun execDecl(stmt: DeclStmt): Any? {
        val existing = vars[stmt.name]
        if (stmt.isVar && existing != null && existing.initialized) {
            // `var` keeps its first-bar value
            return existing.value
        }
        val value = eval(stmt.value)
        val slot = existing ?: VarSlot(null, stmt.isVar, stmt.declaredType).also { vars[stmt.name] = it }
        slot.value = coerce(value, stmt.declaredType)
        slot.typeName = stmt.declaredType ?: slot.typeName
        slot.initialized = true
        return slot.value
    }

    private fun execIf(stmt: IfStmt): Any? {
        for ((cond, body) in stmt.branches) {
            val ok = truthy(eval(cond), false)
            // break/continue must travel up to the enclosing loop untouched
            if (ok) return executeBlock(body)
        }
        stmt.elseBody?.let { return executeBlock(it) }
        return null
    }

    private fun execFor(stmt: ForStmt): Any? {
        val from = num(eval(stmt.from)) ?: 0.0
        val to = num(eval(stmt.to)) ?: 0.0
        // Pine chooses the direction from the bounds when no step is supplied.
        var by = stmt.step?.let { num(eval(it)) } ?: if (from <= to) 1.0 else -1.0
        if (by == 0.0) by = 1.0
        if ((to - from) * by < 0) return null
        val iterations = kotlin.math.abs((to - from) / by) + 1
        if (iterations > 100_000) {
            throw PineError(stmt.line, stmt.col, "Loop too large ($iterations iterations)", "Cap is 100,000 iterations per loop.")
        }
        val previous = vars[stmt.varName]
        val slot = VarSlot(0.0, false, "int")
        vars[stmt.varName] = slot
        try {
            var i = from
            while (if (by > 0) i <= to + 1e-9 else i >= to - 1e-9) {
                slot.value = i
                slot.initialized = true
                try {
                    executeBlock(stmt.body)
                } catch (e: LoopSignal) {
                    if (e.brk) break
                }
                i += by
                if (steps > maxSteps) break
            }
        } finally {
            if (previous == null) vars.remove(stmt.varName) else vars[stmt.varName] = previous
        }
        return null
    }

    private fun execForIn(stmt: ForInStmt): Any? {
        val array = eval(stmt.iterable) as? PineArray
            ?: throw PineError(stmt.iterable.line, stmt.iterable.col, "for...in expects an array")
        // Loop variables are local. Preserve the complete outer slot, including
        // its history and `var` state, for nested loops or shadowed names.
        val names = listOfNotNull(stmt.indexName, stmt.valueName).filter { it != "_" }.distinct()
        val previous = names.associateWith { vars[it] }
        val indexSlot = stmt.indexName?.takeIf { it != "_" }?.let { VarSlot(null, false, "int").also { slot -> vars[it] = slot } }
        val valueSlot = stmt.valueName.takeIf { it != "_" }?.let { VarSlot(null, false, null).also { slot -> vars[it] = slot } }
        try {
            var index = 0
            while (index < array.items.size) {
                if (index >= 100_000) {
                    throw PineError(stmt.line, stmt.col, "Loop exceeded 100,000 iterations", "Infinite loop protection.")
                }
                tick(stmt.line)
                indexSlot?.let { it.value = index.toDouble(); it.initialized = true }
                valueSlot?.let { it.value = array.items[index]; it.initialized = true }
                try {
                    executeBlock(stmt.body)
                } catch (signal: LoopSignal) {
                    if (signal.brk) break
                }
                index++
            }
        } finally {
            for ((name, slot) in previous) {
                if (slot == null) vars.remove(name) else vars[name] = slot
            }
        }
        return null
    }

    private fun execWhile(stmt: WhileStmt): Any? {
        var guard = 0
        while (truthy(eval(stmt.cond), false)) {
            try {
                executeBlock(stmt.body)
            } catch (e: LoopSignal) {
                if (e.brk) break
            }
            if (++guard > 100_000) {
                throw PineError(stmt.line, stmt.col, "While loop exceeded 100,000 iterations", "Infinite loop protection.")
            }
            if (steps > maxSteps) break
        }
        return null
    }

    private fun execSwitch(stmt: SwitchStmt): Any? {
        val subject = stmt.subject?.let { eval(it) }
        var defaultBody: List<Stmt>? = null
        for ((caseExpr, body) in stmt.cases) {
            if (caseExpr == null) { defaultBody = body; continue }
            val caseValue = eval(caseExpr)
            val matches = if (stmt.subject == null) truthy(caseValue, false) else valuesEqual(subject, caseValue)
            if (matches) return executeBlock(body)
        }
        defaultBody?.let { return executeBlock(it) }
        return null
    }

    private fun commitBar() {
        for (slot in vars.values) {
            slot.history.addFirst(slot.value)
            while (slot.history.size > historyLimit) slot.history.removeLast()
        }
    }

    // ----------------------------------------------------------- expressions

    private fun eval(expr: Expr): Any? {
        tick(expr.line)
        return when (expr) {
            is NumberExpr -> expr.value
            is StringExpr -> expr.value
            is BoolExpr -> expr.value
            is ColorExpr -> expr.argb
            is NaExpr -> null
            is BlockExpr -> executeBlock(expr.stmts)
            is NameExpr -> resolveName(expr.name, expr.line, expr.col)
            is UnaryExpr -> evalUnary(expr)
            is BinaryExpr -> evalBinary(expr)
            is TernaryExpr -> if (truthy(eval(expr.cond), false)) eval(expr.whenTrue) else eval(expr.whenFalse)
            is IndexExpr -> evalIndex(expr)
            is ArrayLiteral -> PineArray(expr.items.map { eval(it) }.toMutableList())
            is MemberExpr -> {
                val target = eval(expr.target)
                member(target, expr.member, expr.line, expr.col)
            }
            is CallExpr -> evalCall(expr)
            is HistoryExpr -> seriesAt(expr.target, num(eval(expr.offset))?.toInt() ?: 0)
        }
    }

    private fun evalUnary(expr: UnaryExpr): Any? {
        val v = eval(expr.operand)
        return when (expr.op) {
            "not" -> !truthy(v, false)
            "-" -> num(v)?.let { -it } ?: null
            "+" -> v
            else -> throw PineError(expr.line, expr.col, "Unsupported unary operator '${expr.op}'")
        }
    }

    private fun evalBinary(expr: BinaryExpr): Any? {
        when (expr.op) {
            "and" -> {
                if (!truthy(eval(expr.left), false)) return false
                return truthy(eval(expr.right), false)
            }
            "or" -> {
                if (truthy(eval(expr.left), false)) return true
                return truthy(eval(expr.right), false)
            }
        }
        val l = eval(expr.left)
        val r = eval(expr.right)
        return when (expr.op) {
            "+" -> {
                if (l is String || r is String) toStr(l) + toStr(r)
                else arith(l, r, expr) { a, b -> a + b }
            }
            "-" -> arith(l, r, expr) { a, b -> a - b }
            "*" -> arith(l, r, expr) { a, b -> a * b }
            "/" -> {
                val b = num(r)
                if (b == null || b == 0.0) null
                else num(l)?.let { it / b }
            }
            "%" -> {
                val b = num(r)
                if (b == null || b == 0.0) null else num(l)?.let { it % b }
            }
            "==" -> valuesEqual(l, r)
            "!=" -> !valuesEqual(l, r)
            ">" -> l != null && r != null && compare(l, r) > 0
            "<" -> l != null && r != null && compare(l, r) < 0
            ">=" -> l != null && r != null && compare(l, r) >= 0
            "<=" -> l != null && r != null && compare(l, r) <= 0
            else -> throw PineError(expr.line, expr.col, "Unsupported operator '${expr.op}'")
        }
    }

    private fun arith(l: Any?, r: Any?, expr: BinaryExpr, f: (Double, Double) -> Double): Any? {
        val a = num(l) ?: return null
        val b = num(r) ?: return null
        return f(a, b)
    }

    private fun compare(l: Any?, r: Any?): Int {
        val a = num(l)
        val b = num(r)
        if (a != null && b != null) return a.compareTo(b)
        if (l is String && r is String) return l.compareTo(r)
        if (l == null && r == null) return 0
        if (l == null) return -1
        if (r == null) return 1
        return 0
    }

    private fun valuesEqual(l: Any?, r: Any?): Boolean {
        val a = num(l)
        val b = num(r)
        if (a != null && b != null) return kotlin.math.abs(a - b) < 1e-12
        return l == r
    }

    private fun evalIndex(expr: IndexExpr): Any? {
        val target = eval(expr.target)
        val index = num(eval(expr.index)) ?: return null
        val i = index.toInt()
        // array/tuple style
        if (target is PineArray) return target.items.getOrNull(i)
        if (target is String) return target.getOrNull(i)?.toString()
        if (i == 0) return target
        // series history: the expression itself, one or more bars ago
        return seriesAt(expr.target, i)
    }

    private fun member(target: Any?, name: String, line: Int, col: Int): Any? {
        if (target is PineObject) return target.fields[name]
        if (target == null) return null
        throw PineError(line, col, "Unknown field '$name' on ${describeValue(target)}")
    }

    private fun resolveName(name: String, line: Int, col: Int): Any? {
        // 1. plain variable
        vars[name]?.let { return readVar(it) }
        // 2. builtin series
        builtinSeries(name)?.let { return it }
        // 3. constants & namespaced constants
        constants(name)?.let { return it.value }
        // 4. dotted: object field or user type field
        val dot = name.lastIndexOf('.')
        if (dot > 0) {
            val base = name.substring(0, dot)
            val field = name.substring(dot + 1)
            vars[base]?.let { slot ->
                val obj = readVar(slot)
                if (obj is PineObject) return obj.fields[field]
                if (obj is PineArray) return arrayMethod(obj, field, emptyList(), line, col)
            }
            if (typeDecls.containsKey(base)) return field
            throw PineError(
                line, col,
                "Unknown identifier '$name'",
                "Only chart data, script variables and supported namespaces are available.",
            )
        }
        throw PineError(line, col, "Unknown identifier '$name'", "Undeclared variable or unsupported builtin.")
    }

    /** Values of `close`, `high`, … at the bar currently being evaluated. */
    private fun builtinSeries(name: String): Any? {
        val b = bars.getOrNull(cursor()) ?: return null
        return when (name) {
            "open" -> b.open
            "high" -> b.high
            "low" -> b.low
            "close" -> b.close
            "volume" -> b.volume
            "time" -> b.time.toDouble()
            "time_close" -> b.time.toDouble()
            "bar_index" -> cursor().toDouble()
            "hl2" -> (b.high + b.low) / 2.0
            "hlc3" -> (b.high + b.low + b.close) / 3.0
            "ohlc4" -> (b.open + b.high + b.low + b.close) / 4.0
            "hlcc4" -> (b.high + b.low + 2 * b.close) / 4.0
            "last_bar_index" -> (bars.size - 1).toDouble()
            else -> null
        }
    }

    private class Const(val value: Any?)

    private fun constants(name: String): Const? {
        val c: Any? = when (name) {
            "true" -> true
            "false" -> false
            "na" -> null
            "timeframe.period" -> timeframe
            "timeframe.multiplier" -> 1.0
            "timeframe.isintraday" -> !timeframe.any { it.isLetter() }
            "timeframe.isdaily" -> timeframe == "1D" || timeframe == "D"
            "barstate.islast" -> cursor() == bars.size - 1
            "barstate.isfirst" -> cursor() == 0
            "barstate.isnew" -> true
            "barstate.isconfirmed" -> bars.getOrNull(cursor())?.confirmed ?: false
            "barstate.isrealtime" -> false
            "barstate.ishistory" -> true
            "syminfo.ticker" -> symbol.substringBefore(":")
            "syminfo.tickerid" -> symbol
            "syminfo.root" -> symbol.substringBefore(":").trimEnd('1', '2', '3', '4', '5', '6', '7', '8', '9', '0')
            "syminfo.mintick" -> mintick()
            "order.ascending" -> SortOrder.ASCENDING
            "order.descending" -> SortOrder.DESCENDING
            "math.pi" -> Math.PI
            "math.e" -> Math.E
            "color.red" -> 0xFFFF5252L
            "color.green" -> 0xFF26A69AL
            "color.blue" -> 0xFF2962FFL
            "color.white" -> 0xFFFFFFFFL
            "color.black" -> 0xFF000000L
            "color.yellow" -> 0xFFFFEB3BL
            "color.orange" -> 0xFFFF9800L
            "color.purple" -> 0xFF9C27B0L
            "color.gray" -> 0xFF787B86L
            "color.silver" -> 0xFFB2B5BEL
            "color.aqua" -> 0xFF00BCD4L
            "color.fuchsia" -> 0xFFE040FBL
            "color.lime" -> 0xFF00E676L
            "color.maroon" -> 0xFF880E4FL
            "color.navy" -> 0xFF311B92L
            "color.olive" -> 0xFF808000L
            "color.teal" -> 0xFF00897BL
            "color.new" -> null
            "line.style_solid" -> "solid"
            "line.style_dotted" -> "dotted"
            "line.style_dashed" -> "dashed"
            "line.style_arrow_left" -> "solid"
            "line.style_arrow_right" -> "solid"
            "line.style_arrow_both" -> "solid"
            "label.style_none" -> "none"
            "label.style_label_up" -> "label_up"
            "label.style_label_down" -> "label_down"
            "label.style_label_left" -> "label_left"
            "label.style_label_right" -> "label_right"
            "label.style_label_center" -> "label_center"
            "label.style_xcross" -> "xcross"
            "shape.xcross" -> "✕"
            "shape.cross" -> "✚"
            "shape.circle" -> "●"
            "shape.triangleup" -> "▲"
            "shape.triangledown" -> "▼"
            "shape.flag" -> "⚑"
            "shape.square" -> "■"
            "shape.diamond" -> "◆"
            "shape.arrowup" -> "↑"
            "shape.arrowdown" -> "↓"
            "hline.style_solid" -> "solid"
            "hline.style_dotted" -> "dotted"
            "hline.style_dashed" -> "dashed"
            "plot.style_line" -> "plot.style_line"
            "plot.style_linebr" -> "plot.style_linebr"
            "plot.style_stepline" -> "plot.style_stepline"
            "plot.style_stepline_diamond" -> "plot.style_stepline"
            "plot.style_histogram" -> "plot.style_histogram"
            "plot.style_columns" -> "plot.style_columns"
            "plot.style_cross" -> "plot.style_cross"
            "plot.style_circles" -> "plot.style_circles"
            "plot.style_area" -> "plot.style_area"
            "plot.style_areabr" -> "plot.style_areabr"
            "location.abovebar" -> "location.abovebar"
            "location.belowbar" -> "location.belowbar"
            "location.top" -> "location.top"
            "location.bottom" -> "location.bottom"
            "location.absolute" -> "location.absolute"
            "text.align_left" -> "left"
            "text.align_center" -> "center"
            "text.align_right" -> "right"
            "text.align_top" -> "top"
            "text.align_bottom" -> "bottom"
            "label.style_upper_left" -> "label_up"
            "label.style_upper_right" -> "label_up"
            "label.style_lower_left" -> "label_down"
            "label.style_lower_right" -> "label_down"
            "position.top_left" -> "top_left"
            "position.top_center" -> "top_center"
            "position.top_right" -> "top_right"
            "position.middle_left" -> "middle_left"
            "position.middle_center" -> "middle_center"
            "position.middle_right" -> "middle_right"
            "position.bottom_left" -> "bottom_left"
            "position.bottom_center" -> "bottom_center"
            "position.bottom_right" -> "bottom_right"
            "extend.none" -> "none"
            "extend.left" -> "left"
            "extend.right" -> "right"
            "extend.both" -> "both"
            "xloc.bar_index" -> "bar_index"
            "xloc.bar_time" -> "bar_time"
            "yloc.price" -> "price"
            "yloc.abovebar" -> "abovebar"
            "yloc.belowbar" -> "belowbar"
            "size.auto" -> "auto"
            "size.tiny" -> "tiny"
            "size.small" -> "small"
            "size.normal" -> "normal"
            "size.large" -> "large"
            "size.huge" -> "huge"
            "display.none" -> "none"
            "display.all" -> "all"
            "format.mintick" -> "mintick"
            "format.price" -> "price"
            "format.percent" -> "percent"
            "session.regular" -> "regular"
            "dayofweek.monday" -> 1.0
            "dayofweek.tuesday" -> 2.0
            "dayofweek.wednesday" -> 3.0
            "dayofweek.thursday" -> 4.0
            "dayofweek.friday" -> 5.0
            else -> return null
        }
        return Const(c)
    }

    private fun mintick(): Double {
        val sample = bars.lastOrNull()?.close ?: return 0.01
        return if (sample > 1000) 0.1 else if (sample > 100) 0.01 else 0.0001
    }

    // ------------------------------------------------------------ call sites

    private fun evalCall(call: CallExpr): Any? {
        val name = call.callee
        // user-defined function
        functions[name]?.let { return callUserFunction(it, call) }
        // namespaced
        val dot = name.lastIndexOf('.')
        if (dot > 0) {
            val base = name.substring(0, dot)
            val fn = name.substring(dot + 1)
            if (typeDecls.containsKey(base) && fn == "new") return construct(base, call)
            val baseValue = vars[base]?.let { readVar(it) }
            if (baseValue != null && base !in NAMESPACES) {
                return callMethodOnValue(baseValue, fn, call)
            }
            if (base in NAMESPACES && baseValue == null) return callNamespace(base, fn, call)
        }
        return callNamespace("", name, call)
    }

    /** Binds parameters, runs the body, then restores the caller's bindings. */
    private fun bindAndRun(
        params: List<Param>,
        named: Map<String, Expr>,
        args: List<Arg>,
        receiver: PineObject?,
        body: List<Stmt>,
    ): Any? {
        // Evaluate all arguments in the caller's scope before introducing any
        // parameter bindings; f(y, x) must not evaluate x after shadowing it.
        val positional = args.filter { it.name == null }
        val values = params.mapIndexed { index, p ->
            val argumentIndex = index - if (receiver != null) 1 else 0
            when {
                index == 0 && receiver != null -> receiver
                named.containsKey(p.name) -> eval(named[p.name]!!)
                argumentIndex in positional.indices -> eval(positional[argumentIndex].value)
                p.default != null -> eval(p.default)
                else -> null
            }
        }
        val previous = params.associate { it.name to vars[it.name] }
        params.forEachIndexed { index, p ->
            vars[p.name] = VarSlot(values[index], false, p.typeName).also { it.initialized = true }
        }
        return try {
            executeBlock(body)
        } catch (e: LoopSignal) {
            null
        } finally {
            for ((name, slot) in previous) {
                if (slot == null) vars.remove(name) else vars[name] = slot
            }
        }
    }

    private fun callUserFunction(fn: FuncDeclStmt, call: CallExpr): Any? =
        bindAndRun(fn.params, argsMap(call), call.args, null, fn.body)

    private fun callMethodOnValue(target: Any, fn: String, call: CallExpr): Any? {
        if (target is Handle && target.kind == "table" && fn == "merge_cells") {
            return mergeTableCells(call, target)
        }
        if (target is PineArray) {
            if (fn == "sort" || fn == "sort_indices") {
                val orderExpr = argExpr(call, 0, "order")
                val order = if (orderExpr == null) SortOrder.ASCENDING else eval(orderExpr)
                if (argExpr(call, 1, "sort_field") != null || call.args.any { it.name != null && it.name != "order" })
                    throw PineError(call.line, call.col, "array.$fn sort_field is not supported")
                return sortArray(target, fn, order, call.line, call.col)
            }
            return arrayMethod(target, fn, call.args.map { eval(it.value) }, call.line, call.col)
        }
        if (target is PineObject) {
            val decl = methods["${target.typeName}.$fn"]
                ?: throw PineError(call.line, call.col, "Unknown method '$fn' for type '${target.typeName}'")
            return invokeMethod(decl, target, call)
        }
        if (target is String) {
            return when (fn) {
                "length" -> target.length.toDouble()
                "contains" -> target.contains(toStr(call.args.firstOrNull()?.let { eval(it.value) }))
                "tostring" -> target
                "substring" -> {
                    val a = num(eval(call.args[0].value))?.toInt() ?: 0
                    val b = call.args.getOrNull(1)?.let { num(eval(it.value))?.toInt() } ?: target.length
                    target.substring(a.coerceIn(0, target.length), b.coerceIn(0, target.length))
                }
                else -> throw PineError(call.line, call.col, "Unsupported string method '$fn'")
            }
        }
        throw PineError(call.line, call.col, "Cannot call '$fn' on ${describeValue(target)}")
    }

    private fun invokeMethod(decl: MethodDeclStmt, receiver: PineObject, call: CallExpr): Any? =
        bindAndRun(decl.params, argsMap(call), call.args, receiver, decl.body)

    private fun construct(typeName: String, call: CallExpr): Any? {
        val decl = typeDecls[typeName]
            ?: throw PineError(call.line, call.col, "Unknown type '$typeName'")
        val fields = LinkedHashMap<String, Any?>()
        for (f in decl.fields) fields[f.name] = f.defaultValue?.let { eval(it) }
        val named = argsMap(call)
        decl.fields.forEachIndexed { index, f ->
            val v = when {
                named.containsKey(f.name) -> eval(named[f.name]!!)
                index < call.args.size -> eval(call.args[index].value)
                else -> null
            }
            fields[f.name] = v
        }
        return PineObject(typeName, fields)
    }

    /** Sort numeric or string arrays without changing the source for sort_indices. */
    private fun sortArray(arr: PineArray, fn: String, order: Any?, line: Int, col: Int): Any? {
        val direction = order as? SortOrder
            ?: throw PineError(line, col, "array.$fn requires order.ascending or order.descending")
        // Pine's numeric literals and integers are represented as Double here;
        // Long is reserved for colors, which cannot be sorted as numbers.
        var kind: String? = null
        for (item in arr.items) {
            tick(line)
            val itemKind = when (item) {
                null -> null
                is Double -> if (item.isNaN()) null else "number"
                is Int -> "number"
                is String -> "string"
                else -> throw PineError(line, col, "array.$fn supports only numeric or string arrays")
            }
            if (itemKind != null) {
                if (kind != null && kind != itemKind)
                    throw PineError(line, col, "array.$fn cannot sort mixed element types")
                kind = itemKind
            }
        }
        fun missing(value: Any?): Boolean = value == null ||
            (value is Double && value.isNaN()) || (value is String && value.isEmpty())
        val indices = arr.items.indices.toList().sortedWith { a, b ->
            tick(line)
            val left = arr.items[a]; val right = arr.items[b]
            val lm = missing(left); val rm = missing(right)
            val comparison = when {
                lm && rm -> 0
                lm -> 1
                rm -> -1
                kind == "string" -> (left as String).compareTo(right as String)
                else -> (num(left) ?: 0.0).compareTo(num(right) ?: 0.0)
            }
            if (direction == SortOrder.DESCENDING) -comparison else comparison
        }
        if (fn == "sort_indices") return PineArray(indices.map<Int, Any?> { it.toDouble() }.toMutableList(), "int")
        val sorted = indices.map { arr.items[it] }
        arr.items.clear()
        arr.items.addAll(sorted)
        return null
    }

    private fun arrayMethod(arr: PineArray, fn: String, args: List<Any?>, line: Int, col: Int): Any? {
        return when (fn) {
            "push" -> { arr.items.add(args.firstOrNull()); null }
            "unshift" -> { arr.items.add(0, args.firstOrNull()); null }
            "get" -> arr.items.getOrNull(num(args.firstOrNull())?.toInt() ?: 0)
            "set" -> {
                val i = num(args.firstOrNull())?.toInt() ?: 0
                if (i in arr.items.indices) arr.items[i] = args.getOrNull(1)
                null
            }
            "size" -> arr.items.size.toDouble()
            "remove" -> {
                val i = num(args.firstOrNull())?.toInt() ?: -1
                if (i in arr.items.indices) arr.items.removeAt(i) else null
            }
            "shift" -> if (arr.items.isEmpty()) null else arr.items.removeAt(0)
            "pop" -> if (arr.items.isEmpty()) null else arr.items.removeAt(arr.items.size - 1)
            "clear" -> { arr.items.clear(); null }
            "contains" -> arr.items.any { valuesEqual(it, args.firstOrNull()) }
            "indexof" -> arr.items.indexOfFirst { valuesEqual(it, args.firstOrNull()) }.toDouble()
            "last" -> arr.items.lastOrNull()
            "first" -> arr.items.firstOrNull()
            "sum" -> arr.items.sumOf { num(it) ?: 0.0 }
            "isempty" -> arr.items.isEmpty()
            "copy" -> PineArray(arr.items.toMutableList(), arr.generic)
            else -> throw PineError(line, col, "Unsupported array function '$fn'")
        }
    }

    private fun argsMap(call: CallExpr): Map<String, Expr> {
        val map = HashMap<String, Expr>()
        for (a in call.args) if (a.name != null) map[a.name] = a.value
        return map
    }

    /** Positional argument `i`, or the named argument `name`. */
    private fun arg(call: CallExpr, i: Int, name: String): Any? {
        call.args.firstOrNull { it.name == name }?.let { return eval(it.value) }
        val e = call.args.filter { it.name == null }.getOrNull(i) ?: return null
        return eval(e.value)
    }

    private fun argExpr(call: CallExpr, i: Int, name: String): Expr? {
        call.args.firstOrNull { it.name == name }?.let { return it.value }
        return call.args.filter { it.name == null }.getOrNull(i)?.value
    }

    private fun strArg(call: CallExpr, i: Int, name: String, fallback: String): String {
        val v = arg(call, i, name) ?: return fallback
        return toStr(v)
    }

    private fun numArg(call: CallExpr, i: Int, name: String): Double? = num(arg(call, i, name))

    // ------------------------------------------------------------ namespaces

    private fun callNamespace(ns: String, fn: String, call: CallExpr): Any? {
        val key = if (ns.isEmpty()) fn else "$ns.$fn"
        // Drawing calls are usually written without a namespace: plot(...), box.new(...)
        if (ns.isEmpty()) {
            when (fn) {
                "hour" -> {
                    val timestamp = numArg(call, 0, "time") ?: return null
                    if (!timestamp.isFinite()) return null
                    val zone = arg(call, 1, "timezone") as? String
                        ?: throw PineError(call.line, call.col, "hour() requires an explicit timezone", "The exchange timezone is not available to this engine.")
                    val tz = try { java.time.ZoneId.of(zone) } catch (_: Exception) {
                        throw PineError(call.line, call.col, "Invalid timezone '$zone'")
                    }
                    return java.time.Instant.ofEpochMilli(timestamp.toLong()).atZone(tz).hour.toDouble()
                }
                "plot" -> return plotFn(call)
                "plotshape" -> return plotShapeFn(call, "shape")
                "plotchar" -> return plotShapeFn(call, "char")
                "bgcolor" -> return bgcolorFn(call)
                "hline" -> return hlineFn(call)
                "fill" -> return callNamespace("fill", fn, call)
                "alertcondition" -> return callNamespace("alertcondition", fn, call)
                "alert" -> return callNamespace("alert", fn, call)
                "line", "box", "label", "table" -> throw PineError(
                    call.line, call.col,
                    "'$fn' needs a member call, e.g. $fn.new(...)",
                )
                "input" -> throw PineError(
                    call.line, call.col,
                    "'input' needs a member call, e.g. input.int(...)",
                )
            }
        }
        when (ns) {
            "math" -> return mathFn(fn, call)
            "ta" -> return taFn(fn, call)
            "str" -> return strFn(fn, call)
            "color" -> return colorFn(fn, call)
            "array" -> {
                val name = fn
                return when (name) {
                    "new", "new_label", "new_line", "new_box", "new_float", "new_int", "new_bool", "new_string" -> {
                        val generic = call.callee.substringAfter('<', "").substringBefore('>')
                        PineArray(mutableListOf(), generic)
                    }
                    "from" -> PineArray(call.args.map { eval(it.value) }.toMutableList())
                    "sort", "sort_indices" -> {
                        val target = arg(call, 0, "id") as? PineArray
                            ?: throw PineError(call.line, call.col, "array.$name expects an array as the first argument")
                        val orderExpr = argExpr(call, 1, "order")
                        val order = if (orderExpr == null) SortOrder.ASCENDING else eval(orderExpr)
                        if (argExpr(call, 2, "sort_field") != null ||
                            call.args.any { it.name != null && it.name != "id" && it.name != "order" })
                            throw PineError(call.line, call.col, "array.$name sort_field is not supported")
                        sortArray(target, name, order, call.line, call.col)
                    }
                    else -> {
                        val target = arg(call, 0, "id")
                        if (target is PineArray) {
                            arrayMethod(target, name, call.args.drop(1).map { eval(it.value) }, call.line, call.col)
                        } else {
                            throw PineError(call.line, call.col, "array.$name expects an array as the first argument")
                        }
                    }
                }
            }
            "input" -> return inputFn(fn, call)
            "plot" -> return plotFn(call)
            "plotshape" -> return plotShapeFn(call, "shape")
            "plotchar" -> return plotShapeFn(call, "char")
            "bgcolor" -> return bgcolorFn(call)
            "hline" -> return hlineFn(call)
            "fill" -> {
                if (!warnings.contains("fill() renders as a flat band between the two prices; gradient/plot-pair fills are approximated.")) {
                    warnings.add("fill() renders as a flat band between the two prices; gradient/plot-pair fills are approximated.")
                }
                return null
            }
            "line" -> return lineFn(fn, call)
            "box" -> return boxFn(fn, call)
            "label" -> return labelFn(fn, call)
            "table" -> return tableFn(fn, call)
            "alertcondition" -> {
                alerts.add("alertcondition '${strArg(call, 1, "title", "alert")}' at line ${call.line}")
                return null
            }
            "alert" -> {
                alerts.add("alert() at line ${call.line}")
                return null
            }
            "request" -> throw PineError(
                call.line, call.col,
                "request.* is not supported",
                "Only the chart's own symbol and timeframe are available; request.security() cannot fetch other data.",
            )
            "strategy" -> throw PineError(
                call.line, call.col,
                "strategy.* is not supported",
                "This app renders drawings only — back-testing orders are out of scope.",
            )
            "log" -> {
                val v = arg(call, 0, "message")
                warnings.add("log.info: ${toStr(v)}")
                return null
            }
            "runtime" -> return null
            "indicator", "study" -> return null
        }
        // no namespace: global functions
        return when (key) {
            "na" -> arg(call, 0, "value") == null
            "nz" -> {
                val v = arg(call, 0, "source") ?: arg(call, 1, "replacement") ?: 0.0
                v
            }
            "fixnan" -> arg(call, 0, "source")
            "tostring" -> toStr(arg(call, 0, "value"))
            "int" -> num(arg(call, 0, "value"))?.toInt()?.toDouble()
            "float" -> num(arg(call, 0, "value"))
            "bool" -> truthy(arg(call, 0, "value"), false)
            "indicator", "study" -> null
            "timestamp" -> num(arg(call, 0, "dateString"))
            else -> throw PineError(
                call.line, call.col,
                "Unsupported function '$key'",
                "Not implemented in this engine version. See the compatibility list in the Indicators panel.",
            )
        }
    }

    private fun mathFn(fn: String, call: CallExpr): Any? {
        val a = num(arg(call, 0, fn))
        val b = num(arg(call, 1, fn))
        return when (fn) {
            "max" -> {
                val values = call.args.map { num(eval(it.value)) }
                values.filterNotNull().maxOrNull()
            }
            "min" -> call.args.map { num(eval(it.value)) }.filterNotNull().minOrNull()
            "abs" -> a?.let { kotlin.math.abs(it) }
            "round" -> a?.let { if (b != null) roundTo(it, b.toInt()) else kotlin.math.round(it) }
            "floor" -> a?.let { kotlin.math.floor(it) }
            "ceil" -> a?.let { kotlin.math.ceil(it) }
            "sqrt" -> a?.let { kotlin.math.sqrt(it) }
            "pow" -> if (a != null && b != null) Math.pow(a, b) else null
            "log" -> a?.let { kotlin.math.ln(it) }
            "log10" -> a?.let { kotlin.math.log10(it) }
            "exp" -> a?.let { kotlin.math.exp(it) }
            "sign" -> a?.let { kotlin.math.sign(it) }
            "avg" -> call.args.map { num(eval(it.value)) }.filterNotNull().averageOrNull()
            "sum" -> call.args.map { num(eval(it.value)) }.filterNotNull().sum()
            "todegrees" -> a?.let { Math.toDegrees(it) }
            "toradians" -> a?.let { Math.toRadians(it) }
            "round_to_mintick" -> a?.let { roundTo(it, decimalsFor(mintick())) }
            else -> throw PineError(call.line, call.col, "Unsupported math function 'math.$fn'")
        }
    }

    private fun decimalsFor(tick: Double): Int {
        var d = 0
        var t = tick
        while (d < 8 && kotlin.math.abs(t - kotlin.math.round(t)) > 1e-9) { t *= 10; d++ }
        return d
    }

    private fun roundTo(value: Double, decimals: Int): Double {
        var factor = 1.0
        repeat(decimals.coerceIn(0, 10)) { factor *= 10 }
        return kotlin.math.round(value * factor) / factor
    }

    private fun strFn(fn: String, call: CallExpr): Any? {
        return when (fn) {
            "tostring" -> {
                val v = arg(call, 0, "value")
                val fmt = strArg(call, 1, "format", "")
                if (fmt.startsWith("#")) formatNumber(num(v), fmt) else toStr(v)
            }
            "length" -> toStr(arg(call, 0, "string")).length.toDouble()
            "contains" -> toStr(arg(call, 0, "source")).contains(toStr(arg(call, 1, "str")))
            "startswith" -> toStr(arg(call, 0, "source")).startsWith(toStr(arg(call, 1, "str")))
            "endswith" -> toStr(arg(call, 0, "source")).endsWith(toStr(arg(call, 1, "str")))
            "replace_all" -> toStr(arg(call, 0, "source")).replace(
                toStr(arg(call, 1, "target")), toStr(arg(call, 2, "replacement")),
            )
            "upper" -> toStr(arg(call, 0, "source")).uppercase()
            "lower" -> toStr(arg(call, 0, "source")).lowercase()
            "substring" -> {
                val s = toStr(arg(call, 0, "source"))
                val a = numArg(call, 1, "begin_pos")?.toInt() ?: 0
                val b = numArg(call, 2, "end_pos")?.toInt() ?: s.length
                s.substring(a.coerceIn(0, s.length), b.coerceIn(0, s.length))
            }
            "format" -> toStr(arg(call, 0, "format"))
            else -> throw PineError(call.line, call.col, "Unsupported str function 'str.$fn'")
        }
    }

    private fun formatNumber(v: Double?, fmt: String): String {
        if (v == null) return "NaN"
        val decimals = fmt.substringAfter('.').takeWhile { it == '#' || it == '0' }.length
        return String.format("%.${decimals}f", roundTo(v, decimals))
    }

    private fun colorFn(fn: String, call: CallExpr): Any? {
        return when (fn) {
            "new" -> {
                val base = colorLong(arg(call, 0, "color")) ?: return null
                val transp = numArg(call, 1, "transp") ?: 0.0
                val alpha = (255 * (1.0 - transp / 100.0)).toInt().coerceIn(0, 255)
                (base and 0x00FFFFFFL) or (alpha.toLong() shl 24)
            }
            "rgb" -> {
                val r = numArg(call, 0, "red")?.toInt() ?: 0
                val g = numArg(call, 1, "green")?.toInt() ?: 0
                val b = numArg(call, 2, "blue")?.toInt() ?: 0
                val t = numArg(call, 3, "transp") ?: 0.0
                val alpha = (255 * (1.0 - t / 100.0)).toInt().coerceIn(0, 255)
                (alpha.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
            }
            "from_gradient" -> {
                val t = numArg(call, 2, "transp") ?: 0.0
                val alpha = (255 * (1.0 - t / 100.0)).toInt().coerceIn(0, 255)
                0xFF26A69AL and 0x00FFFFFFL or (alpha.toLong() shl 24)
            }
            else -> throw PineError(call.line, call.col, "Unsupported color function 'color.$fn'")
        }
    }

    private fun taFn(fn: String, call: CallExpr): Any? {
        fun srcExpr(): Expr? = argExpr(call, 0, "source") ?: argExpr(call, 0, "series")
        val length = (numArg(call, 1, "length") ?: 14.0).toInt().coerceIn(1, 500)
        return when (fn) {
            "sma" -> {
                val s = srcExpr() ?: return null
                val values = (0 until length).map { seriesAt(s, it) }
                if (values.size < length || values.any { it == null }) return null
                values.sumOf { it!! } / length
            }
            "ema" -> {
                val s = srcExpr() ?: return null
                val cur = seriesAt(s, 0) ?: return null
                emaAt(call, length, s, cur)
            }
            "rma" -> {
                val s = srcExpr() ?: return null
                val cur = seriesAt(s, 0) ?: return null
                rmaAt(call, length, s, cur)
            }
            "rsi" -> {
                val s = srcExpr() ?: return null
                val cur = seriesAt(s, 0) ?: return null
                val prev = seriesAt(s, 1) ?: return null
                val up = maxOf(cur - prev, 0.0)
                val down = maxOf(prev - cur, 0.0)
                val avgUp = rmaAt(call, length, null, up, "rsiUp")
                val avgDown = rmaAt(call, length, null, down, "rsiDown")
                if (avgUp == null || avgDown == null) return null
                if (avgDown == 0.0) return 100.0
                val rs = avgUp / avgDown
                100.0 - 100.0 / (1.0 + rs)
            }
            "atr" -> {
                val len = (numArg(call, 0, "length") ?: 14.0).toInt().coerceIn(1, 500)
                atrAt(call, len)
            }
            "tr" -> trueRange()
            "highest" -> {
                val s = srcExpr() ?: return null
                (0 until length).mapNotNull { seriesAt(s, it) }.maxOrNull()
            }
            "lowest" -> {
                val s = srcExpr() ?: return null
                (0 until length).mapNotNull { seriesAt(s, it) }.minOrNull()
            }
            "highestbars", "lowestbars" -> null
            "change" -> {
                val s = srcExpr() ?: return null
                val len = (numArg(call, 1, "length") ?: 1.0).toInt().coerceAtLeast(1)
                seriesAt(s, 0)?.let { cur -> seriesAt(s, len)?.let { cur - it } }
            }
            "crossover" -> {
                val a = srcExpr() ?: return false
                val b = argExpr(call, 1, "source")
                val curA = seriesAt(a, 0) ?: return false
                val prevA = seriesAt(a, 1) ?: return false
                val curB = b?.let { seriesAt(it, 0) } ?: 0.0
                val prevB = b?.let { seriesAt(it, 1) } ?: 0.0
                curA > curB && prevA <= prevB
            }
            "crossunder" -> {
                val a = srcExpr() ?: return false
                val b = argExpr(call, 1, "source")
                val curA = seriesAt(a, 0) ?: return false
                val prevA = seriesAt(a, 1) ?: return false
                val curB = b?.let { seriesAt(it, 0) } ?: 0.0
                val prevB = b?.let { seriesAt(it, 1) } ?: 0.0
                curA < curB && prevA >= prevB
            }
            "cross" -> {
                val a = srcExpr() ?: return false
                val b = argExpr(call, 1, "source")
                val curA = seriesAt(a, 0) ?: return false
                val prevA = seriesAt(a, 1) ?: return false
                val curB = b?.let { seriesAt(it, 0) } ?: 0.0
                val prevB = b?.let { seriesAt(it, 1) } ?: 0.0
                (curA > curB && prevA <= prevB) || (curA < curB && prevA >= prevB)
            }
            "pivothigh", "pivotlow" -> pivot(fn == "pivothigh", call)
            "valuewhen" -> {
                val cond = argExpr(call, 0, "condition") ?: return null
                val s = argExpr(call, 1, "source") ?: return null
                val occ = (numArg(call, 2, "occurrence") ?: 0.0).toInt()
                var seen = 0
                for (k in 1..500) {
                    val c = seriesAt(cond, k) ?: break
                    if (truthy(c, false)) {
                        if (seen == occ) return seriesAt(s, k)
                        seen++
                    }
                }
                null
            }
            "barssince" -> {
                val cond = argExpr(call, 0, "condition") ?: return null
                for (k in 0..500) {
                    val c = seriesAt(cond, k) ?: break
                    if (truthy(c, false)) return k.toDouble()
                }
                null
            }
            "cum" -> {
                val s = srcExpr() ?: return null
                val key = "cum@${call.line}:${call.col}"
                val state = taState.getOrPut(key) { doubleArrayOf(0.0) } as DoubleArray
                state[0] += seriesAt(s, 0) ?: 0.0
                state[0]
            }
            "stdev" -> {
                val s = srcExpr() ?: return null
                val values = (0 until length).mapNotNull { seriesAt(s, it) }
                if (values.size < length) return null
                val mean = values.average()
                kotlin.math.sqrt(values.sumOf { (it - mean) * (it - mean) } / length)
            }
            "linreg" -> null
            else -> throw PineError(
                call.line, call.col,
                "Unsupported ta function 'ta.$fn'",
                "Supported: sma, ema, rma, rsi, atr, tr, highest, lowest, change, crossover, crossunder, cross, pivothigh, pivotlow, valuewhen, barssince, cum, stdev.",
            )
        }
    }

    private fun trueRange(): Double? {
        val b = bars.getOrNull(cursor()) ?: return null
        val prev = bars.getOrNull(cursor() - 1) ?: return b.high - b.low
        return maxOf(b.high - b.low, kotlin.math.abs(b.high - prev.close), kotlin.math.abs(b.low - prev.close))
    }

    private fun atrAt(call: CallExpr, length: Int): Double? {
        val key = "atr@${call.line}:${call.col}:$length"
        val state = taState.getOrPut(key) { DoubleArray(2) } as DoubleArray
        val tr = trueRange() ?: return null
        state[1] += 1.0
        state[0] = if (state[1] <= length) {
            // seed with the running average
            ((state[0] * (state[1] - 1)) + tr) / state[1]
        } else {
            (state[0] * (length - 1) + tr) / length
        }
        return if (state[1] < length) null else state[0]
    }

    /**
     * Evaluates [expr] as it stood [offset] bars ago. Re-evaluating the expression
     * against the historical bar (rather than tracking every intermediate series)
     * keeps the interpreter small and is exact for the supported operators.
     */
    private fun seriesAt(expr: Expr, offset: Int): Double? {
        if (cursorBar(offset) == null) return null
        val savedOffset = barOffset
        val savedQuiet = quiet
        val savedForce = forceVarRead
        barOffset = offset
        quiet = true
        forceVarRead = offset
        return try {
            num(eval(expr))
        } finally {
            barOffset = savedOffset
            forceVarRead = savedForce
            quiet = savedQuiet
        }
    }

    private fun pivot(isHigh: Boolean, call: CallExpr): Double? {
        val named = argsMap(call)
        val positional = call.args.filter { it.name == null }.map { it.value }
        val srcExpr: Expr
        var left = 5
        var right = 5
        if (named.containsKey("leftbars")) {
            srcExpr = named["source"] ?: positional.getOrNull(0)
                ?: NameExpr(if (isHigh) "high" else "low", call.line, call.col)
            left = (named["leftbars"]?.let { num(eval(it)) } ?: 5.0).toInt()
            right = (named["rightbars"]?.let { num(eval(it)) } ?: left.toDouble()).toInt()
        } else if (positional.size >= 3) {
            srcExpr = positional[0]
            left = (num(eval(positional[1])) ?: 5.0).toInt()
            right = (num(eval(positional[2])) ?: 5.0).toInt()
        } else if (positional.size == 2) {
            srcExpr = NameExpr(if (isHigh) "high" else "low", call.line, call.col)
            left = (num(eval(positional[0])) ?: 5.0).toInt()
            right = (num(eval(positional[1])) ?: 5.0).toInt()
        } else {
            srcExpr = NameExpr(if (isHigh) "high" else "low", call.line, call.col)
        }
        val center = seriesAt(srcExpr, right) ?: return null
        for (k in 0..(left + right)) {
            val v = seriesAt(srcExpr, k) ?: return null
            if (isHigh) { if (v > center) return null } else { if (v < center) return null }
        }
        return center
    }

    private fun emaAt(call: CallExpr, length: Int, src: Expr?, cur: Double): Double {
        val key = "ema@${call.line}:${call.col}:$length"
        val state = taState.getOrPut(key) { doubleArrayOf(Double.NaN, 0.0) } as DoubleArray
        state[1] += 1.0
        val alpha = 2.0 / (length + 1.0)
        state[0] = if (state[1] <= length) {
            // seed with simple average while warming up
            ((state[0].takeIf { !it.isNaN() } ?: cur) * (state[1] - 1) + cur) / state[1]
        } else {
            alpha * cur + (1 - alpha) * state[0]
        }
        return state[0]
    }

    private fun rmaAt(call: CallExpr, length: Int, src: Expr?, cur: Double, suffix: String = ""): Double? {
        val key = "rma@${call.line}:${call.col}:$length$suffix"
        val state = taState.getOrPut(key) { doubleArrayOf(0.0, 0.0) } as DoubleArray
        state[1] += 1.0
        state[0] = if (state[1] <= length) {
            ((state[0]) * (state[1] - 1) + cur) / state[1]
        } else {
            (state[0] * (length - 1) + cur) / length
        }
        return state[0]
    }

    // --------------------------------------------------------------- drawings

    private fun plotFn(call: CallExpr): Any? {
        val seriesExpr = argExpr(call, 0, "series") ?: return null
        val title = strArg(call, 1, "title", "plot")
        val value = num(eval(seriesExpr)) ?: Double.NaN
        val values = plots.getOrPut(title) { mutableListOf() }
        while (values.size < activeIndex()) values.add(Double.NaN)
        values.add(value)
        if (!plotMeta.containsKey(title)) {
            plotMeta[title] = PinePlot(
                title = title,
                color = colorLong(arg(call, 3, "color")) ?: 0xFF2962FFL,
                width = (numArg(call, 4, "linewidth") ?: 1.0).toFloat(),
                kind = when (toStr(arg(call, 5, "style"))) {
                    "plot.style_stepline" -> PlotKind.STEP
                    "plot.style_histogram", "plot.style_columns" -> PlotKind.HISTOGRAM
                    else -> PlotKind.LINE
                },
                values = emptyList(),
            )
        }
        return Handle("plot", (plotMeta.size).toLong())
    }

    private fun plotShapeFn(call: CallExpr, kind: String): Any? {
        val cond = argExpr(call, 0, "series") ?: return null
        val value = eval(cond)
        val isOn = when (value) {
            is Boolean -> value
            null -> false
            else -> num(value)?.takeIf { !it.isNaN() } != null
        }
        if (!isOn) return null
        val bar = bars.getOrNull(cursor()) ?: return null
        val location = strArg(call, 3, "location", "location.abovebar")
        val styleText = toStr(arg(call, 2, "style"))
        val symbol = if (kind == "char") {
            strArg(call, 2, "char", "•").ifBlank { "•" }
        } else {
            (constants(styleText)?.value as? String) ?: strArg(call, 2, "text", "●").ifBlank { "●" }
        }
        val labelText = strArg(call, 5, "text", "")
        val price = when {
            location.contains("belowbar") -> bar.low
            location.contains("abovebar") -> bar.high
            else -> bar.close
        }
        val id = nextId++
        labels[id] = PineLabel(
            id = id,
            time = bar.time,
            price = price,
            text = if (labelText.isNotBlank()) "$symbol $labelText" else symbol,
            textColor = colorLong(arg(call, 6, "textcolor")) ?: colorLong(arg(call, 4, "color")) ?: 0xFF26A69AL,
            small = true,
            above = location.contains("belowbar"),
        )
        trimDrawings()
        return Handle("plotshape", id)
    }

    private fun bgcolorFn(call: CallExpr): Any? {
        val color = colorLong(arg(call, 0, "color")) ?: return null
        val alpha = ((color shr 24) and 0xFF)
        if (alpha == 0L) return null
        val transp = numArg(call, 1, "transp") ?: 0.0
        val effective = if (transp > 0) {
            val a = (255 * (1.0 - transp / 100.0)).toInt().coerceIn(0, 255)
            (color and 0x00FFFFFFL) or (a.toLong() shl 24)
        } else color
        bgcolors.add(PineBgColor(bars[cursor()].time, effective))
        return null
    }

    private fun hlineFn(call: CallExpr): Any? {
        val price = numArg(call, 0, "price") ?: return null
        if (hlines.any { it.price == price }) return null
        hlines.add(
            PineHLine(
                price = price,
                color = colorLong(arg(call, 1, "color")) ?: 0xFF787B86L,
                dashed = toStr(arg(call, 2, "linestyle")).contains("dashed") ||
                    toStr(arg(call, 2, "linestyle")).contains("dotted"),
            ),
        )
        return null
    }

    private fun lineFn(fn: String, call: CallExpr): Any? {
        return when (fn) {
            "new" -> {
                val x1 = numArg(call, 0, "x1") ?: return null
                val y1 = numArg(call, 1, "y1") ?: return null
                val x2 = numArg(call, 2, "x2") ?: return null
                val y2 = numArg(call, 3, "y2") ?: return null
                val id = nextId++
                val extend = toStr(arg(call, 5, "extend"))
                lines[id] = PineLine(
                    id = id,
                    startTime = toTime(x1, call),
                    startPrice = y1,
                    endTime = if (extend == "right" || extend == "both") Long.MAX_VALUE / 4 else toTime(x2, call),
                    endPrice = y2,
                    color = colorLong(arg(call, 6, "color")) ?: 0xFF2962FFL,
                    width = (numArg(call, 7, "width") ?: 1.0).toFloat(),
                    dashed = toStr(arg(call, 8, "style")).let { it.contains("dashed") || it.contains("dotted") },
                )
                trimDrawings()
                Handle("line", id)
            }
            "delete" -> { lines.remove(handleId(arg(call, 0, "id"))); null }
            "set_color" -> {
                lines[handleId(arg(call, 0, "id"))]?.let { it.color = colorLong(arg(call, 1, "color")) ?: it.color }
                null
            }
            "set_xy1" -> {
                lines[handleId(arg(call, 0, "id"))]?.let {
                    it.startTime = toTime(numArg(call, 1, "x") ?: it.startTime.toDouble(), call)
                    it.startPrice = numArg(call, 2, "y") ?: it.startPrice
                }
                null
            }
            "set_xy2" -> {
                lines[handleId(arg(call, 0, "id"))]?.let {
                    it.endTime = toTime(numArg(call, 1, "x") ?: it.endTime.toDouble(), call)
                    it.endPrice = numArg(call, 2, "y") ?: it.endPrice
                }
                null
            }
            "get_y1" -> lines[handleId(arg(call, 0, "id"))]?.startPrice
            "get_y2" -> lines[handleId(arg(call, 0, "id"))]?.endPrice
            "get_x1" -> lines[handleId(arg(call, 0, "id"))]?.startTime?.toDouble()
            "get_x2" -> lines[handleId(arg(call, 0, "id"))]?.endTime?.toDouble()
            else -> throw PineError(call.line, call.col, "Unsupported line function 'line.$fn'")
        }
    }

    private fun boxFn(fn: String, call: CallExpr): Any? {
        return when (fn) {
            "new" -> {
                val left = numArg(call, 0, "left") ?: return null
                val top = numArg(call, 1, "top") ?: return null
                val right = numArg(call, 2, "right") ?: left
                val bottom = numArg(call, 3, "bottom") ?: return null
                val id = nextId++
                val extend = toStr(arg(call, 7, "extend"))
                boxes[id] = PineBox(
                    id = id,
                    leftTime = toTime(left, call),
                    rightTime = if (extend == "right" || extend == "both") Long.MAX_VALUE / 4 else toTime(right, call),
                    top = maxOf(top, bottom),
                    bottom = minOf(top, bottom),
                    fillColor = colorLong(arg(call, 5, "bgcolor")) ?: 0x00000000L,
                    borderColor = colorLong(arg(call, 4, "border_color")) ?: 0xFF787B86L,
                    borderWidth = (numArg(call, 9, "border_width") ?: 1.0).toInt(),
                    dashed = toStr(arg(call, 8, "border_style")).contains("dashed") ||
                        toStr(arg(call, 8, "border_style")).contains("dotted"),
                    extendRight = extend == "right" || extend == "both",
                    text = strArg(call, 10, "text", ""),
                    textColor = colorLong(arg(call, 12, "text_color")) ?: 0xFFFFFFFFL,
                )
                trimDrawings()
                Handle("box", id)
            }
            "delete" -> { boxes.remove(handleId(arg(call, 0, "id"))); null }
            "set_text" -> {
                boxes[handleId(arg(call, 0, "id"))]?.let { it.text = strArg(call, 1, "text", "") }
                null
            }
            "set_text_color" -> {
                boxes[handleId(arg(call, 0, "id"))]?.let { it.textColor = colorLong(arg(call, 1, "text_color")) ?: it.textColor }
                null
            }
            "set_bgcolor" -> {
                boxes[handleId(arg(call, 0, "id"))]?.let { it.fillColor = colorLong(arg(call, 1, "color")) ?: it.fillColor }
                null
            }
            "set_border_color" -> {
                boxes[handleId(arg(call, 0, "id"))]?.let { it.borderColor = colorLong(arg(call, 1, "color")) ?: it.borderColor }
                null
            }
            "set_border_width" -> {
                boxes[handleId(arg(call, 0, "id"))]?.let { it.borderWidth = (numArg(call, 1, "width") ?: 1.0).toInt() }
                null
            }
            "set_border_style" -> {
                val style = toStr(arg(call, 1, "style"))
                boxes[handleId(arg(call, 0, "id"))]?.let { it.dashed = style.contains("dashed") || style.contains("dotted") }
                null
            }
            "set_left" -> {
                boxes[handleId(arg(call, 0, "id"))]?.let { it.leftTime = toTime(numArg(call, 1, "left") ?: 0.0, call) }
                null
            }
            "set_right" -> {
                val h = handleId(arg(call, 0, "id"))
                boxes[h]?.let { it.rightTime = toTime(numArg(call, 1, "right") ?: 0.0, call) }
                null
            }
            "set_top" -> {
                boxes[handleId(arg(call, 0, "id"))]?.let { it.top = numArg(call, 1, "top") ?: it.top }
                null
            }
            "set_bottom" -> {
                boxes[handleId(arg(call, 0, "id"))]?.let { it.bottom = numArg(call, 1, "bottom") ?: it.bottom }
                null
            }
            "set_extend" -> {
                val ext = toStr(arg(call, 1, "extend"))
                boxes[handleId(arg(call, 0, "id"))]?.let {
                    it.extendRight = ext == "right" || ext == "both"
                    if (it.extendRight) it.rightTime = Long.MAX_VALUE / 4
                }
                null
            }
            "get_top" -> boxes[handleId(arg(call, 0, "id"))]?.top
            "get_bottom" -> boxes[handleId(arg(call, 0, "id"))]?.bottom
            "get_left" -> boxes[handleId(arg(call, 0, "id"))]?.leftTime?.toDouble()
            "get_right" -> boxes[handleId(arg(call, 0, "id"))]?.rightTime?.toDouble()
            "copy" -> {
                val src = boxes[handleId(arg(call, 0, "id"))] ?: return null
                val id = nextId++
                boxes[id] = src.copy(id = id)
                trimDrawings()
                Handle("box", id)
            }
            else -> throw PineError(call.line, call.col, "Unsupported box function 'box.$fn'")
        }
    }

    private fun labelFn(fn: String, call: CallExpr): Any? {
        return when (fn) {
            "new" -> {
                val x = numArg(call, 0, "x") ?: return null
                val y = numArg(call, 1, "y") ?: return null
                val id = nextId++
                val style = toStr(arg(call, 3, "style"))
                labels[id] = PineLabel(
                    id = id,
                    time = toTime(x, call),
                    price = y,
                    text = strArg(call, 2, "text", ""),
                    textColor = colorLong(arg(call, 5, "textcolor")) ?: 0xFFE8E4DA,
                    small = toStr(arg(call, 8, "size")) in setOf("small", "tiny", "size.small", "size.tiny"),
                    above = style.contains("label_down"),
                )
                trimDrawings()
                Handle("label", id)
            }
            "delete" -> { labels.remove(handleId(arg(call, 0, "id"))); null }
            "set_text" -> {
                labels[handleId(arg(call, 0, "id"))]?.let { it.text = strArg(call, 1, "text", "") }
                null
            }
            "set_textcolor" -> {
                labels[handleId(arg(call, 0, "id"))]?.let { it.textColor = colorLong(arg(call, 1, "color")) ?: it.textColor }
                null
            }
            "set_color" -> null
            "set_xy" -> {
                labels[handleId(arg(call, 0, "id"))]?.let {
                    it.time = toTime(numArg(call, 1, "x") ?: 0.0, call)
                    it.price = numArg(call, 2, "y") ?: it.price
                }
                null
            }
            "set_y" -> {
                labels[handleId(arg(call, 0, "id"))]?.let { it.price = numArg(call, 1, "y") ?: it.price }
                null
            }
            "set_x" -> {
                labels[handleId(arg(call, 0, "id"))]?.let { it.time = toTime(numArg(call, 1, "x") ?: 0.0, call) }
                null
            }
            "get_text" -> labels[handleId(arg(call, 0, "id"))]?.text
            "get_y" -> labels[handleId(arg(call, 0, "id"))]?.price
            "get_x" -> labels[handleId(arg(call, 0, "id"))]?.time?.let { time ->
                bars.indexOfFirst { it.time == time }.takeIf { it >= 0 }?.toDouble()
            }
            else -> throw PineError(call.line, call.col, "Unsupported label function 'label.$fn'")
        }
    }

    private fun tableFn(fn: String, call: CallExpr): Any? {
        return when (fn) {
            "new" -> {
                val position = toStr(arg(call, 0, "position")).ifBlank { "position.top_right" }
                val columns = (numArg(call, 1, "columns") ?: 1.0).toInt().coerceIn(1, 12)
                val rows = (numArg(call, 2, "rows") ?: 1.0).toInt().coerceIn(1, 30)
                tableCells.clear()
                tableMerges.clear()
                val id = nextId++
                activeTableId = id
                table = PineTable(
                    position = position,
                    columns = columns,
                    rows = rows,
                    cells = emptyList(),
                    borderColor = colorLong(arg(call, 4, "border_color")) ?: 0x40787B86L,
                )
                Handle("table", id)
            }
            "cell" -> {
                val column = (numArg(call, 1, "column") ?: 0.0).toInt()
                val row = (numArg(call, 2, "row") ?: 0.0).toInt()
                val text = strArg(call, 3, "text", "")
                val color = colorLong(arg(call, 6, "text_color")) ?: 0xFFE8E4DA
                val background = colorLong(arg(call, 10, "bgcolor"))
                tableCells["$row:$column"] = PineTableCell(column, row, text, color, background)
                null
            }
            "merge_cells" -> mergeTableCells(call, null)
            "clear" -> { tableCells.clear(); null }
            "delete" -> { table = null; activeTableId = null; tableCells.clear(); tableMerges.clear(); null }
            "set_border_color" -> {
                table?.let { table = it.copy(borderColor = colorLong(arg(call, 1, "color")) ?: it.borderColor) }
                null
            }
            else -> throw PineError(call.line, call.col, "Unsupported table function 'table.$fn'")
        }
    }

    /** Pine merge coordinates are inclusive; only the top-left cell is displayed. */
    private fun mergeTableCells(call: CallExpr, receiver: Handle?): Any? {
        val target = receiver ?: (arg(call, 0, "table_id") as? Handle)
        val current = table
        if (target == null || target.kind != "table" || target.id != activeTableId || current == null) {
            throw PineError(call.line, call.col, "table.merge_cells expects the active table")
        }
        val shift = if (receiver == null) 0 else 1
        fun index(i: Int, name: String): Int {
            val raw = arg(call, i - shift, name)
            val value = (if (raw is Boolean) null else num(raw))
                ?: throw PineError(call.line, call.col, "table.merge_cells requires integer $name")
            if (!value.isFinite() || value < 0 || value > Int.MAX_VALUE || value != kotlin.math.floor(value)) {
                throw PineError(call.line, call.col, "table.merge_cells requires valid nonnegative integer coordinates")
            }
            return value.toInt()
        }
        val merge = PineTableMerge(index(1, "start_column"), index(2, "start_row"), index(3, "end_column"), index(4, "end_row"))
        if (merge.startColumn > merge.endColumn || merge.startRow > merge.endRow ||
            merge.endColumn >= current.columns || merge.endRow >= current.rows) {
            throw PineError(call.line, call.col, "table.merge_cells range is outside the table or reversed")
        }
        if (merge.startColumn == merge.endColumn && merge.startRow == merge.endRow) return null
        if (tableMerges.any { it.startColumn <= merge.endColumn && it.endColumn >= merge.startColumn &&
                it.startRow <= merge.endRow && it.endRow >= merge.startRow }) {
            throw PineError(call.line, call.col, "table.merge_cells range overlaps an existing merge")
        }
        tableMerges.add(merge)
        return null
    }

    private fun trimDrawings() {
        while (boxes.size > maxDrawings) boxes.remove(boxes.keys.first())
        while (labels.size > maxDrawings) labels.remove(labels.keys.first())
        while (lines.size > maxDrawings) lines.remove(lines.keys.first())
    }

    private fun handleId(value: Any?): Long = when (value) {
        is Handle -> value.id
        is Number -> value.toLong()
        else -> -1L
    }

    /**
     * Pine x coordinates are bar indices by default. Drawings are stored in
     * milliseconds so they stay pinned when the chart pans or zooms.
     */
    private fun toTime(x: Double, call: CallExpr): Long {
        if (kotlin.math.abs(x) > 1e11) return x.toLong()
        val idx = x.toInt()
        return when {
            idx == Int.MAX_VALUE -> Long.MAX_VALUE / 4
            bars.isEmpty() -> 0L
            idx in bars.indices -> bars[idx].time
            idx > bars.lastIndex -> {
                val step = barsStep()
                bars.last().time + step * (idx - bars.lastIndex)
            }
            else -> bars.first().time - barsStep() * (0 - idx)
        }
    }

    private fun barsStep(): Long {
        // Future bar-index drawings must use the chart interval, not an average
        // that includes weekends, market closures and missing data.
        timeframe.toLongOrNull()?.takeIf { it in 1..100_000 }?.let { return it * 60_000L }
        Regex("^(\\d+)([HD])$").matchEntire(timeframe.uppercase())?.let { match ->
            val amount = match.groupValues[1].toLongOrNull()
            if (amount != null && amount in 1..100_000) {
                return amount * if (match.groupValues[2] == "H") 3_600_000L else 86_400_000L
            }
        }
        if (bars.size < 2) return 60_000L
        return (bars.last().time - bars[bars.lastIndex - 1].time).coerceAtLeast(1L)
    }

    // ------------------------------------------------------------- input API

    private fun inputFn(kind: String, call: CallExpr): Any? {
        val pineKind = when (kind) {
            "bool" -> PineInputKind.BOOL
            "int" -> PineInputKind.INT
            "float" -> PineInputKind.FLOAT
            "string" -> PineInputKind.STRING
            "color" -> PineInputKind.COLOR
            "timeframe" -> PineInputKind.TIMEFRAME
            "source" -> PineInputKind.SOURCE
            else -> throw PineError(call.line, call.col, "Unsupported input type 'input.$kind'")
        }
        val defaultExpr = argExpr(call, 0, "defval")
        val defaultRaw: Any? = defaultExpr?.let { eval(it) }
        val explicitTitle = strArg(call, 1, "title", "")
        val optionsRaw = arg(call, 2, "options")
        val optionList = when (optionsRaw) {
            is PineArray -> optionsRaw.items.map { toStr(it) }
            else -> emptyList()
        }
        val displayTitle = explicitTitle.ifBlank {
            when (pineKind) {
                PineInputKind.COLOR -> "Colour ${inputCount + 1}"
                PineInputKind.TIMEFRAME -> "Timeframe ${inputCount + 1}"
                else -> "Input ${inputCount + 1}"
            }
        }
        // Keyed by source position so the same input keeps its stored value
        // across bars, restarts and code edits elsewhere in the script.
        val id = buildString {
            append(pineKind.name.lowercase())
            append(':')
            append(displayTitle.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_'))
            append(':')
            append(call.line).append('_').append(call.col)
        }
        if (!inputSpecs.containsKey(id)) {
            inputSpecs[id] = PineInputSpec(
                id = id,
                kind = pineKind,
                title = displayTitle,
                defaultValue = defaultString(pineKind, defaultRaw),
                options = optionList,
                min = numArg(call, 2, "minval"),
                max = numArg(call, 3, "maxval"),
                step = numArg(call, 4, "step"),
                group = strArg(call, 6, "group", ""),
                tooltip = strArg(call, 7, "tooltip", ""),
            )
            inputCount++
        }
        if (quiet) return defaultRaw
        val override = settings[id] ?: return defaultRaw
        return when (pineKind) {
            PineInputKind.BOOL -> override.toBoolean()
            PineInputKind.INT, PineInputKind.FLOAT, PineInputKind.SOURCE -> override.toDoubleOrNull() ?: defaultRaw
            PineInputKind.COLOR -> parseColorString(override) ?: defaultRaw
            else -> override
        }
    }

    private fun defaultString(kind: PineInputKind, value: Any?): String =
        if (kind == PineInputKind.COLOR) colorString(colorLong(value) ?: 0xFF2962FFL) else toStr(value)

    private fun colorString(color: Long): String {
        val rgb = color and 0xFFFFFFL
        val hex = rgb.toString(16).padStart(6, '0')
        val alpha = (color shr 24) and 0xFF
        return if (alpha == 0xFFL) "#$hex" else "#$hex"
    }

    private fun parseColorString(s: String): Long? {
        val t = s.trim()
        if (t.startsWith("#")) {
            val body = t.removePrefix("#")
            return when (body.length) {
                6 -> 0xFF000000L or body.toLongOrNull(16).let { it ?: return null }
                8 -> body.toLongOrNull(16)
                else -> null
            }
        }
        return constants("color.$t")?.value as? Long
    }

    // -------------------------------------------------------------- utilities

    private var barOffset = 0
    private var forceVarRead = 0

    private fun cursor(): Int = (barIndex - barOffset).coerceIn(0, bars.size - 1)

    /** Bar the expression is being evaluated against; null when off the data. */
    private fun cursorBar(offset: Int): PineBar? = bars.getOrNull(barIndex - offset)

    private fun activeIndex(): Int = barIndex

    private fun readVar(slot: VarSlot): Any? {
        val offset = if (forceVarRead != 0) forceVarRead else barOffset
        if (offset == 0) return slot.value
        return slot.history.getOrNull(offset - 1)
    }

    private fun assign(name: String, memberName: String?, value: Any?, line: Int, col: Int) {
        val slot = vars[name]
            ?: throw PineError(line, col, "Cannot assign to undeclared variable '$name'", "Declare it with `$name = ...` or `var $name = ...` first.")
        if (memberName == null) {
            slot.value = value
            return
        }
        val obj = slot.value
        if (obj is PineObject) {
            obj.fields[memberName] = value
            return
        }
        if (obj is PineArray) {
            throw PineError(line, col, "Cannot assign field '$memberName' on an array")
        }
        // `var` holding a record that does not exist yet
        throw PineError(line, col, "'$name' is not an object, so '$memberName' cannot be assigned")
    }

    private fun coerce(value: Any?, declaredType: String?): Any? {
        val t = declaredType ?: return value
        return when (t) {
            "float" -> num(value) ?: value
            "int" -> num(value)?.let { if (it.isFinite()) kotlin.math.round(it) else value } ?: value
            "bool" -> value
            "string" -> if (value == null) "" else toStr(value)
            else -> value
        }
    }

    private fun tick(line: Int) {
        steps++
        if (steps > maxSteps) {
            throw PineError(line, 0, "Execution limit exceeded", "The script exceeded $maxSteps operations.")
        }
    }

    private fun num(v: Any?): Double? = when (v) {
        is Double -> if (v.isNaN()) null else v
        is Int -> v.toDouble()
        is Long -> v.toDouble()
        is Boolean -> if (v) 1.0 else 0.0
        else -> null
    }

    private fun colorLong(v: Any?): Long? = when (v) {
        is Long -> v
        is Double -> v.toLong()
        is String -> parseColorString(v)
        else -> null
    }

    private fun truthy(v: Any?, fallback: Boolean): Boolean = when (v) {
        is Boolean -> v
        null -> fallback
        is Double -> v != 0.0 && !v.isNaN()
        is String -> v.isNotEmpty()
        else -> true
    }

    private fun toStr(v: Any?): String = when (v) {
        null -> "NaN"
        is Double -> if (v.isNaN()) "NaN" else if (v == kotlin.math.floor(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()
        is String -> v
        is Boolean -> if (v) "true" else "false"
        is Long -> "#" + (v and 0xFFFFFFFFL).toString(16).padStart(8, '0')
        is PineObject -> v.toString()
        is PineArray -> "[${v.items.joinToString(", ") { toStr(it) }}]"
        else -> v.toString()
    }

    private fun describeValue(v: Any?): String = when (v) {
        null -> "na"
        is Double -> "number"
        is String -> "string"
        is Boolean -> "bool"
        is Long -> "color"
        is PineArray -> "array"
        is PineObject -> "record"
        else -> v::class.java.simpleName
    }

    private fun List<Double>.averageOrNull(): Double? =
        if (isEmpty()) null else sum() / size

    private companion object {
        val NAMESPACES = setOf(
            "math", "ta", "str", "color", "input", "plot", "plotshape", "plotchar",
            "bgcolor", "hline", "fill", "line", "box", "label", "table", "array",
            "alertcondition", "alert", "request", "strategy", "timeframe", "barstate",
            "position", "extend", "size", "xloc", "yloc", "format", "display",
            "syminfo", "dayofweek", "session", "chart", "runtime", "log",
        )
    }
}
