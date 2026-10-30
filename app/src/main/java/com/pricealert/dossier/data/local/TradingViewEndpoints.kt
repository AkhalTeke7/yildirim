package com.pricealert.dossier.data.local

/**
 * TradingView socket endpoints, tried in order until one answers.
 *
 * The wire protocol (socket.io framing, `set_auth_token`, `chart_create_session`,
 * `resolve_symbol` / `create_series`, `quote_create_session` / `quote_add_symbols`)
 * is the same one the community Node client
 * [Mathieu2301/TradingView-API](https://github.com/Mathieu2301/TradingView-API)
 * uses; that project is the reference for the endpoint shapes below, in particular
 *   - the `?from=chart&type=chart` query string and the `www.tradingview.com`
 *     origin, which some networks/regions accept when the bare socket URL is
 *     refused,
 *   - the `data` / `prodata` / `widgetdata` server split.
 *
 * The Node library itself cannot run on the phone, so this file carries the part
 * that matters for a fallback: several endpoint variants per data type, in a
 * deterministic order, so a blocked host degrades instead of leaving the chart
 * empty.
 */
data class TradingViewSocket(
    /** Short name shown in the failure status ("data", "widgetdata", …). */
    val label: String,
    val url: String,
    val origin: String,
    val referer: String,
)

object TradingViewEndpoints {

    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"

    private const val CHART_QUERY = "?from=chart&type=chart"

    /**
     * The widget flavour of the quote socket: the api_key/ancestor-origin/query
     * combination is what a public tradingview.com widget uses, and it needs no
     * account. Kept first because it is the most permissive for anonymous use.
     */
    private const val WIDGET_QUOTE_URL =
        "wss://widgetdata.tradingview.com/socket.io/websocket?api_key=tradingview" +
            "&ancestor-origin=www.tradingview.com" +
            "&page-uri=www.tradingview.com%2Fwidget-docs%2Fwidgets%2Ftickers%2Ftickers%2F" +
            "%3Foptions%3D%25257B%252522hideChart%252522%25253Atrue%25257D"

    private const val WIDGET_REFERER =
        "https://www.tradingview.com/widget-docs/widgets/tickers/tickers/" +
            "?options=%257B%2522hideChart%2522%253Atrue%257D"

    /**
     * Chart candles. `data` first (the canonical server), then `widgetdata`
     * (anonymous widget traffic), then `prodata` and finally the bare legacy URL
     * shape the app used before, so an older working path is never lost.
     */
    val CHART: List<TradingViewSocket> = listOf(
        TradingViewSocket(
            label = "data",
            url = "wss://data.tradingview.com/socket.io/websocket$CHART_QUERY",
            origin = "https://www.tradingview.com",
            referer = "https://www.tradingview.com/chart/",
        ),
        TradingViewSocket(
            label = "widgetdata",
            url = "wss://widgetdata.tradingview.com/socket.io/websocket$CHART_QUERY",
            origin = "https://www.tradingview.com",
            referer = "https://www.tradingview.com/chart/",
        ),
        TradingViewSocket(
            label = "prodata",
            url = "wss://prodata.tradingview.com/socket.io/websocket$CHART_QUERY",
            origin = "https://www.tradingview.com",
            referer = "https://www.tradingview.com/chart/",
        ),
        TradingViewSocket(
            label = "data-legacy",
            url = "wss://data.tradingview.com/socket.io/websocket",
            origin = "https://data.tradingview.com",
            referer = "https://www.tradingview.com/",
        ),
    )

    /** Live quotes, same rotation idea. The widget socket stays first. */
    val QUOTE: List<TradingViewSocket> = listOf(
        TradingViewSocket(
            label = "widgetdata",
            url = WIDGET_QUOTE_URL,
            origin = "https://www.tradingview.com",
            referer = WIDGET_REFERER,
        ),
        TradingViewSocket(
            label = "data",
            url = "wss://data.tradingview.com/socket.io/websocket$CHART_QUERY",
            origin = "https://www.tradingview.com",
            referer = "https://www.tradingview.com/chart/",
        ),
        TradingViewSocket(
            label = "prodata",
            url = "wss://prodata.tradingview.com/socket.io/websocket$CHART_QUERY",
            origin = "https://www.tradingview.com",
            referer = "https://www.tradingview.com/chart/",
        ),
    )

    /** HTTP scanner snapshot — the REST fallback used when every socket is down. */
    const val SCANNER_ROOT = "https://scanner.tradingview.com"
    const val SCANNER_BATCH = "$SCANNER_ROOT/global/scan"
    const val SCANNER_SINGLE = "$SCANNER_ROOT/symbol"
}
