package com.pricealert.dossier.pine

/**
 * Recursive-descent parser for the supported Pine Script subset. Anything it
 * cannot parse produces a [PineError] with the exact source line, which is what
 * the indicator editor shows the user.
 */
class PineParser(
    private val tokens: List<Token>,
    private val version: Int,
) {
    private var pos = 0
    private val typeDecls = mutableMapOf<String, TypeDeclStmt>()
    private val methods = mutableMapOf<String, MethodDeclStmt>()
    private val functions = mutableMapOf<String, FuncDeclStmt>()

    private fun peek(offset: Int = 0): Token =
        tokens[minOf(pos + offset, tokens.size - 1)]

    private fun advance(): Token = tokens[pos++]

    private fun check(type: TokType, text: String? = null): Boolean {
        val t = peek()
        return t.type == type && (text == null || t.text == text)
    }

    private fun checkOp(text: String): Boolean = check(TokType.OP, text)

    private fun match(type: TokType, text: String? = null): Boolean {
        if (check(type, text)) { advance(); return true }
        return false
    }

    private fun expect(type: TokType, what: String): Token {
        if (!check(type)) {
            val t = peek()
            throw PineError(t.line, t.col, "Expected $what but found '${describe(t)}'")
        }
        return advance()
    }

    private fun expectOp(text: String): Token {
        if (!checkOp(text)) {
            val t = peek()
            throw PineError(t.line, t.col, "Expected '$text' but found '${describe(t)}'")
        }
        return advance()
    }

    private fun describe(t: Token): String = when (t.type) {
        TokType.NEWLINE -> "end of line"
        TokType.INDENT -> "indented block"
        TokType.DEDENT -> "end of block"
        TokType.EOF -> "end of script"
        else -> t.text
    }

    private fun skipNewlines() {
        while (check(TokType.NEWLINE)) advance()
    }

    fun parseProgram(): PineProgram {
        val body = mutableListOf<Stmt>()
        var header: CallExpr? = null
        skipNewlines()
        while (!check(TokType.EOF)) {
            if (check(TokType.INDENT)) {
                val t = peek()
                throw PineError(t.line, t.col, "Unexpected indentation — a block can only follow if/for/while/switch/type/method")
            }
            if (check(TokType.DEDENT)) { advance(); continue }
            val stmt = parseStatement()
            if (stmt != null) {
                if (stmt is ExprStmt) {
                    val e = stmt.expr
                    if (e is CallExpr && header == null &&
                        (e.callee == "indicator" || e.callee == "study" || e.callee == "strategy")
                    ) {
                        header = e
                    } else if (e is CallExpr && (e.callee == "alertcondition" || e.callee == "alert")) {
                        body.add(stmt)
                    } else if (e is CallExpr) {
                        body.add(stmt)
                    } else {
                        body.add(stmt)
                    }
                } else {
                    body.add(stmt)
                }
            }
            skipNewlines()
        }
        return PineProgram(version, header, body, typeDecls, methods, functions)
    }

    private fun parseStatement(): Stmt? {
        val t = peek()
        if (t.type == TokType.KEYWORD) {
            when (t.text) {
                "if" -> return parseIf()
                "for" -> return parseFor()
                "while" -> return parseWhile()
                "switch" -> return parseSwitch()
                "break" -> { advance(); return BreakStmt(t.line, t.col) }
                "continue" -> { advance(); return ContinueStmt(t.line, t.col) }
                "type" -> return parseTypeDecl()
                "method" -> return parseMethodDecl()
                "var", "varip" -> return parseDecl()
                "import", "export", "enum" -> throw PineError(
                    t.line, t.col,
                    "'${t.text}' is not supported",
                    if (t.text == "import") "Pine libraries (import) cannot be loaded in this app." else null,
                )
            }
        }
        if (t.type == TokType.IDENT && isTypeAnnotationStart()) return parseDecl()
        if (t.type == TokType.IDENT && looksLikeFuncDecl()) return parseFuncDecl()
        // `name = ...`
        if (t.type == TokType.IDENT && peek(1).let { it.type == TokType.OP && it.text == "=" }) {
            advance()
            advance() // '='
            val value = parseAssignmentValue()
            return DeclStmt(t.text, null, false, value, t.line, t.col)
        }
        // compound assignment: `x += 1`, `obj.field -= 2`
        if (t.type == TokType.IDENT && peek(1).type == TokType.OP &&
            peek(1).text in setOf("+=", "-=", "*=", "/=")
        ) {
            advance()
            val op = advance().text.dropLast(1)
            val value = parseAssignmentValue()
            val dot = t.text.lastIndexOf('.')
            val target = if (dot > 0) NameExpr(t.text, t.line, t.col) else NameExpr(t.text, t.line, t.col)
            val combined = BinaryExpr(op, target, value, t.line, t.col)
            return if (dot > 0) {
                AssignStmt(t.text.substring(0, dot), t.text.substring(dot + 1), combined, t.line, t.col)
            } else {
                AssignStmt(t.text, null, combined, t.line, t.col)
            }
        }
        // `name := ...` or `obj.field := ...`
        if (t.type == TokType.IDENT && peek(1).type == TokType.ASSIGN) {
            advance(); advance()
            val value = parseAssignmentValue()
            val dot = t.text.lastIndexOf('.')
            return if (dot > 0) {
                AssignStmt(t.text.substring(0, dot), t.text.substring(dot + 1), value, t.line, t.col)
            } else {
                AssignStmt(t.text, null, value, t.line, t.col)
            }
        }
        // array element / object field assignment via subscript: a[i] := x
        if (t.type == TokType.IDENT && peek(1).type == TokType.LBRACKET) {
            val save = pos
            val nameTok = advance()
            val idxList = mutableListOf<Expr>()
            while (match(TokType.LBRACKET)) {
                idxList.add(parseExpression())
                expect(TokType.RBRACKET, "']'")
            }
            if (check(TokType.ASSIGN)) {
                advance()
                val value = parseAssignmentValue()
                return AssignStmt(
                    nameTok.text + idxList.joinToString("") { "[_] " }.trimEnd().let { "" },
                    null, value, nameTok.line, nameTok.col,
                )
            }
            // not an assignment: rewind and fall through to expression statement
            pos = save
        }
        val expr = parseExpression()
        return ExprStmt(expr, expr.line, expr.col)
    }

    /** Values may be a plain expression or a block form (`if`/`switch`). */
    private fun parseAssignmentValue(): Expr {
        if (check(TokType.KEYWORD, "if")) {
            val t = peek()
            val stmt = parseIf()
            return BlockExpr(listOf(stmt), t.line, t.col)
        }
        if (check(TokType.KEYWORD, "switch")) {
            val t = peek()
            val stmt = parseSwitch()
            return BlockExpr(listOf(stmt), t.line, t.col)
        }
        return parseExpression()
    }

    private fun looksLikeFuncDecl(): Boolean {
        if (peek(1).type != TokType.LPAREN) return false
        var k = 1
        var depth = 0
        while (k < 200) {
            val t = peek(k)
            if (t.type == TokType.LPAREN) depth++
            if (t.type == TokType.RPAREN) {
                depth--
                if (depth == 0) {
                    return peek(k + 1).type == TokType.OP && peek(k + 1).text == "=>"
                }
            }
            if (t.type == TokType.NEWLINE || t.type == TokType.EOF) return false
            k++
        }
        return false
    }

    private fun parseFuncDecl(): Stmt {
        val nameTok = expect(TokType.IDENT, "a function name")
        expect(TokType.LPAREN, "'('")
        val params = parseParams()
        expectOp("=>")
        val body = parseBlock()
        val decl = FuncDeclStmt(nameTok.text, params, body, nameTok.line, nameTok.col)
        functions[nameTok.text] = decl
        return decl
    }

    /** True when the tokens look like `float x =`, `array<X> xs =`, `MyType obj =`. */
    private fun isTypeAnnotationStart(): Boolean {
        var k = 0
        // optional generic parameter list on the type name
        if (peek(k).type != TokType.IDENT) return false
        k++
        if (peek(k).type == TokType.OP && peek(k).text == "<") {
            var depth = 0
            while (peek(k).type != TokType.NEWLINE && peek(k).type != TokType.EOF) {
                if (peek(k).type == TokType.OP && peek(k).text == "<") depth++
                if (peek(k).type == TokType.OP && peek(k).text == ">") {
                    depth--
                    if (depth == 0) { k++; break }
                }
                k++
            }
        }
        if (peek(k).type == TokType.LBRACKET && peek(k + 1).type == TokType.RBRACKET) k += 2
        return peek(k).type == TokType.IDENT &&
            peek(k + 1).type == TokType.OP && peek(k + 1).text == "="
    }

    private fun parseTypeName(): String {
        val base = expect(TokType.IDENT, "a type name").text
        val sb = StringBuilder(base)
        if (checkOp("<")) {
            sb.append('<')
            advance()
            var depth = 1
            while (depth > 0 && !check(TokType.EOF) && !check(TokType.NEWLINE)) {
                val t = advance()
                when {
                    t.type == TokType.OP && t.text == "<" -> { depth++; sb.append('<') }
                    t.type == TokType.OP && t.text == ">" -> { depth--; sb.append('>') }
                    t.type == TokType.COMMA -> sb.append(',')
                    t.type == TokType.IDENT -> sb.append(t.text)
                    else -> sb.append(t.text)
                }
            }
        }
        if (check(TokType.LBRACKET) && peek(1).type == TokType.RBRACKET) {
            advance(); advance(); sb.append("[]")
        }
        return sb.toString()
    }

    private fun parseDecl(): Stmt {
        val start = peek()
        var isVar = false
        if (check(TokType.KEYWORD, "var") || check(TokType.KEYWORD, "varip")) {
            isVar = true
            advance()
        }
        var declaredType: String? = null
        if (check(TokType.IDENT) && (peek(1).type == TokType.IDENT ||
                (peek(1).type == TokType.OP && peek(1).text == "<") ||
                (peek(1).type == TokType.LBRACKET && peek(2).type == TokType.RBRACKET))
        ) {
            declaredType = parseTypeName()
        }
        val nameTok = expect(TokType.IDENT, "a variable name")
        if (nameTok.text.contains('.')) {
            throw PineError(nameTok.line, nameTok.col, "Invalid variable name '${nameTok.text}'")
        }
        expectOp("=")
        val value = parseAssignmentValue()
        return DeclStmt(nameTok.text, declaredType, isVar, value, start.line, start.col)
    }

    private fun parseIf(): IfStmt {
        val start = expect(TokType.KEYWORD, "'if'")
        val branches = mutableListOf<Pair<Expr, List<Stmt>>>()
        var elseBody: List<Stmt>? = null

        val cond = parseExpression()
        branches.add(cond to parseBlock())
        while (true) {
            // `else` may be on a following line at the parent indentation
            val save = pos
            skipNewlinesQuiet()
            if (check(TokType.KEYWORD, "else")) {
                advance()
                if (check(TokType.KEYWORD, "if")) {
                    advance()
                    val c = parseExpression()
                    branches.add(c to parseBlock())
                } else {
                    elseBody = parseBlock()
                    break
                }
            } else {
                pos = save
                break
            }
        }
        return IfStmt(branches, elseBody, start.line, start.col)
    }

    private fun skipNewlinesQuiet() {
        var guard = 0
        while (check(TokType.NEWLINE) && guard++ < 8) advance()
    }

    /**
     * A block is either an indented statement list or a single inline expression
     * (Pine allows `if x > 0\n    y := 1` and also one-liners).
     */
    private fun parseBlock(): List<Stmt> {
        if (check(TokType.NEWLINE)) {
            advance()
            if (!check(TokType.INDENT)) {
                val t = peek()
                throw PineError(t.line, t.col, "Expected an indented block")
            }
            advance()
            val body = mutableListOf<Stmt>()
            while (!check(TokType.DEDENT) && !check(TokType.EOF)) {
                if (check(TokType.NEWLINE)) { advance(); continue }
                val s = parseStatement() ?: continue
                body.add(s)
                if (check(TokType.NEWLINE)) advance()
            }
            if (check(TokType.DEDENT)) advance()
            if (body.isEmpty()) {
                val t = peek()
                throw PineError(t.line, t.col, "Empty block")
            }
            return body
        }
        // inline: everything to end of line
        val stmts = mutableListOf<Stmt>()
        while (!check(TokType.NEWLINE) && !check(TokType.EOF) && !check(TokType.DEDENT)) {
            val s = parseStatement() ?: break
            stmts.add(s)
        }
        if (stmts.isEmpty()) {
            val t = peek()
            throw PineError(t.line, t.col, "Expected a statement")
        }
        return stmts
    }

    private fun parseFor(): Stmt {
        val start = expect(TokType.KEYWORD, "'for'")
        if (match(TokType.LBRACKET)) {
            val index = expect(TokType.IDENT, "an index variable name")
            expect(TokType.COMMA, "','")
            val value = expect(TokType.IDENT, "an element variable name")
            expect(TokType.RBRACKET, "']'")
            if (index.text == value.text && index.text != "_") {
                throw PineError(value.line, value.col, "Loop index and element names must differ")
            }
            if (!match(TokType.KEYWORD, "in")) {
                val t = peek()
                throw PineError(t.line, t.col, "Expected 'in' but found '${describe(t)}'")
            }
            val iterable = parseExpression()
            return ForInStmt(index.text, value.text, iterable, parseBlock(), start.line, start.col)
        }
        val nameTok = expect(TokType.IDENT, "a loop variable name")
        if (match(TokType.KEYWORD, "in")) {
            val iterable = parseExpression()
            return ForInStmt(null, nameTok.text, iterable, parseBlock(), start.line, start.col)
        }
        expectOp("=")
        val from = parseExpression()
        if (!check(TokType.KEYWORD, "to")) {
            val t = peek()
            throw PineError(t.line, t.col, "Expected 'to' in for loop but found '${describe(t)}'")
        }
        advance()
        val to = parseExpression()
        var step: Expr? = null
        if (check(TokType.KEYWORD, "by")) {
            advance()
            step = parseExpression()
        }
        val body = parseBlock()
        return ForStmt(nameTok.text, from, to, step, body, start.line, start.col)
    }

    private fun parseWhile(): WhileStmt {
        val start = expect(TokType.KEYWORD, "'while'")
        val cond = parseExpression()
        return WhileStmt(cond, parseBlock(), start.line, start.col)
    }

    private fun parseSwitch(): SwitchStmt {
        val start = expect(TokType.KEYWORD, "'switch'")
        var subject: Expr? = null
        if (!check(TokType.NEWLINE)) subject = parseExpression()
        expect(TokType.NEWLINE, "a new line after switch")
        if (!check(TokType.INDENT)) {
            val t = peek()
            throw PineError(t.line, t.col, "Expected an indented block after switch")
        }
        advance()
        val cases = mutableListOf<Pair<Expr?, List<Stmt>>>()
        skipNewlines()
        while (!check(TokType.DEDENT) && !check(TokType.EOF)) {
            if (check(TokType.NEWLINE)) { advance(); continue }
            val caseExpr: Expr? = if (checkOp("=>")) null else parseExpression()
            expectOp("=>")
            val body = parseBlock()
            cases.add(caseExpr to body)
            skipNewlines()
        }
        if (check(TokType.DEDENT)) advance()
        return SwitchStmt(subject, cases, start.line, start.col)
    }

    private fun parseTypeDecl(): Stmt {
        val start = expect(TokType.KEYWORD, "'type'")
        val nameTok = expect(TokType.IDENT, "a type name")
        expect(TokType.NEWLINE, "a new line after the type name")
        val fields = mutableListOf<TypeField>()
        if (check(TokType.INDENT)) {
            advance()
            while (!check(TokType.DEDENT) && !check(TokType.EOF)) {
                if (check(TokType.NEWLINE)) { advance(); continue }
                var typeName: String? = null
                if (check(TokType.IDENT) &&
                    (peek(1).type == TokType.IDENT ||
                        (peek(1).type == TokType.OP && peek(1).text == "<") ||
                        (peek(1).type == TokType.LBRACKET && peek(2).type == TokType.RBRACKET))
                ) {
                    typeName = parseTypeName()
                }
                val fieldTok = expect(TokType.IDENT, "a field name")
                var default: Expr? = null
                if (checkOp("=")) {
                    advance()
                    default = parseExpression()
                }
                fields.add(TypeField(fieldTok.text, typeName, default))
                if (check(TokType.NEWLINE)) advance()
            }
            if (check(TokType.DEDENT)) advance()
        }
        val decl = TypeDeclStmt(nameTok.text, fields, start.line, start.col)
        typeDecls[nameTok.text] = decl
        return decl
    }

    private fun parseMethodDecl(): Stmt {
        val start = expect(TokType.KEYWORD, "'method'")
        val typeName = expect(TokType.IDENT, "a method receiver type")
        val nameTok = expect(TokType.IDENT, "a method name")
        expect(TokType.LPAREN, "'('")
        val params = parseParams()
        val body = parseBlock()
        val decl = MethodDeclStmt(
            "${typeName.text}.${nameTok.text}", params, body,
            start.line, start.col,
        )
        methods[decl.name] = decl
        return decl
    }

    private fun parseParams(): List<Param> {
        val params = mutableListOf<Param>()
        if (check(TokType.RPAREN)) { advance(); return params }
        while (true) {
            var typeName: String? = null
            if (check(TokType.IDENT) && peek(1).type == TokType.IDENT) {
                typeName = parseTypeName()
            }
            val nameTok = expect(TokType.IDENT, "a parameter name")
            var default: Expr? = null
            if (checkOp("=")) { advance(); default = parseExpression() }
            params.add(Param(nameTok.text, typeName, default))
            if (match(TokType.COMMA)) continue
            expect(TokType.RPAREN, "')'")
            break
        }
        return params
    }

    // ---------------------------------------------------------------- expressions

    fun parseExpression(): Expr = parseTernary()

    private fun parseTernary(): Expr {
        val cond = parseOr()
        if (check(TokType.QUESTION)) {
            val t = advance()
            val whenTrue = parseExpression()
            expect(TokType.COLON, "':' in ternary expression")
            val whenFalse = parseExpression()
            return TernaryExpr(cond, whenTrue, whenFalse, t.line, t.col)
        }
        return cond
    }

    private fun parseOr(): Expr {
        var left = parseAnd()
        while (check(TokType.KEYWORD, "or")) {
            val t = advance()
            left = BinaryExpr("or", left, parseAnd(), t.line, t.col)
        }
        return left
    }

    private fun parseAnd(): Expr {
        var left = parseNot()
        while (check(TokType.KEYWORD, "and")) {
            val t = advance()
            left = BinaryExpr("and", left, parseNot(), t.line, t.col)
        }
        return left
    }

    private fun parseNot(): Expr {
        if (check(TokType.KEYWORD, "not")) {
            val t = advance()
            return UnaryExpr("not", parseNot(), t.line, t.col)
        }
        return parseComparison()
    }

    private fun parseComparison(): Expr {
        var left = parseAdditive()
        while (check(TokType.OP) && peek().text in setOf("==", "!=", ">", "<", ">=", "<=")) {
            val t = advance()
            left = BinaryExpr(t.text, left, parseAdditive(), t.line, t.col)
        }
        return left
    }

    private fun parseAdditive(): Expr {
        var left = parseMultiplicative()
        while (check(TokType.OP) && (peek().text == "+" || peek().text == "-")) {
            val t = advance()
            left = BinaryExpr(t.text, left, parseMultiplicative(), t.line, t.col)
        }
        return left
    }

    private fun parseMultiplicative(): Expr {
        var left = parseUnary()
        while (check(TokType.OP) && peek().text in setOf("*", "/", "%")) {
            val t = advance()
            left = BinaryExpr(t.text, left, parseUnary(), t.line, t.col)
        }
        return left
    }

    private fun parseUnary(): Expr {
        if (check(TokType.OP) && (peek().text == "-" || peek().text == "+")) {
            val t = advance()
            return UnaryExpr(t.text, parseUnary(), t.line, t.col)
        }
        return parsePostfix()
    }

    private fun parsePostfix(): Expr {
        var expr = parsePrimary()
        while (true) {
            when {
                check(TokType.LBRACKET) -> {
                    val t = advance()
                    val index = parseExpression()
                    expect(TokType.RBRACKET, "']'")
                    expr = IndexExpr(expr, index, t.line, t.col)
                }
                check(TokType.DOT) -> {
                    val t = advance()
                    val member = expect(TokType.IDENT, "a member name")
                    expr = MemberExpr(expr, member.text, t.line, t.col)
                }
                else -> break
            }
        }
        return expr
    }

    private fun parsePrimary(): Expr {
        val t = peek()
        return when (t.type) {
            TokType.NUMBER -> { advance(); NumberExpr(t.num, t.line, t.col) }
            TokType.STRING -> { advance(); StringExpr(t.text, t.line, t.col) }
            TokType.COLOR_HEX -> { advance(); ColorExpr(parseHex(t), t.line, t.col) }
            TokType.LPAREN -> {
                advance()
                val e = parseExpression()
                expect(TokType.RPAREN, "')'")
                e
            }
            TokType.LBRACKET -> {
                advance()
                val items = mutableListOf<Expr>()
                if (!check(TokType.RBRACKET)) {
                    while (true) {
                        items.add(parseExpression())
                        if (match(TokType.COMMA)) continue
                        break
                    }
                }
                expect(TokType.RBRACKET, "']'")
                ArrayLiteral(items, t.line, t.col)
            }
            TokType.KEYWORD -> when (t.text) {
                "true" -> { advance(); BoolExpr(true, t.line, t.col) }
                "false" -> { advance(); BoolExpr(false, t.line, t.col) }
                "na" -> {
                    advance()
                    if (check(TokType.LPAREN)) {
                        advance()
                        CallExpr("na", parseArgs(), t.line, t.col)
                    } else {
                        NaExpr(t.line, t.col)
                    }
                }
                "if", "switch" -> {
                    val stmt = if (t.text == "if") parseIf() else parseSwitch()
                    BlockExpr(listOf(stmt), t.line, t.col)
                }
                "not" -> {
                    advance()
                    UnaryExpr("not", parseUnary(), t.line, t.col)
                }
                else -> throw PineError(t.line, t.col, "Unexpected keyword '${t.text}' in expression")
            }
            TokType.IDENT -> {
                advance()
                consumeGenericArgs()
                if (check(TokType.LPAREN)) {
                    advance()
                    val args = parseArgs()
                    CallExpr(t.text, args, t.line, t.col)
                } else {
                    NameExpr(t.text, t.line, t.col)
                }
            }
            else -> throw PineError(t.line, t.col, "Unexpected '${describe(t)}' in expression")
        }
    }

    /** `array.new<OrderBlock>(...)` — the generic argument is part of the type, not a comparison. */
    private fun consumeGenericArgs(): String {
        if (!checkOp("<")) return ""
        var k = 0
        var depth = 0
        val sb = StringBuilder("<")
        while (k < 64) {
            val t = peek(k)
            if (t.type == TokType.NEWLINE || t.type == TokType.EOF) return ""
            if (t.type == TokType.OP && t.text == "<") depth++
            if (t.type == TokType.OP && t.text == ">") {
                depth--
                if (depth == 0) {
                    if (peek(k + 1).type != TokType.LPAREN) return ""
                    repeat(k + 1) { sb.append(advance().text) }
                    return sb.toString()
                }
            }
            k++
        }
        return ""
    }

    private fun parseArgs(): List<Arg> {
        val args = mutableListOf<Arg>()
        if (check(TokType.RPAREN)) { advance(); return args }
        while (true) {
            var name: String? = null
            // named argument: ident '=' value  (the lexer emits OP "=")
            if (check(TokType.IDENT) && peek(1).type == TokType.OP && peek(1).text == "=") {
                name = advance().text
                advance()
            }
            val value = parseExpression()
            args.add(Arg(name, value))
            if (match(TokType.COMMA)) {
                if (check(TokType.RPAREN)) { advance(); break }
                continue
            }
            expect(TokType.RPAREN, "')' at the end of the argument list")
            break
        }
        return args
    }

    private fun parseHex(t: Token): Long {
        val body = t.text.removePrefix("#")
        return try {
            when (body.length) {
                6 -> 0xFF000000L or body.toLong(16)
                8 -> body.toLong(16)
                3 -> {
                    val r = body[0].toString().repeat(2)
                    val g = body[1].toString().repeat(2)
                    val b = body[2].toString().repeat(2)
                    0xFF000000L or (r + g + b).toLong(16)
                }
                else -> throw NumberFormatException()
            }
        } catch (e: NumberFormatException) {
            throw PineError(t.line, t.col, "Invalid colour literal '${t.text}'")
        }
    }
}
