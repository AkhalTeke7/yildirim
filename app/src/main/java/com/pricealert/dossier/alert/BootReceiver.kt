package com.pricealert.dossier.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pricealert.dossier.PriceAlertApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Re-arms the periodic check after reboot or app update. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val app = context.applicationContext as? PriceAlertApp ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.settings.settings.first()
                AlertScheduler.enqueue(context, settings.pollMinutes)
                TradingViewStreamService.sync(context)
            } finally {
                pending.finish()
            }
        }
    }
}
