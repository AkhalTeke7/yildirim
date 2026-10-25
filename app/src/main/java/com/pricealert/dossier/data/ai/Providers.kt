package com.pricealert.dossier.data.ai

/**
 * Provider catalog mirroring js/aiCore.js. In this fully-local build the keys
 * live on the device and the app calls each provider directly — no Worker proxy.
 */
data class ProviderCatalog(
    val id: String,
    val name: String,
    val hint: String,
    val kind: String,           // demo | openai | anthropic | google
    val baseUrl: String,
    val keyless: Boolean = false,
    val requiresBaseUrl: Boolean = false,
    val models: List<String> = emptyList(),
    val defaultModel: String = "",
)

val PROVIDER_CATALOG: List<ProviderCatalog> = listOf(
    ProviderCatalog(
        id = "demo",
        name = "Demo channel",
        hint = "offline · no key required",
        kind = "demo",
        baseUrl = "",
        keyless = true,
        models = listOf("dossier-demo"),
        defaultModel = "dossier-demo",
    ),
    ProviderCatalog(
        id = "mistral",
        name = "Mistral AI",
        hint = "api.mistral.ai",
        kind = "openai",
        baseUrl = "https://api.mistral.ai/v1",
        models = listOf("mistral-large-latest", "mistral-medium-latest", "mistral-small-latest", "open-mistral-nemo"),
        defaultModel = "mistral-large-latest",
    ),
    ProviderCatalog(
        id = "openai",
        name = "OpenAI",
        hint = "api.openai.com",
        kind = "openai",
        baseUrl = "https://api.openai.com/v1",
        models = listOf("gpt-4o", "gpt-4o-mini", "gpt-4.1", "gpt-4.1-mini"),
        defaultModel = "gpt-4o-mini",
    ),
    ProviderCatalog(
        id = "anthropic",
        name = "Anthropic",
        hint = "api.anthropic.com",
        kind = "anthropic",
        baseUrl = "https://api.anthropic.com/v1",
        models = listOf("claude-sonnet-4-5", "claude-haiku-4-5", "claude-opus-4-1"),
        defaultModel = "claude-sonnet-4-5",
    ),
    ProviderCatalog(
        id = "groq",
        name = "Groq",
        hint = "api.groq.com · fast inference",
        kind = "openai",
        baseUrl = "https://api.groq.com/openai/v1",
        models = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "mixtral-8x7b-32768"),
        defaultModel = "llama-3.3-70b-versatile",
    ),
    ProviderCatalog(
        id = "google",
        name = "Google Gemini",
        hint = "generativelanguage.googleapis.com",
        kind = "google",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        models = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"),
        defaultModel = "gemini-2.5-flash",
    ),
    ProviderCatalog(
        id = "custom",
        name = "Custom endpoint",
        hint = "any OpenAI-compatible API",
        kind = "openai",
        baseUrl = "",
        requiresBaseUrl = true,
    ),
)

fun providerById(id: String): ProviderCatalog? =
    PROVIDER_CATALOG.firstOrNull { it.id == id }
        ?: if (id.startsWith("custom", ignoreCase = true)) {
            PROVIDER_CATALOG.first { it.id == "custom" }.copy(id = id, name = "Custom — $id")
        } else null

/** Same masking rule as the website: first 3 chars, eight bullets, last 4. */
fun maskKey(key: String): String? {
    val value = key.trim()
    if (value.isEmpty()) return null
    val head = value.take(3)
    val tail = if (value.length >= 7) value.takeLast(4) else ""
    return "$head${"•".repeat(8)}$tail"
}

fun validateKey(key: String): String? {
    val value = key.trim()
    if (value.length < 8) return "Key looks too short (min 8 characters)"
    if (value.length > 256) return "Key is too long (max 256 characters)"
    if (value.any { it.isWhitespace() || it.code in 0..31 }) {
        return "Key must not contain whitespace or control characters"
    }
    return null
}
