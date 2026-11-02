package com.pricealert.dossier.ui.i18n

import android.content.Context
import androidx.compose.runtime.Composable
import org.json.JSONObject

/**
 * One catalog shared with the browser (`assets/remote/i18n/fa.json`).
 * English source text is the stable key; unknown/user-authored text is never
 * guessed or sent to a translation service.
 */
object AppStrings {
    @Volatile private var persian: Map<String, String> = emptyMap()

    fun install(context: Context) {
        if (persian.isNotEmpty()) return
        persian = runCatching {
            val raw = context.assets.open("remote/i18n/fa.json").bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            json.keys().asSequence().associateWith { json.getString(it) }
        }.getOrDefault(emptyMap())
    }

    fun translate(source: String, language: AppLanguage): String =
        if (language == AppLanguage.FA) persian[source] ?: source else source

    fun format(source: String, language: AppLanguage, vararg values: Pair<String, Any?>): String {
        var result = translate(source, language)
        values.forEach { (key, value) -> result = result.replace("{$key}", value?.toString().orEmpty()) }
        return result
    }
}

@Composable
fun tr(source: String): String = AppStrings.translate(source, LocalAppLanguage.current)

@Composable
fun tr(source: String, vararg values: Pair<String, Any?>): String =
    AppStrings.format(source, LocalAppLanguage.current, *values)
