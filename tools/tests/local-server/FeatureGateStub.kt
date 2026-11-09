package com.pricealert.dossier.data.admin

object FeatureGate {
    @Volatile var remoteEnabled = true
    fun isEnabled(key: String): Boolean = if (key == "remote_access") remoteEnabled else true
    fun message(key: String): String = "Feature $key disabled"
}
