package com.pricealert.dossier.data.admin

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Carries "open this screen" from a tapped notification to the navigation host. */
object AdminNav {
    const val EXTRA = "pa_route"

    private val _route = MutableStateFlow<String?>(null)
    val route: StateFlow<String?> = _route

    /** Call from `onCreate` and `onNewIntent`. */
    fun handle(intent: Intent?) {
        val target = intent?.getStringExtra(EXTRA) ?: return
        intent.removeExtra(EXTRA)
        _route.value = target
    }

    fun consume() {
        _route.value = null
    }

    /**
     * Navigate from inside the app rather than from a notification tap.
     *
     * Used by article buttons whose action is `type: "route"`. The route has
     * already been checked against the nav host's own destinations when it was
     * parsed (`ArticleParser`), so this only ever carries a screen that exists.
     */
    fun open(route: String) {
        _route.value = route
    }
}
