package com.pricealert.dossier.pine

enum class TokType {
    NUMBER, STRING, COLOR_HEX, IDENT, KEYWORD,
    OP, ASSIGN, NEWLINE, INDENT, DEDENT, EOF,
    LPAREN, RPAREN, LBRACKET, RBRACKET, COMMA, DOT, COLON, QUESTION,
}

data class Token(
    val type: TokType,
    val text: String,
    val line: Int,
    val col: Int,
    val num: Double = 0.0,
)

/**
 * Pine Script is indentation-sensitive, so the lexer emits INDENT/DEDENT the way
 * Python's does. Comments (`//`) and line continuations (a trailing operator on
 * the previous line, or a line starting with an operator) are handled here so
 * the parser can stay simple.
 */
class PineLexer(private val source: String) {

    private val tokens = mutableListOf<Token>()
    private val indentStack = mutableListOf(0)
    private var i = 0
    private var line = 1
    private var col = 1
    private var keptLine = 1
    private var keptCol = 1

    private val keywords = setOf(
        "if", "else", "for", "while", "to", "by", "break", "continue", "switch",
        "var", "varip", "and", "or", "not", "true", "false", "na", "type",
        "export", "method", "import", "import", "enum", "in",
    )

    fun tokenize(): List<Token> {
        var lineHasToken = false
        var depth = 0
        var pendingContinuation = false

        while (true) {
            // start of a physical line: measure indentation
            if (col == 1) {
                var indent = 0
                var scan = i
                while (scan < source.length) {
                    val c = source[scan]
                    if (c == ' ') { indent++; scan++ }
                    else if (c == '\t') { indent += 4; scan++ }
                    else break
                }
                // blank line or comment-only line: skip it entirely
                val nextNonWs = scan
                if (nextNonWs >= source.length) {
                    i = source.length
                    break
                }
                if (source[nextNonWs] == '\n' || source[nextNonWs] == '\r' ||
                    source.startsWith("//", nextNonWs)
                ) {
                    while (i < source.length && source[i] != '\n') i++
                    if (i < source.length) { i++; line++; col = 1 }
                    continue
                }
                i = scan
                col = indent + 1
                // Inside parentheses/brackets a new line is just a continuation.
                if (!pendingContinuation && depth == 0) {
                    if (indent > indentStack.last()) {
                        indentStack.add(indent)
                        emit(TokType.INDENT, "<indent>")
                    } else if (indent < indentStack.last()) {
                        while (indentStack.size > 1 && indent < indentStack.last()) {
                            indentStack.removeAt(indentStack.size - 1)
                            emit(TokType.DEDENT, "<dedent>")
                        }
                        if (indent != indentStack.last()) {
                            throw PineError(line, 1, "Inconsistent indentation (${indent} spaces)")
                        }
                    }
                }
                pendingContinuation = false
                lineHasToken = false
            }

            if (i >= source.length) break
            val c = source[i]

            when {
                c == '\n' -> {
                    i++; line++; col = 1
                    if (lineHasToken && depth == 0) {
                        emit(TokType.NEWLINE, "\\n")
                    }
                    // continuation if the emitted last token is a binary operator
                    pendingContinuation = lineHasToken && depth == 0 && lastIsOperator()
                    lineHasToken = false
                }
                c == '\r' -> { i++ }
                c == ' ' || c == '\t' -> {
                    if (c == '\t') col += 4 else col++
                    i++
                }
                c == '/' && i + 1 < source.length && source[i + 1] == '/' -> {
                    while (i < source.length && source[i] != '\n') i++
                }
                c == '"' || c == '\'' -> lexString(c)
                c == '#' -> lexHexColor()
                c.isDigit() || (c == '.' && i + 1 < source.length && source[i + 1].isDigit()) -> lexNumber()
                c.isLetter() || c == '_' -> lexIdent()
                c == '[' -> { depth++; emit(TokType.LBRACKET, "["); i++; col++ }
                c == ']' -> { depth = maxOf(0, depth - 1); emit(TokType.RBRACKET, "]"); i++; col++ }
                c == '(' -> { depth++; emit(TokType.LPAREN, "("); i++; col++ }
                c == ')' -> { depth = maxOf(0, depth - 1); emit(TokType.RPAREN, ")"); i++; col++ }
                c == ',' -> { emit(TokType.COMMA, ","); i++; col++ }
                c == '?' -> { emit(TokType.QUESTION, "?"); i++; col++ }
                c == '.' -> { emit(TokType.DOT, "."); i++; col++ }
                c == ':' && i + 1 < source.length && source[i + 1] == '=' -> {
                    emit(TokType.ASSIGN, ":="); i += 2; col += 2
                }
                c == ':' -> { emit(TokType.COLON, ":"); i++; col++ }
                c == '=' && i + 1 < source.length && source[i + 1] == '>' -> {
                    emit(TokType.OP, "=>"); i += 2; col += 2
                }
                c == '=' && i + 1 < source.length && source[i + 1] == '=' -> {
                    emit(TokType.OP, "=="); i += 2; col += 2
                }
                c == '=' -> { emit(TokType.OP, "="); i++; col++ }
                c == '!' && i + 1 < source.length && source[i + 1] == '=' -> {
                    emit(TokType.OP, "!="); i += 2; col += 2
                }
                c == '>' && i + 1 < source.length && source[i + 1] == '=' -> {
                    emit(TokType.OP, ">="); i += 2; col += 2
                }
                c == '<' && i + 1 < source.length && source[i + 1] == '=' -> {
                    emit(TokType.OP, "<="); i += 2; col += 2
                }
                (c == '+' || c == '-' || c == '*' || c == '/') && i + 1 < source.length && source[i + 1] == '=' -> {
                    emit(TokType.OP, "$c="); i += 2; col += 2
                }
                c == '+' || c == '-' || c == '*' || c == '/' || c == '%' ||
                    c == '>' || c == '<' -> { emit(TokType.OP, c.toString()); i++; col++ }
                else -> throw PineError(line, col, "Unexpected character '$c'")
            }
            if (tokens.isNotEmpty() && tokens.last().type != TokType.NEWLINE &&
                tokens.last().type != TokType.INDENT && tokens.last().type != TokType.DEDENT
            ) lineHasToken = true
        }

        // close the file
        if (tokens.isNotEmpty() && tokens.last().type != TokType.NEWLINE) emit(TokType.NEWLINE, "\\n")
        while (indentStack.size > 1) {
            indentStack.removeAt(indentStack.size - 1)
            tokens.add(Token(TokType.DEDENT, "<dedent>", line, col))
        }
        tokens.add(Token(TokType.EOF, "<eof>", line, col))
        return tokens
    }

    private fun lastIsOperator(): Boolean {
        val prev = tokens.lastOrNull() ?: return false
        return prev.type == TokType.OP && prev.text !in setOf(">", "<")
    }

    private fun emit(type: TokType, text: String, num: Double = 0.0) {
        tokens.add(Token(type, text, line, col, num))
        keptLine = line
        keptCol = col
    }

    private fun lexString(quote: Char) {
        val startLine = line
        val startCol = col
        val sb = StringBuilder()
        i++; col++
        while (true) {
            if (i >= source.length) throw PineError(startLine, startCol, "Unterminated string literal")
            val c = source[i]
            if (c == '\\' && i + 1 < source.length) {
                val n = source[i + 1]
                sb.append(
                    when (n) {
                        'n' -> '\n'
                        't' -> '\t'
                        '\\' -> '\\'
                        '"' -> '"'
                        '\'' -> '\''
                        else -> n
                    }
                )
                i += 2; col += 2
                continue
            }
            if (c == quote) { i++; col++; break }
            if (c == '\n') {
                // multi-line strings are allowed in Pine with a backslash; be lenient
                line++; col = 1
            }
            sb.append(c); i++; col++
        }
        tokens.add(Token(TokType.STRING, sb.toString(), startLine, startCol))
    }

    private fun lexHexColor() {
        val startLine = line
        val startCol = col
        val sb = StringBuilder()
        sb.append('#')
        i++; col++
        while (i < source.length && (source[i].isLetterOrDigit())) {
            sb.append(source[i]); i++; col++
        }
        if (sb.length != 7 && sb.length != 9 && sb.length != 4) {
            throw PineError(startLine, startCol, "Invalid colour literal '${sb}'", "Use #RRGGBB or #RRGGBBAA")
        }
        tokens.add(Token(TokType.COLOR_HEX, sb.toString(), startLine, startCol))
    }

    private fun lexNumber() {
        val startLine = line
        val startCol = col
        val sb = StringBuilder()
        while (i < source.length && (source[i].isDigit() || source[i] == '.' ||
                source[i] == 'e' || source[i] == 'E' ||
                ((source[i] == '+' || source[i] == '-') && sb.isNotEmpty() &&
                    (sb.last() == 'e' || sb.last() == 'E')))
        ) {
            sb.append(source[i]); i++; col++
        }
        val value = sb.toString().toDoubleOrNull()
            ?: throw PineError(startLine, startCol, "Invalid number '${sb}'")
        tokens.add(Token(TokType.NUMBER, sb.toString(), startLine, startCol, value))
    }

    private fun lexIdent() {
        val startLine = line
        val startCol = col
        val sb = StringBuilder()
        while (i < source.length && (source[i].isLetterOrDigit() || source[i] == '_' || source[i] == '.')) {
            sb.append(source[i]); i++; col++
        }
        val text = sb.toString()
        // `math.max` style namespaces come through as a single token; split them so
        // member access is uniform and unknown namespaces are easy to report.
        val type = if (text in keywords) TokType.KEYWORD else TokType.IDENT
        tokens.add(Token(type, text, startLine, startCol))
    }
}
