package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import org.json.JSONObject

private const val TAG = "AppCheckInit"

// Contract keys defined by Firebase App Check SDK & runtime harness — do not rename.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private val initLock = Any()

/**
 * Guarantees the default [FirebaseApp] is initialized before any Firebase AI or App Check call.
 *
 * Handles:
 * - Standard `FirebaseInitProvider` / `FirebaseOptions.fromResource(context)` initialization
 * - Explicit resource lookup across `packageName`, `BuildConfig.APPLICATION_ID`, and `com.example`
 *   (protects against OEM resource-package lookup quirks on ColorOS/MIUI/etc.)
 * - Background service starts where `MainActivity.onCreate()` may not have run yet
 */
fun ensureFirebaseApp(context: Context): FirebaseApp? = synchronized(initLock) {
    val appCtx = context.applicationContext ?: context

    val existing = runCatching { FirebaseApp.getApps(appCtx) }.getOrDefault(emptyList())
    if (existing.isNotEmpty()) {
        return@synchronized runCatching { FirebaseApp.getInstance() }.getOrNull() ?: existing.first()
    }

    // 1. Standard google-services resource initialization
    val standard = runCatching { FirebaseApp.initializeApp(appCtx) }
        .onFailure { Log.w(TAG, "Standard FirebaseApp.initializeApp(context) threw", it) }
        .getOrNull()
    if (standard != null) {
        Log.d(TAG, "FirebaseApp initialized via standard resource loader: ${standard.options.projectId}")
        return@synchronized standard
    }

    // 2. Fallback: explicit string resource lookup across candidate packages
    val fromExplicitRes = buildOptionsFromResources(appCtx)
        ?: buildOptionsFromAssets(appCtx)
    if (fromExplicitRes != null) {
        val created = runCatching { FirebaseApp.initializeApp(appCtx, fromExplicitRes) }
            .onFailure { Log.e(TAG, "Explicit FirebaseApp.initializeApp(context, options) failed", it) }
            .getOrNull()
        if (created != null) {
            Log.d(TAG, "FirebaseApp initialized via explicit options fallback: ${created.options.projectId}")
            return@synchronized created
        }
    }

    Log.e(
        TAG,
        "FirebaseApp could not be initialized. Check that app/google-services.json was present during build. " +
            "pkg=${appCtx.packageName}, appId=${BuildConfig.APPLICATION_ID}",
    )
    return@synchronized null
}

private fun buildOptionsFromResources(context: Context): FirebaseOptions? {
    val res = context.resources
    val candidatePackages = listOf(context.packageName, BuildConfig.APPLICATION_ID, "com.example").distinct()

    fun findString(key: String): String? {
        for (pkg in candidatePackages) {
            val id = res.getIdentifier(key, "string", pkg)
            if (id != 0) {
                val value = runCatching { res.getString(id) }.getOrNull()
                if (!value.isNullOrBlank()) return value
            }
        }
        return null
    }

    val appId = findString("google_app_id") ?: return null
    val apiKey = findString("google_api_key") ?: return null
    val projectId = findString("project_id")
    val gcmSenderId = findString("gcm_defaultSenderId")
    val storageBucket = findString("google_storage_bucket")
    val databaseUrl = findString("firebase_database_url")

    return FirebaseOptions.Builder()
        .setApplicationId(appId)
        .setApiKey(apiKey)
        .apply {
            if (!projectId.isNullOrBlank()) setProjectId(projectId)
            if (!gcmSenderId.isNullOrBlank()) setGcmSenderId(gcmSenderId)
            if (!storageBucket.isNullOrBlank()) setStorageBucket(storageBucket)
            if (!databaseUrl.isNullOrBlank()) setDatabaseUrl(databaseUrl)
        }
        .build()
}

private fun buildOptionsFromAssets(context: Context): FirebaseOptions? = runCatching {
    val jsonText = context.assets.open("google-services.json").bufferedReader().use { it.readText() }
    val root = JSONObject(jsonText)
    val projectInfo = root.optJSONObject("project_info") ?: return@runCatching null
    val clients = root.optJSONArray("client") ?: return@runCatching null
    if (clients.length() == 0) return@runCatching null

    var matched = clients.getJSONObject(0)
    for (i in 0 until clients.length()) {
        val candidate = clients.getJSONObject(i)
        val pkg = candidate.optJSONObject("client_info")
            ?.optJSONObject("android_client_info")
            ?.optString("package_name")
        if (pkg == context.packageName || pkg == BuildConfig.APPLICATION_ID) {
            matched = candidate
            break
        }
    }

    val appId = matched.optJSONObject("client_info")?.optString("mobilesdk_app_id")?.takeIf { it.isNotBlank() }
        ?: return@runCatching null
    val apiKey = matched.optJSONArray("api_key")?.optJSONObject(0)?.optString("current_key")?.takeIf { it.isNotBlank() }
        ?: return@runCatching null
    val projectId = projectInfo.optString("project_id").takeIf { it.isNotBlank() }
    val projectNumber = projectInfo.optString("project_number").takeIf { it.isNotBlank() }
    val storageBucket = projectInfo.optString("storage_bucket").takeIf { it.isNotBlank() }

    FirebaseOptions.Builder()
        .setApplicationId(appId)
        .setApiKey(apiKey)
        .apply {
            if (projectId != null) setProjectId(projectId)
            if (projectNumber != null) setGcmSenderId(projectNumber)
            if (storageBucket != null) setStorageBucket(storageBucket)
        }
        .build()
}.getOrNull()

/**
 * Configures Firebase App Check before any UI rendering, ViewModel creation, or Firebase AI call.
 * MUST be invoked from `MainActivity.onCreate()` with the launch `intent` (never from `Application`).
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val app = ensureFirebaseApp(context) ?: run {
            Log.e(TAG, "Skipping App Check installation because FirebaseApp failed to initialize.")
            return
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = app.persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE,
                )
                // Synchronous commit() is mandatory so DebugAppCheckProviderFactory reads it immediately.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
