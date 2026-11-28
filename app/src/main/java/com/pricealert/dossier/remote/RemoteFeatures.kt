package com.pricealert.dossier.remote

import org.json.JSONArray
import org.json.JSONObject

/** One REST/WebSocket operation a browser can perform. */
data class RemoteOperation(
    val id: String,
    val title: String,
    val method: String,
    val path: String,
    /** read | write | action | stream */
    val kind: String,
    val note: String = "",
)

/** A group of operations, e.g. "Armed alerts" inside the Alert feature. */
data class RemoteCapability(
    val id: String,
    val title: String,
    val operations: List<RemoteOperation>,
)

/**
 * One feature of the app, described the way the app itself is built.
 *
 * This registry is what `GET /api/features` returns and what the web dashboard
 * builds its navigation from, so the browser can only offer operations that exist
 * here — and everything here points at a route in [ServerRoutes] that calls the
 * same code the matching Android screen calls.
 */
data class RemoteFeature(
    val id: String,
    val title: String,
    val rune: String,
    val summary: String,
    /** The Android screen this mirrors, shown in the dashboard header. */
    val screen: String,
    val capabilities: List<RemoteCapability>,
)

/**
 * The features this app actually has, discovered from its screens and data layer:
 *
 *  - Markets — 47 tracked instruments, the TradingView quote socket with a REST
 *    fallback, the native candle chart, chart skins, candle colours and drawings;
 *  - Alerts — locally stored price alerts evaluated by `AlertEngine`, with
 *    Phone/Telegram/Bale delivery and a triggered-event history;
 *  - Journal — trades and strategies in Room, the statistics behind the Analyze
 *    pages, and the JSON backup format;
 *  - Analysis — the journal's own numbers, computed by `analyzeJournal`: edge,
 *    drawdown, average R, the weekday / session / strategy / pair cuts and the
 *    equity curve. It has a browser page of its own; the app reaches the same
 *    figures from the Journal screen's Analyze pages;
 *  - News — the weekly economic calendar;
 *  - Sessions — the four currency floors, their hours in the phone's timezone and
 *    the London/New York overlap;
 *  - Checklist — the nine-question pre-trade sheet, saved in settings;
 *  - AI — the six built-in skills plus custom ones, the on-device tool loop and
 *    the provider key vault;
 *  - Indicators — the Pine Script library, per-chart attachments and the
 *    interpreter that runs them over the loaded candles;
 *  - Settings — theme, chart appearance, messaging bots, providers;
 *  - Remote Access — this server: status, pairing, paired devices;
 *  - Feedback — the bug-report / feature-request line to the team, with an optional
 *    screenshot, answered by the admin panel's «بازخورد» tab.
 *
 * Nothing is listed that the app cannot do, and no endpoint here is served from
 * mock data.
 */
object RemoteFeatures {

    fun all(): List<RemoteFeature> = listOf(
        RemoteFeature(
            id = "markets",
            title = "Markets",
            rune = "𐱅",
            summary = "Live prices, candle charts and chart appearance for every tracked instrument.",
            screen = "MarketsScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "quotes",
                    title = "Live quotes",
                    operations = listOf(
                        op("pairs", "Tracked instruments", "GET", "/api/markets/pairs", "read"),
                        op(
                            "quotes", "Current prices", "GET", "/api/markets/quotes", "read",
                            "Same feed the phone draws from; also pushed over /ws as quotes.update",
                        ),
                        op("refresh", "Fetch a fresh snapshot", "POST", "/api/markets/refresh", "action"),
                    ),
                ),
                RemoteCapability(
                    id = "chart",
                    title = "Candle chart",
                    operations = listOf(
                        op("chart", "Loaded candles", "GET", "/api/markets/chart", "read"),
                        op("candles", "Recent candles for a symbol and timeframe", "GET", "/api/markets/candles", "read",
                            "Query symbol and interval; limit is 50–1000 (default 300). Does not change the chart pane."),
                        op(
                            "openChart", "Point the chart at a symbol", "POST", "/api/markets/chart/open", "action",
                            "Moves the shared chart feed; optional bars (300–5000) requests history. The phone follows the browser",
                        ),
                    ),
                ),
                RemoteCapability(
                    id = "panes",
                    title = "Split view",
                    operations = listOf(
                        op("panes", "Charts on screen", "GET", "/api/markets/panes", "read"),
                        op(
                            "setPaneLayout", "Choose a chart layout", "POST", "/api/markets/panes/layout", "action",
                            "single · split-v · split-h · grid · six · nine",
                        ),
                        op(
                            "openPane", "Point one pane at an instrument", "POST", "/api/markets/panes/open", "action",
                            "Panes 0–8, limited by the active layout; pane 0 is the shared chart",
                        ),
                    ),
                ),
                RemoteCapability(
                    id = "history",
                    title = "Historical replay",
                    operations = listOf(
                        op("historyStatus", "Local history status", "GET", "/api/markets/history", "read"),
                        op("historyInstruments", "Every Dukascopy instrument the replay can open", "GET", "/api/markets/history/instruments", "read"),
                        op("historyProgress", "Dukascopy download and import progress", "GET", "/api/markets/history/progress", "read"),
                        op("historyAction", "Download or reveal historical bars", "POST", "/api/markets/history", "action"),
                    ),
                ),
                RemoteCapability(
                    id = "appearance",
                    title = "Chart appearance & watchlist",
                    operations = listOf(
                        op("skins", "Available chart skins", "GET", "/api/markets/skins", "read"),
                        op("setSkin", "Apply a chart skin", "PUT", "/api/markets/skin", "write"),
                        op("setBackground", "Set chart background", "PUT", "/api/markets/background", "write"),
                        op("candleThemes", "Candle colour pairs", "GET", "/api/markets/candle-themes", "read"),
                        op("setCandles", "Set candle colours", "PUT", "/api/markets/candles", "write"),
                        op("hidden", "Hidden instruments", "GET", "/api/markets/hidden", "read"),
                        op("setHidden", "Show / hide instruments", "PUT", "/api/markets/hidden", "write"),
                        op("drawings", "Saved drawings for a chart", "GET", "/api/markets/drawings", "read"),
                        op("setDrawings", "Replace drawings for a chart", "PUT", "/api/markets/drawings", "write"),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "alerts",
            title = "Alerts",
            rune = "𐰚",
            summary = "Create, arm, test and delete price alerts, and review what already triggered.",
            screen = "AlertScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "alerts",
                    title = "Armed alerts",
                    operations = listOf(
                        op("list", "All alerts", "GET", "/api/alerts", "read"),
                        op(
                            "create", "Create an alert", "POST", "/api/alerts", "write",
                            "Goes through AlertFactory — the same validation and direction logic as the phone",
                        ),
                        op("update", "Edit an alert", "PUT", "/api/alerts/{id}", "write"),
                        op("delete", "Delete an alert", "DELETE", "/api/alerts/{id}", "write"),
                        op("clear", "Delete every alert", "DELETE", "/api/alerts", "write"),
                        op("channels", "Delivery channels", "GET", "/api/alerts/channels", "read"),
                    ),
                ),
                RemoteCapability(
                    id = "engine",
                    title = "Alert engine",
                    operations = listOf(
                        op("check", "Evaluate targets against live prices", "POST", "/api/alerts/check", "action"),
                        op("testSound", "Ring the phone alarm", "POST", "/api/alerts/test-sound", "action"),
                        op("engine", "Engine and feed state", "GET", "/api/alerts/engine", "read"),
                    ),
                ),
                RemoteCapability(
                    id = "triggered",
                    title = "Triggered events",
                    operations = listOf(
                        op("list", "Recent crossings", "GET", "/api/alerts/triggered", "read"),
                        op("clear", "Clear the history", "DELETE", "/api/alerts/triggered", "write"),
                        op(
                            "chart", "Chart image rendered at the crossing", "GET",
                            "/api/alerts/triggered/{id}/chart.jpg", "read",
                        ),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "journal",
            title = "Journal",
            rune = "𐰴",
            summary = "Trade records, strategies, the performance analysis and the JSON backup.",
            screen = "JournalScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "trades",
                    title = "Trades",
                    operations = listOf(
                        op("list", "All trades", "GET", "/api/journal/trades", "read"),
                        op("get", "One trade", "GET", "/api/journal/trades/{id}", "read"),
                        op("create", "Add a trade", "POST", "/api/journal/trades", "write"),
                        op("update", "Edit a trade", "PUT", "/api/journal/trades/{id}", "write"),
                        op("delete", "Delete a trade", "DELETE", "/api/journal/trades/{id}", "write"),
                        op("duplicate", "Duplicate a trade", "POST", "/api/journal/trades/{id}/duplicate", "write"),
                        op("clear", "Delete every trade", "DELETE", "/api/journal/trades", "write"),
                        op("pairs", "Pairs offered by the form", "GET", "/api/journal/pairs", "read"),
                        op("image", "A stored journal image", "GET", "/api/journal/images/{name}", "read"),
                        op(
                            "relay", "An image link the browser cannot read", "GET", "/api/journal/image", "read",
                            "?url= is an http(s) link; the phone fetches it and answers PNG so the share card's canvas is never tainted",
                        ),
                    ),
                ),
                RemoteCapability(
                    id = "folders",
                    title = "Journals (folders)",
                    operations = listOf(
                        op("list", "All journals", "GET", "/api/journal/folders", "read"),
                        op("create", "Add a custom journal", "POST", "/api/journal/folders", "write", "{\"name\":…}"),
                        op("delete", "Delete a custom journal — its trades move to Live",
                            "DELETE", "/api/journal/folders/{id}", "write"),
                    ),
                ),
                RemoteCapability(
                    id = "strategies",
                    title = "Strategies",
                    operations = listOf(
                        op("list", "All strategies", "GET", "/api/journal/strategies", "read"),
                        op("create", "Add a strategy", "POST", "/api/journal/strategies", "write"),
                        op("delete", "Delete a strategy", "DELETE", "/api/journal/strategies/{name}", "write"),
                    ),
                ),
                RemoteCapability(
                    id = "analysis",
                    title = "Analysis & backup",
                    operations = listOf(
                        op(
                            "stats", "Win rate, expectancy, equity, buckets", "GET", "/api/journal/stats", "read",
                            "analyzeJournal() — the same numbers the Analyze pages draw",
                        ),
                        op("export", "Export the journal as JSON", "GET", "/api/journal/export", "read"),
                        op("import", "Import a JSON backup", "POST", "/api/journal/import", "write"),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "analysis",
            title = "Analysis",
            rune = "𐰢",
            summary = "The performance of the journal: edge, drawdown, sessions, weekday and the strategy table.",
            screen = "JournalScreen · Analyze",
            capabilities = listOf(
                RemoteCapability(
                    id = "performance",
                    title = "Performance analysis",
                    operations = listOf(
                        op(
                            "stats", "Every number the page draws", "GET", "/api/journal/stats", "read",
                            "analyzeJournal() on the phone: win rate, profit factor, expectancy, average R, " +
                                "max drawdown, equity, weekday / session / strategy / pair buckets and the daily map. " +
                                "?days=7|30|90 narrows the range, ?pair, ?outcome, ?strategy and ?search filter it",
                        ),
                        op("export", "The journal behind the numbers", "GET", "/api/journal/export", "read"),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "news",
            title = "News",
            rune = "𐰉",
            summary = "The weekly economic calendar, filtered the way the app filters it.",
            screen = "NewsScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "calendar",
                    title = "Economic calendar",
                    operations = listOf(
                        op(
                            "events", "One calendar week", "GET", "/api/news/events", "read",
                            "?week=0 is the current week, -1 last week, +1 next week",
                        ),
                        op("countries", "Followed countries", "GET", "/api/news/countries", "read"),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "sessions",
            title = "Sessions",
            rune = "𐰖",
            summary = "The four trading floors, the hours they keep in your own timezone, and the London–New York overlap. Drawn as a section of the Markets screen.",
            screen = "MarketsScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "hours",
                    title = "Trading hours",
                    operations = listOf(
                        op(
                            "sessions", "The trading day right now", "GET", "/api/sessions", "read",
                            "Computed on the phone in its own timezone; each city's daylight saving is applied on the read",
                        ),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "checklist",
            title = "Checklist",
            rune = "𐰔",
            summary = "The pre-trade sheet: nine default questions across market, setup and risk — rename, remove or add your own — ticked on the phone or here. Drawn as a section of the Markets screen.",
            screen = "MarketsScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "sheet",
                    title = "Pre-trade sheet",
                    operations = listOf(
                        op("sheet", "The current sheet", "GET", "/api/checklist", "read"),
                        op(
                            "update", "Tick, reset or retarget", "PUT", "/api/checklist", "write",
                            "Sends the full list of ticked ids; also broadcast over /ws as checklist.changed",
                        ),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "inbox",
            title = "Inbox",
            rune = "𐰋",
            summary = "Announcements from the Yildirim team — text, pictures and links — kept in one list on the phone and here.",
            screen = "InboxScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "announcements",
                    title = "Announcements",
                    operations = listOf(
                        op("inbox", "Announcements, newest first", "GET", "/api/inbox", "read"),
                        op("inboxImage", "Announcement image", "GET", "/api/inbox/image/{imageId}", "read"),
                        op("inboxRead", "Mark announcements as read", "POST", "/api/inbox/read", "action", "ids: [..] or all: true"),
                        op("inboxClicked", "Record an announcement action", "POST", "/api/inbox/clicked", "action", "id: message id"),
                        op("inboxClear", "Clear the inbox", "DELETE", "/api/inbox", "action"),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "feedback",
            title = "Feedback",
            rune = "𐰰",
            summary = "Report a bug (with a screenshot) or ask for a new feature — straight to the team.",
            screen = "FeedbackScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "feedback",
                    title = "Send feedback",
                    operations = listOf(
                        op(
                            "send", "File a bug report or a feature request", "POST", "/api/feedback", "action",
                            "kind: bug | feature · message · optional imageDataUrl, re-encoded by the phone",
                        ),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "ai",
            title = "AI Console",
            rune = "𐰇",
            summary = "Chat with a skill, review threads, manage custom skills and provider keys.",
            screen = "AiScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "skills",
                    title = "Skills",
                    operations = listOf(
                        op("list", "Built-in and custom skills", "GET", "/api/ai/skills", "read"),
                        op("create", "Create a custom skill", "POST", "/api/ai/skills", "write"),
                        op("delete", "Delete a custom skill", "DELETE", "/api/ai/skills/{id}", "write"),
                    ),
                ),
                RemoteCapability(
                    id = "chat",
                    title = "Conversation",
                    operations = listOf(
                        op("thread", "Messages of one skill", "GET", "/api/ai/threads/{skillId}", "read"),
                        op("clearThread", "Clear a thread", "DELETE", "/api/ai/threads/{skillId}", "write"),
                        op("export", "Download every thread", "GET", "/api/ai/export", "read",
                            "One JSON document; keys never leave the phone"),
                        op("clearAll", "Wipe every thread", "DELETE", "/api/ai/messages", "write"),
                        op(
                            "chat", "Send a message", "POST", "/api/ai/chat", "action",
                            "Runs the on-device tool loop; tokens stream over /ws as ai.delta",
                        ),
                    ),
                ),
                RemoteCapability(
                    id = "providers",
                    title = "Provider keys",
                    operations = listOf(
                        op(
                            "list", "Catalogue with masked named keys", "GET", "/api/ai/providers", "read",
                            "Keys are never sent to a browser, only their names and masks",
                        ),
                        op("save", "Save or add a named key", "POST", "/api/ai/providers", "write"),
                        op("activate", "Make one key live in chat", "POST", "/api/ai/providers/activate", "write"),
                        op("rename", "Rename a key", "POST", "/api/ai/providers/rename", "write"),
                        op("remove", "Remove a key, or every key of a provider", "DELETE", "/api/ai/providers/{id}", "write"),
                        op("test", "Test one key", "POST", "/api/ai/providers/test", "action"),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "indicators",
            title = "Indicators",
            rune = "𐰀",
            summary = "Pine Script library, per-chart attachments and the interpreter that runs them.",
            screen = "IndicatorsPanel",
            capabilities = listOf(
                RemoteCapability(
                    id = "library",
                    title = "Script library",
                    operations = listOf(
                        op("list", "Saved scripts", "GET", "/api/indicators/library", "read"),
                        op("get", "One script with its code", "GET", "/api/indicators/library/{id}", "read"),
                        op("save", "Save or update a script", "POST", "/api/indicators/library", "write"),
                        op("rename", "Rename a script", "PUT", "/api/indicators/library/{id}", "write"),
                        op("delete", "Delete a script", "DELETE", "/api/indicators/library/{id}", "write"),
                    ),
                ),
                RemoteCapability(
                    id = "chart",
                    title = "Chart attachments",
                    operations = listOf(
                        op("list", "Indicators on a chart", "GET", "/api/indicators/chart", "read"),
                        op("attach", "Attach an indicator", "POST", "/api/indicators/chart", "write"),
                        op("get", "One attachment with its code", "GET", "/api/indicators/chart/{id}", "read"),
                        op("update", "Change visibility, overlay or inputs", "PUT", "/api/indicators/chart/{id}", "write"),
                        op("hide", "Show or hide on this chart", "PUT", "/api/indicators/chart/{id}/hidden", "write",
                            "hidden: true | false, scoped to symbol|interval"),
                        op("detach", "Remove from the chart", "DELETE", "/api/indicators/chart/{id}", "write"),
                    ),
                ),
                RemoteCapability(
                    id = "engine",
                    title = "Pine engine",
                    operations = listOf(
                        op(
                            "run", "Run a script over the loaded candles", "POST", "/api/indicators/run", "action",
                            "Returns plots, boxes, labels, lines and the input specs to draw",
                        ),
                        op("compatibility", "What the interpreter supports", "GET", "/api/indicators/compatibility", "read"),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "settings",
            title = "Settings",
            rune = "𐰠",
            summary = "Theme, messaging bots and everything else stored in the app's settings.",
            screen = "SettingsScreen",
            capabilities = listOf(
                RemoteCapability(
                    id = "settings",
                    title = "Application settings",
                    operations = listOf(
                        op("get", "Current settings (secrets masked)", "GET", "/api/settings", "read"),
                        op("update", "Change settings (theme, UI style, watchlist, bots)", "PUT", "/api/settings", "write"),
                        op("themes", "Available themes", "GET", "/api/settings/themes", "read"),
                    ),
                ),
                RemoteCapability(
                    id = "messaging",
                    title = "Telegram & Bale bots",
                    operations = listOf(
                        op("save", "Store bot credentials", "PUT", "/api/settings/messaging", "write"),
                        op("test", "Send a test message", "POST", "/api/settings/messaging/test", "action"),
                    ),
                ),
            ),
        ),
        RemoteFeature(
            id = "remote",
            title = "Desktop Mode",
            rune = "𐰀",
            summary = "This server: status, connection details, pairing and paired devices.",
            screen = "Settings → Desktop Mode",
            capabilities = listOf(
                RemoteCapability(
                    id = "server",
                    title = "Server",
                    operations = listOf(
                        op("health", "Server reachability", "GET", "/api/health", "read", "Public reachability probe; returns ok and timestamp."),
                        op("status", "Server status", "GET", "/api/status", "read"),
                        op("info", "Application information", "GET", "/api/app/info", "read"),
                        op("features", "This registry", "GET", "/api/features", "read"),
                        op("qr", "Pairing QR code (PNG)", "GET", "/api/remote/qr.png", "read"),
                        op(
                            "currentCode", "The code the phone is showing", "GET",
                            "/api/remote/pairing-code", "read",
                            "Reads the live code without burning it; mint a new one with POST",
                        ),
                        op("newCode", "Mint a new pairing code", "POST", "/api/remote/pairing-code", "action"),
                        op("stop", "Stop the server", "POST", "/api/remote/stop", "action"),
                        op(
                            "hostname", "Set the local name", "PUT", "/api/remote/hostname", "write",
                            "Advertises the <name>.local A record and HTTP service; keeps the IP fallback, port and pairings",
                        ),
                    ),
                ),
                RemoteCapability(
                    id = "devices",
                    title = "Devices & sessions",
                    operations = listOf(
                        op("pair", "Pair this browser", "POST", "/api/auth/pair", "action"),
                        op("session", "Who am I", "GET", "/api/auth/session", "read"),
                        op("logout", "Revoke my own token", "POST", "/api/auth/logout", "action"),
                        op("devices", "Paired devices", "GET", "/api/devices", "read"),
                        op("revoke", "Revoke a device", "DELETE", "/api/devices/{id}", "write"),
                        op("revokeAll", "Revoke every device", "DELETE", "/api/devices", "write"),
                        op("ws", "Live event stream", "GET", "/ws", "stream"),
                    ),
                ),
            ),
        ),
    )

    private fun op(
        id: String,
        title: String,
        method: String,
        path: String,
        kind: String,
        note: String = "",
    ) = RemoteOperation(id, title, method, path, kind, note)

    fun json(features: List<RemoteFeature> = all()): JSONArray {
        val out = JSONArray()
        features.forEach { feature ->
            val capabilities = JSONArray()
            feature.capabilities.forEach { capability ->
                val operations = JSONArray()
                capability.operations.forEach { operation ->
                    operations.put(
                        JSONObject()
                            .put("id", operation.id)
                            .put("title", operation.title)
                            .put("method", operation.method)
                            .put("path", operation.path)
                            .put("kind", operation.kind)
                            .put("note", operation.note),
                    )
                }
                capabilities.put(
                    JSONObject()
                        .put("id", capability.id)
                        .put("title", capability.title)
                        .put("operations", operations),
                )
            }
            out.put(
                JSONObject()
                    .put("id", feature.id)
                    .put("title", feature.title)
                    .put("rune", feature.rune)
                    .put("summary", feature.summary)
                    .put("screen", feature.screen)
                    .put("capabilities", capabilities),
            )
        }
        return out
    }

    /** Every path in the registry, so the build can be checked against the routes. */
    fun declaredPaths(): List<String> =
        all().flatMap { feature -> feature.capabilities.flatMap { it.operations.map { op -> op.path } } }
}
