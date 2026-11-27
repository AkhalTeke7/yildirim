package com.pricealert.dossier.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pricealert.dossier.PriceAlertApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Re-arms the live TradingView socket after reboot or app update when alerts exist. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching { TradingViewStreamService.sync(context.applicationContext) }
                val app = context.applicationContext as? PriceAlertApp
                if (app != null && app.server.store.configOnce().autoStart) {
                    app.server.requestStart(app)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
