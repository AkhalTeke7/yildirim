package com.pricealert.dossier.data.admin

/** Test adapter: production feature entitlement is outside the alert engine. */
object FeatureGate {
    fun isEnabled(feature: String): Boolean = true
}
