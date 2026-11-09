package android.app

import android.content.Context
import android.content.Intent
import android.os.IBinder

open class Application : Context()

class Notification {
    companion object {
        const val CATEGORY_SERVICE = "service"
    }
}

class NotificationChannel(val id: String, val name: CharSequence, val importance: Int) {
    var description: String? = null
}

class NotificationManager {
    fun createNotificationChannel(channel: NotificationChannel) {}
    fun notify(id: Int, notification: Notification) {}
    companion object {
        const val IMPORTANCE_LOW = 2
    }
}

class PendingIntent {
    companion object {
        const val FLAG_UPDATE_CURRENT = 1
        const val FLAG_IMMUTABLE = 2
        fun getActivity(ctx: Context, req: Int, intent: Intent, flags: Int): PendingIntent = PendingIntent()
        fun getService(ctx: Context, req: Int, intent: Intent, flags: Int): PendingIntent = PendingIntent()
    }
}

abstract class Service : Context() {
    var testApplication: Application = Application()
    val application: Application get() = testApplication
    abstract fun onBind(intent: Intent?): IBinder?
    open fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY
    open fun onDestroy() {}
    fun stopSelf() {}
    fun startForeground(id: Int, notification: Notification) {}
    fun startForeground(id: Int, notification: Notification, type: Int) {}
    fun stopForeground(behavior: Int) {}
    fun stopForeground(removeNotification: Boolean) {}
    companion object {
        const val START_STICKY = 1
        const val START_NOT_STICKY = 2
        const val STOP_FOREGROUND_REMOVE = 1
    }
}
