package com.pricealert.dossier.ui.ai

/** Display-only filtering; the original protocol text still reaches the tool runner. */
internal fun readableStream(text: String): String = text.trimEnd()
    .replace(Regex("(^|\\n)[ \t]*(?:```[ \t]*)?call:[\\s\\S]*$", RegexOption.IGNORE_CASE), "$1")
    .replace(Regex("```tool\\b[\\s\\S]*?(?:```|$)", RegexOption.IGNORE_CASE), "")
    .replace(Regex("(^|\\n)[ \t]*```(?:json)?[ \t]*\\n?[ \t]*\\{[ \t]*\"tool\"[\\s\\S]*?(?:```|$)", RegexOption.IGNORE_CASE), "$1")
    .replace(Regex("(^|\\n)[ \t]*\\{[ \t]*\"tool\"[\\s\\S]*$"), "$1")
    .replace(Regex("(^|\\n)[ \t]*`{1,3}[^`\\n]*$"), "$1")
    .replace(Regex("```(?:json)?\\s*(?:\\{\\s*\"?(?:t(?:o(?:o(?:l)?)?)?)?)?$", RegexOption.IGNORE_CASE), "")
    .replace(Regex("(^|\\n)[ \t]*\\{[ \t]*\"?(?:t(?:o(?:o(?:l)?)?)?)?$"), "$1")
    .trim()
