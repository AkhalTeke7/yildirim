package com.pricealert.dossier

import android.app.Application

object BuildConfig {
    const val APPLICATION_ID = "com.pricealert.dossier"
    const val VERSION_NAME = "1.0"
    const val VERSION_CODE = 1
    const val DEBUG = true
}

object R {
    object string { const val app_name = 1 }
    object drawable { const val ic_launcher_foreground = 2 }
}

class MainActivity

class PriceAlertApp : Application() {
    val server by lazy { com.pricealert.dossier.remote.ServerManager(this) }
}
