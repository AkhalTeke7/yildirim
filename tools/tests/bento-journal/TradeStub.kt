package com.pricealert.dossier.data.db

// Only Room's data carrier is stubbed; tests compile the real JournalModels.kt.
data class TradeEntity(
    val id: Long = 0,
    val pair: String = "Gold / USD",
    val direction: String = "Long",
    val strategy: String = "",
    val entry: String = "",
    val stop: String = "",
    val target: String = "",
    val timeframe: String = "",
    val exit: String = "",
    val pnl: String = "",
    val result: String = "OPEN",
    val note: String = "",
    val imagePath: String? = null,
    val createdAt: Long = 0,
    val risk: String = "",
    val journalDate: String = "",
    val strategiesJson: String = "[]",
    val tags: String = "",
    val imagesJson: String = "[]",
    val journal: String = "live",
    val positionBoxesJson: String = "[]",
)

data class JournalFolderEntity(val id: String, val name: String)
