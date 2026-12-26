package com.example.data.supabase

import com.example.BuildConfig

/**
 * Reads Supabase configuration exclusively from BuildConfig (populated via .env / AI Studio Secrets).
 * Never hardcode API keys or service_role credentials in Kotlin source code.
 */
object SupabaseConfig {
    internal fun normalizeUrl(raw: String): String =
        raw.trim().removeSurrounding("\"").removeSurrounding("'").trimEnd('/')

    internal fun normalizeKey(raw: String): String =
        raw.trim().removeSurrounding("\"").removeSurrounding("'")

    val supabaseUrl: String
        get() = runCatching { normalizeUrl(BuildConfig.SUPABASE_URL) }.getOrDefault("")

    val publishableKey: String
        get() = runCatching { normalizeKey(BuildConfig.SUPABASE_PUBLISHABLE_KEY) }.getOrDefault("")

    val isUrlValid: Boolean
        get() = supabaseUrl.startsWith("https://") &&
            !supabaseUrl.contains("YOUR_PROJECT_REF", ignoreCase = true) &&
            supabaseUrl.length > 16

    val isKeyConfigured: Boolean
        get() = publishableKey.isNotBlank() &&
            !publishableKey.contains("YOUR_SUPABASE_PUBLISHABLE_KEY", ignoreCase = true)

    val isLiveReady: Boolean
        get() = isUrlValid && isKeyConfigured

    fun maskedKeyHint(): String = when {
        !isKeyConfigured -> "Set SUPABASE_PUBLISHABLE_KEY in Secrets"
        publishableKey.length <= 14 -> "Configured"
        else -> "${publishableKey.take(14)}••••"
    }

    fun sanitizedUrlHint(): String = when {
        !isUrlValid -> "Set SUPABASE_URL in AI Studio Secrets"
        else -> supabaseUrl
    }
}
