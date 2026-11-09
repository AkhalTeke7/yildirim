package androidx.core.app

import android.app.Notification
import android.app.PendingIntent
import android.content.Context

object NotificationCompat {
    class BigTextStyle {
        fun bigText(cs: CharSequence?): BigTextStyle = this
    }
    class Builder(ctx: Context, channelId: String) {
        fun setSmallIcon(icon: Int): Builder = this
        fun setContentTitle(title: CharSequence?): Builder = this
        fun setContentText(text: CharSequence?): Builder = this
        fun setStyle(style: BigTextStyle): Builder = this
        fun setContentIntent(pi: PendingIntent): Builder = this
        fun addAction(icon: Int, title: CharSequence, pi: PendingIntent): Builder = this
        fun setCategory(cat: String): Builder = this
        fun setOngoing(ongoing: Boolean): Builder = this
        fun setOnlyAlertOnce(once: Boolean): Builder = this
        fun build(): Notification = Notification()
    }
}
