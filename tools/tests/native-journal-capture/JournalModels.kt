package com.pricealert.dossier.ui.journal

import org.json.JSONArray

data class JournalImageRef(val src: String, val caption: String = "", val slot: Int? = null)

fun encodeJournalImages(images: List<JournalImageRef?>): String =
    JSONArray(images.filterNotNull().map { it.src }).toString()

fun encodeJournalStrategies(strategies: List<String>): String =
    JSONArray(strategies.map(String::trim).filter(String::isNotBlank).distinct()).toString()
