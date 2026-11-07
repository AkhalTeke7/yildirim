package com.pricealert.dossier.data.journal

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pricealert.dossier.MainActivity
import com.pricealert.dossier.R
import com.pricealert.dossier.ui.journal.journalOutcome
import java.util.Locale

/**
 * Tells the trader when the journal settled one of their entries on its own.
 *
 * A resolved trade changes a number they were watching, so it is worth a quiet
 * notification — not an alarm. The alert channels are for prices the trader asked
 * to be woken for; this is bookkeeping catching up.
 */
object JournalNotifier {
    private const val CHANNEL_ID = "pa_journal_channel"
    private const val ID_BASE = 8_000_000

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "Journal", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Trades the app settled at their own stop or target"
            setShowBadge(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** @return true when the OS accepted the notification. */
    fun show(context: Context, trade: com.pricealert.dossier.data.db.TradeEntity): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false

        val won = journalOutcome(trade) == "WIN"
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context, (ID_BASE + trade.id).toInt(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = String.format(
            Locale.US, "%s closed %s", trade.pair.ifBlank { "Journal" }, if (won) "at target" else "at stop",
        )
        val detail = listOfNotNull(
            trade.pnl.takeIf { it.isNotBlank() },
            trade.exit.takeIf { it.isNotBlank() }?.let { "exit $it" },
        ).joinToString(" · ")

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(detail.ifBlank { if (won) "Target reached" else "Stop reached" })
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        return runCatching {
            NotificationManagerCompat.from(context).notify((ID_BASE + trade.id).toInt(), notification)
            true
        }.getOrDefault(false)
    }
}
