package com.pricealert.dossier.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.pricealert.dossier.MainActivity
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * The process that owns the Remote Access server.
 *
 * Binding a TCP socket and keeping it open is background work, so Android wants a
 * foreground service for it — this is that service, and it is the *only* place the
 * server is started. `MainActivity` never touches it: the Settings pane calls
 * [ServerManager.requestStart], which asks the OS to start this service, and the
 * OS decides whether that is allowed. If the promotion is refused (battery saver,
 * background-start rules, revoked notification permission) the service stops
 * itself and the app keeps running normally.
 *
 * It deliberately mirrors [com.pricealert.dossier.alert.TradingViewStreamService]:
 * same promotion pattern, same `dataSync` type, its own channel and notification
 * id, so the two foreground services can coexist and the user can tell them apart.
 */
class ServerService : Service() {

    companion object {
        const val ACTION_START = "com.pricealert.dossier.remote.START"
        const val ACTION_STOP = "com.pricealert.dossier.remote.STOP"
        const val EXTRA_PORT = "port"

        private const val CHANNEL_ID = "pa_remote_access"
        private const val NOTIFICATION_ID = 4431
        private const val TAG = "Yildirim.Remote"

        /** The intent both the Settings pane and [ServerManager] use. */
        fun intent(context: Context, action: String): Intent =
            Intent(context, ServerService::class.java).setAction(action)
    }

    private val scopeGuard = CoroutineExceptionHandler { _, error ->
        if (error !is CancellationException) {
            Log.e(TAG, "server service job failed", error)
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeGuard)
    private var promoted = false

    /** Latest start request and one status collector, however often the OS redelivers the intent. */
    private var startJob: Job? = null
    private var statusJob: Job? = null

    private val manager: ServerManager?
        get() = (application as? PriceAlertApp)?.server

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        val server = manager
        if (server == null) {
            Log.e(TAG, "server service started without the application graph")
            stopSelf()
            return START_NOT_STICKY
        }

        if (action == ACTION_STOP) {
            // Promote first if we somehow were not: stopping a service that was
            // started with startForegroundService() without ever calling
            // startForeground() is a crash on Android 8+.
            promote("Stopping…")
            startJob?.cancel()
            startJob = null
            statusJob?.cancel()
            statusJob = null
            // Runs on the manager's scope: this service is about to be destroyed
            // and would cancel anything started on its own.
            server.shutdown("Stopped from the notification")
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        if (!promote("Starting the local server…")) {
            server.reportServiceStartFailure("Android refused the foreground service. Open the app and retry Desktop Mode.")
            stopSelf()
            return START_NOT_STICKY
        }

        val port = intent?.getIntExtra(EXTRA_PORT, 0)?.takeIf { it > 0 }
        startJob = scope.launch {
            val outcome = server.startEngine(port)
            when (outcome) {
                is StartOutcome.Started -> {
                    Log.i(TAG, "server service up on port ${outcome.port}")
                    publish(server)
                }

                is StartOutcome.Failed -> {
                    Log.e(TAG, "server service could not bind: ${outcome.message}")
                    updateNotification("Could not start — ${outcome.message}")
                    // Keep the service (and its notification) so the failure is
                    // visible; the pane shows the same message with a retry.
                }
            }
        }
        // The status line follows the manager's state, including client counts.
        statusJob?.cancel()
        statusJob = scope.launch {
            server.status.collect { publish(server) }
        }
        return START_STICKY
    }

    // ------------------------------------------------------------- notification

    /**
     * Promotes to foreground. Returns false when the OS refused, which callers
     * treat as "do not run" instead of letting the exception escape.
     */
    private fun promote(message: String): Boolean {
        if (promoted) return true
        val result = runCatching {
            createChannel()
            val notification = buildNotification(message, null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
        result.onFailure { Log.e(TAG, "foreground promotion refused", it) }
        promoted = result.isSuccess
        return promoted
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Desktop Mode server", NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = "Shows while the phone serves its dashboard on the local network"
                },
        )
    }

    private fun buildNotification(message: String, url: String?): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            intent(this, ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Yildirim · Desktop Mode")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(url ?: message))
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    /** One status line for the shade: address, port and how many browsers are on. */
    private fun publish(server: ServerManager) {
        val status = server.status.value
        val line = when {
            status.error != null && !status.running -> "Not serving — ${status.error}"
            status.url != null -> "${status.url} · ${status.clients} browser(s)"
            status.running -> "Serving on port ${status.boundPort} · ${status.clients} browser(s)"
            else -> "Starting…"
        }
        updateNotification(line, status.url)
    }

    private fun updateNotification(message: String, url: String? = null) {
        if (!promoted) return
        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, buildNotification(message, url))
        }.onFailure { Log.w(TAG, "could not refresh the server notification", it) }
    }

    private fun stopForegroundCompat() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        promoted = false
    }

    override fun onDestroy() {
        // The engine, the WebSocket clients and every collector go down with the
        // service; a restart (START_STICKY) brings them back through onStartCommand.
        startJob?.cancel()
        startJob = null
        statusJob?.cancel()
        statusJob = null
        // The engine, its collectors and every WebSocket go down with the service.
        // The teardown runs on the manager's scope because this one dies right now.
        manager?.shutdown("Server service destroyed")
        scope.cancel()
        super.onDestroy()
    }
}
