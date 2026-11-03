package com.pricealert.dossier.ui.i18n

import android.content.Context
import androidx.compose.runtime.Composable

/** English source text is the UI. User-authored notes are never translated. */
object AppStrings {
    fun install(context: Context) = Unit

    fun translate(source: String, language: AppLanguage): String = source

    fun format(source: String, language: AppLanguage, vararg values: Pair<String, Any?>): String {
        var result = source
        values.forEach { (key, value) -> result = result.replace("{$key}", value?.toString().orEmpty()) }
        return result
    }
}

@Composable
fun tr(source: String): String = source

@Composable
fun tr(source: String, vararg values: Pair<String, Any?>): String =
    AppStrings.format(source, LocalAppLanguage.current, *values)
