package com.pricealert.dossier.data.indicators

import com.pricealert.dossier.data.db.IndicatorScriptEntity
import java.security.MessageDigest

/** Identify only the exact v5 source supplied by the user, not arbitrary scripts. */
internal object OrderBlockCompatibility {
    const val BUNDLED_ID = "builtin-smc_order_blocks_v5_confirmed"
    private const val USER_SOURCE_SHA256 = "356e1f12f3334459b12eb5f0aaaf16e8a4c30f3f389671512f141ef8b99b7f89"

    fun isOriginal(code: String): Boolean {
        val normalized = code.replace("\r\n", "\n").replace('\r', '\n').trim()
        val hash = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return hash == USER_SOURCE_SHA256
    }

    /** Show a single choice for byte-equivalent originals and the bundled copy; do not delete anything. */
    fun library(items: List<IndicatorScriptEntity>): List<IndicatorScriptEntity> {
        val originals = items.filter { !it.builtIn && isOriginal(it.code) }
        val chosen = originals.firstOrNull() ?: return items
        return items.filter { it.id != BUNDLED_ID && (!originals.contains(it) || it.id == chosen.id) }
    }

    /** Input IDs contain line numbers. Carry original v5 display values into the corrected copy. */
    fun settings(code: String, values: Map<String, String>): Map<String, String> {
        if (!isOriginal(code)) return values
        val shifted = mapOf(
            "bool:show_premium_discount_zones:" to (22 to 20),
            "bool:show_info_table:" to (23 to 21),
            "color:tier_a_color:" to (24 to 22),
            "color:tier_b_color:" to (25 to 23),
            "color:tier_c_color:" to (26 to 24),
        )
        val out = values.toMutableMap()
        for ((prefix, lines) in shifted) {
            for ((id, value) in values) {
                val start = "$prefix${lines.first}_"
                if (id.startsWith(start)) out.putIfAbsent("$prefix${lines.second}_" + id.removePrefix(start), value)
            }
        }
        return out
    }
}
