package com.pricealert.dossier.data.db

data class AlertEntity(
    val id: String, val pair: String = "Gold / USD", val target: Double = 100.0,
    val targetInputValue: String = "100.00", val targetPrecision: Int = 2,
    val note: String = "", val channel: String = "Phone", val symbol: String = "XAUUSD",
    val state: String = "up", val currentPrice: Double? = null, val enabled: Int = 1,
    val createdAt: String = "2026", val confirmationMode: String = "none",
    val confirmationConfig: String = "{}", val armedAt: Long = 0,
    val lastClosedBarTime: Long = 0, val structureState: String = "", val lastStructureEvent: String = "",
    val kind: String = KIND_PRICE, val triggerTime: Long = 0L,
) {
    val isTimeAlert: Boolean get() = kind == KIND_TIME
    companion object { const val KIND_PRICE = "price"; const val KIND_TIME = "time" }
}
data class TriggeredEntity(val id: String, val pair: String, val target: String, val note: String,
    val channel: String, val source: String, val triggeredAt: String, val chartImagePath: String? = null)
