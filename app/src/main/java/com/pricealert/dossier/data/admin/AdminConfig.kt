package com.pricealert.dossier.data.admin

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
    const val APP_KEY = "REPLACE_WITH_APP_KEY"

    /** Used until the server says otherwise. */
    const val DEFAULT_POLL_SECONDS = 60

    val configured: Boolean get() = APP_KEY != "REPLACE_WITH_APP_KEY" && BASE_URL.startsWith("https://")
}
