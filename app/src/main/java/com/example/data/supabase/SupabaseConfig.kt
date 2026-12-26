package com.example.data.supabase

import com.example.BuildConfig

/**
 * Reads Supabase configuration exclusively from BuildConfig (populated via .env / AI Studio Secrets).
 * Never hardcode keys or service_role credentials in Kotlin source code.
 */
object SupabaseConfig {
    val supabaseUrl: String
        get() = runCatching { BuildConfig.SUPABASE_URL.trim().trimEnd('/') }.getOrDefault("")

    val publishableKey: String
        get() = runCatching { BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim() }.getOrDefault("")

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
        !isKeyConfigured -> "Not set in Secrets panel"
        publishableKey.length <= 14 -> "Configured"
        else -> "${publishableKey.take(14)}••••"
    }

    fun sanitizedUrlHint(): String = when {
        !isUrlValid -> "Add SUPABASE_URL in AI Studio Secrets"
        else -> supabaseUrl
    }
}
