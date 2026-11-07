package com.pricealert.dossier.data.admin

import android.content.Context

/**
 * Where the Cloudflare admin Worker lives.
 *
 * BASE_URL points at the akhal-teke.ir zone on Cloudflare (custom domain for the Worker);
 * only APP_KEY is left to fill in after `wrangler deploy` (see the README). APP_KEY must
 * equal the `APP_KEY` secret you set on the Worker. It ships inside the APK, so treat it as
 * a speed bump against random scanners, not as a real secret — nothing sensitive is
 * reachable with it (it can only read the public config and your broadcast messages).
 */
object AdminConfig {
    /** No trailing slash. A custom domain is more reliable than *.workers.dev on some networks. */
    const val BASE_URL = "https://admin.akhal-teke.ir"
    const val APP_KEY = "Abdullah411$"

    /** Used until the server says otherwise. */
    const val DEFAULT_POLL_SECONDS = 60

    /**
     * True when this build can talk to the Worker at all.
     *
     * This used to read `APP_KEY != "Abdullah411$"` — the key compared against its
     * own literal — so the answer was always `false`. `AdminSync.run` returned on
     * its first line and `FeedbackRelay.send` threw, so the panel received no
     * devices and no announcements ever reached the app. No request was ever made,
     * which is why no network filter could have caused it.
     *
     * The check is now what it always meant to be: a key has been filled in and the
     * base URL is https. The literal comparison is gone — it encoded one particular
     * key as the "unset" sentinel, so that key could never be used.
     */
    val configured: Boolean
        get() = APP_KEY.isNotBlank() && BASE_URL.startsWith("https://")

    /**
     * Stable random id, never derived from the hardware. Cleared on reinstall.
     * Shared by the sync loop and the feedback relay so the admin sees one device.
     */
    fun deviceId(context: Context): String {
        val prefs = context.getSharedPreferences("admin_sync", Context.MODE_PRIVATE)
        return prefs.getString("device_id", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
    }
}
