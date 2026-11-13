package com.pricealert.dossier.data

fun normalizeNumber(raw: String): String = raw
    .map { ch ->
        when (ch) {
            in '۰'..'۹' -> ('0' + (ch - '۰'))
            in '٠'..'٩' -> ('0' + (ch - '٠'))
            '٫' -> '.'
            ',', '٬', ' ' -> ""
            else -> ch
        }
    }.joinToString("")
