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
    /** Suggested model; freeNote specifies whether free access depends on account tier. */
    val freeModel: String = "",
    val freeLabel: String = "Use free model router",
    val freeNote: String = "Free access depends on your account and provider pricing; check before use.",
)

val PROVIDER_CATALOG: List<ProviderCatalog> = listOf(
    ProviderCatalog(
        id = "demo",
        name = "Offline app guide",
        hint = "app help · offline · no key required",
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
        freeNote = "Mistral Labs models (labs- prefix) are free but experimental, may be retired, and do not support data collection opt-out. Check the current Labs list before entering a model ID.",
    ),
    ProviderCatalog(
        id = "openai",
        name = "OpenAI",
        hint = "api.openai.com",
        kind = "openai",
        baseUrl = "https://api.openai.com/v1",
        models = listOf("gpt-4o", "gpt-4o-mini", "gpt-4.1", "gpt-4.1-mini"),
        defaultModel = "gpt-4o-mini",
        freeNote = "OpenAI API does not offer a generally free chat model. Trial credits, if available, depend on your account.",
    ),
    ProviderCatalog(
        id = "anthropic",
        name = "Anthropic",
        hint = "api.anthropic.com",
        kind = "anthropic",
        baseUrl = "https://api.anthropic.com/v1",
        models = listOf("claude-sonnet-4-5", "claude-haiku-4-5", "claude-opus-4-1"),
        defaultModel = "claude-sonnet-4-5",
        freeNote = "Anthropic API does not offer a generally free chat model. Trial credits, if available, depend on your account.",
    ),
    ProviderCatalog(
        id = "groq",
        name = "Groq",
        hint = "api.groq.com · fast inference",
        kind = "openai",
        baseUrl = "https://api.groq.com/openai/v1",
        models = listOf("openai/gpt-oss-20b", "openai/gpt-oss-120b"),
        defaultModel = "openai/gpt-oss-20b",
        freeModel = "openai/gpt-oss-20b",
        freeLabel = "Choose free-plan model",
        freeNote = "Available on Groq's free plan within its limits. This model is billed on paid plans; verify your organization plan before use.",
    ),
    ProviderCatalog(
        id = "google",
        name = "Google Gemini",
        hint = "generativelanguage.googleapis.com",
        kind = "google",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        models = listOf("gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-2.5-pro"),
        defaultModel = "gemini-2.5-flash",
        freeModel = "gemini-2.5-flash-lite",
        freeLabel = "Choose free-tier model",
        freeNote = "Gemini 2.5 Flash-Lite is free within the Free Tier quota. A paid project is billed; verify the API key's project and billing tier first.",
    ),
    ProviderCatalog(
        id = "opencode",
        name = "OpenCode Console",
        hint = "OpenCode Console · OpenAI-compatible",
        kind = "openai",
        baseUrl = "https://opencode.ai/inference/openai/v1",
        models = listOf("glm-5.3-flash", "glm-5.3", "kimi-k3"),
        defaultModel = "glm-5.3-flash",
        freeNote = "OpenCode free-tier chat models require the OpenCode client; Console API usage may be billed.",
    ),
    ProviderCatalog(
        id = "nvidia",
        name = "NVIDIA NIM",
        hint = "NVIDIA hosted inference · account limits apply",
        kind = "openai",
        baseUrl = "https://integrate.api.nvidia.com/v1",
        models = listOf("meta/llama-3.3-70b-instruct", "meta/llama-3.1-8b-instruct"),
        defaultModel = "meta/llama-3.3-70b-instruct",
        freeModel = "meta/llama-3.3-70b-instruct",
        freeLabel = "Choose trial model",
        freeNote = "NVIDIA API Catalog access may have free trial credits or limits; availability and charges depend on your account. Check before use.",
    ),
    ProviderCatalog(
        id = "openrouter",
        name = "OpenRouter",
        hint = "openrouter.ai · free model router available",
        kind = "openai",
        baseUrl = "https://openrouter.ai/api/v1",
        models = listOf("openrouter/free"),
        defaultModel = "openrouter/free",
        freeModel = "openrouter/free",
        freeNote = "The free router selects an available free model; limits and privacy policies apply.",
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
