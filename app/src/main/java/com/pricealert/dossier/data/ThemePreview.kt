package com.pricealert.dossier.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Session-only in-memory "this is what the theme would look like" channel.
 *
 * The web liquid style: the browser picker previews every change on the live
 * page (CSS custom properties), and only the Apply button persists. The phone
 * mirrors that - [set] drives [com.pricealert.dossier.MainActivity] to render
 * the picked pair without touching DataStore, [clear] puts the persisted theme
 * back. Nothing here survives a process death, and nothing is written to disk.
 */
object ThemePreview {

    private val _override = MutableStateFlow<Pair<String, String>?>(null)
    val override: StateFlow<Pair<String, String>?> = _override.asStateFlow()

    /** Show [background]/[filled] as the CUSTOM theme, immediately. */
    fun set(background: String, filled: String) {
        _override.value = background to filled
    }

    /** Drop the preview - the persisted theme is on screen again. */
    fun clear() {
        _override.value = null
    }
}
