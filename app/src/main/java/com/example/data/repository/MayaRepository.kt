package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ActionLog
import com.example.data.model.ActionStatus
import com.example.data.model.AuthSessionState
import com.example.data.model.AutomationRule
import com.example.data.model.EdgeDraftOutcome
import com.example.data.model.MayaMode
import com.example.data.model.MayaTone
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryNote
import com.example.data.model.SupabaseStatus
import com.example.data.model.UserProfile
import com.example.data.supabase.AuthCredentialsRequest
import com.example.data.supabase.ChatMayaMessage
import com.example.data.supabase.ChatMayaRequest
import com.example.data.supabase.DraftReplyRequest
import com.example.data.supabase.RouteIntentRequest
import com.example.data.supabase.SupabaseApi
import com.example.data.supabase.SupabaseConfig
import com.example.data.supabase.UnderstandScreenRequest
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

private val Context.mayaDataStore: DataStore<Preferences> by preferencesDataStore(name = "maya_prefs")

interface MayaRepository {
    val profileFlow: Flow<UserProfile>
    val rulesFlow: Flow<List<AutomationRule>>
    val logsFlow: Flow<List<ActionLog>>
    val memoriesFlow: Flow<List<MemoryNote>>
    val autonomousModeFlow: Flow<Boolean>
    val killSwitchFlow: Flow<Boolean>
    val voiceIdFlow: Flow<String>
    val aiModeIdFlow: Flow<String>
    val authSessionFlow: StateFlow<AuthSessionState>

    suspend fun saveProfile(profile: UserProfile)
    suspend fun saveVoiceId(voiceId: String)
    suspend fun saveAiModeId(modeId: String)
    suspend fun setAutonomousMode(enabled: Boolean)
    suspend fun setKillSwitch(active: Boolean)
    suspend fun upsertRule(rule: AutomationRule)
    suspend fun deleteRule(id: String)
    suspend fun addMemory(category: MemoryCategory, content: String): MemoryNote
    suspend fun deleteMemory(id: String)
    suspend fun appendLog(screenSummary: String, proposedAction: String, approved: Boolean, status: ActionStatus): ActionLog
    suspend fun testSupabaseConnection(): SupabaseStatus
    suspend fun syncWithSupabase(): SupabaseStatus
    suspend fun signIn(email: String, password: String): AuthSessionState
    suspend fun signUp(email: String, password: String): AuthSessionState
    suspend fun signOut()
    suspend fun draftReplyViaEdge(incomingMessage: String, preferredTone: String): EdgeDraftOutcome?
    suspend fun routeIntentViaEdge(utterance: String): String?
    suspend fun understandScreenViaEdge(appPackage: String, visibleText: String): String?
    suspend fun chatViaEdge(
        message: String,
        voiceName: String,
        displayName: String,
        deviceTime: String,
        batteryPercent: Int?,
        history: List<Pair<Boolean, String>>,
    ): String?
}

class DefaultMayaRepository(
    private val context: Context,
) : MayaRepository {

    private object Keys {
        val PROFILE_JSON = stringPreferencesKey("profile_json")
        val RULES_JSON = stringPreferencesKey("rules_json")
        val LOGS_JSON = stringPreferencesKey("logs_json")
        val MEMORIES_JSON = stringPreferencesKey("memories_json")
        val AUTONOMOUS = booleanPreferencesKey("autonomous_mode")
        val KILL_SWITCH = booleanPreferencesKey("kill_switch")
        val VOICE_ID = stringPreferencesKey("selected_voice_id")
        val AI_MODE_ID = stringPreferencesKey("selected_ai_mode_id")
    }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val profileAdapter = moshi.adapter(UserProfile::class.java)
    private val rulesAdapter = moshi.adapter<List<AutomationRule>>(
        Types.newParameterizedType(List::class.java, AutomationRule::class.java),
    )
    private val logsAdapter = moshi.adapter<List<ActionLog>>(
        Types.newParameterizedType(List::class.java, ActionLog::class.java),
    )
    private val memoriesAdapter = moshi.adapter<List<MemoryNote>>(
        Types.newParameterizedType(List::class.java, MemoryNote::class.java),
    )

    // Session access token stays strictly in memory (never written to plaintext preferences).
    @Volatile
    private var accessToken: String? = null

    private val _authSession = MutableStateFlow(AuthSessionState())
    override val authSessionFlow: StateFlow<AuthSessionState> = _authSession.asStateFlow()

    private val supabaseApi: SupabaseApi? by lazy {
        if (!SupabaseConfig.isUrlValid) return@lazy null
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        runCatching {
            Retrofit.Builder()
                .baseUrl("${SupabaseConfig.supabaseUrl}/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(SupabaseApi::class.java)
        }.getOrNull()
    }

    private fun bearerHeader(): String? = accessToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }

    override val profileFlow: Flow<UserProfile> = context.mayaDataStore.data.map { prefs ->
        val raw = prefs[Keys.PROFILE_JSON]
        if (raw.isNullOrBlank()) defaultProfile()
        else runCatching { profileAdapter.fromJson(raw) }.getOrNull() ?: defaultProfile()
    }

    override val rulesFlow: Flow<List<AutomationRule>> = context.mayaDataStore.data.map { prefs ->
        val raw = prefs[Keys.RULES_JSON]
        if (raw.isNullOrBlank()) defaultRules()
        else runCatching { rulesAdapter.fromJson(raw) }.getOrNull() ?: defaultRules()
    }

    override val logsFlow: Flow<List<ActionLog>> = context.mayaDataStore.data.map { prefs ->
        val raw = prefs[Keys.LOGS_JSON]
        if (raw.isNullOrBlank()) defaultLogs()
        else runCatching { logsAdapter.fromJson(raw) }.getOrNull() ?: defaultLogs()
    }

    override val memoriesFlow: Flow<List<MemoryNote>> = context.mayaDataStore.data.map { prefs ->
        val raw = prefs[Keys.MEMORIES_JSON]
        if (raw.isNullOrBlank()) defaultMemories()
        else runCatching { memoriesAdapter.fromJson(raw) }.getOrNull() ?: defaultMemories()
    }

    override val autonomousModeFlow: Flow<Boolean> = context.mayaDataStore.data.map { it[Keys.AUTONOMOUS] ?: false }

    override val killSwitchFlow: Flow<Boolean> = context.mayaDataStore.data.map { it[Keys.KILL_SWITCH] ?: false }

    override val voiceIdFlow: Flow<String> = context.mayaDataStore.data.map { it[Keys.VOICE_ID] ?: "aarohi" }

    override val aiModeIdFlow: Flow<String> = context.mayaDataStore.data.map { it[Keys.AI_MODE_ID] ?: "smart_ai" }

    override suspend fun saveVoiceId(voiceId: String) {
        context.mayaDataStore.edit { it[Keys.VOICE_ID] = voiceId }
    }

    override suspend fun saveAiModeId(modeId: String) {
        context.mayaDataStore.edit { it[Keys.AI_MODE_ID] = modeId }
    }

    override suspend fun saveProfile(profile: UserProfile) {
        val scopedProfile = _authSession.value.userId?.let { profile.copy(id = it) } ?: profile
        context.mayaDataStore.edit { prefs ->
            prefs[Keys.PROFILE_JSON] = profileAdapter.toJson(scopedProfile)
            prefs[Keys.VOICE_ID] = profile.voiceId
        }
        val api = supabaseApi ?: return
        val bearer = bearerHeader() ?: return
        withContext(Dispatchers.IO) {
            runCatching { api.upsertProfile(SupabaseConfig.publishableKey, bearer, profile = scopedProfile) }
        }
    }

    override suspend fun setAutonomousMode(enabled: Boolean) {
        context.mayaDataStore.edit { it[Keys.AUTONOMOUS] = enabled }
    }

    override suspend fun setKillSwitch(active: Boolean) {
        context.mayaDataStore.edit { it[Keys.KILL_SWITCH] = active }
    }

    override suspend fun upsertRule(rule: AutomationRule) {
        val scoped = _authSession.value.userId?.let { rule.copy(userId = it) } ?: rule
        val current = rulesFlow.first().toMutableList()
        val idx = current.indexOfFirst { it.id == scoped.id }
        if (idx >= 0) current[idx] = scoped else current.add(0, scoped)
        context.mayaDataStore.edit { prefs ->
            prefs[Keys.RULES_JSON] = rulesAdapter.toJson(current)
        }
        val api = supabaseApi ?: return
        val bearer = bearerHeader() ?: return
        withContext(Dispatchers.IO) {
            runCatching { api.upsertRule(SupabaseConfig.publishableKey, bearer, rule = scoped) }
        }
    }

    override suspend fun deleteRule(id: String) {
        val updated = rulesFlow.first().filterNot { it.id == id }
        context.mayaDataStore.edit { prefs ->
            prefs[Keys.RULES_JSON] = rulesAdapter.toJson(updated)
        }
        val api = supabaseApi ?: return
        val bearer = bearerHeader() ?: return
        withContext(Dispatchers.IO) {
            runCatching { api.deleteRule(SupabaseConfig.publishableKey, bearer, eqId = "eq.$id") }
        }
    }

    override suspend fun addMemory(category: MemoryCategory, content: String): MemoryNote {
        val uid = _authSession.value.userId ?: profileFlow.first().id
        val note = MemoryNote(
            id = UUID.randomUUID().toString(),
            userId = uid,
            category = category.apiValue,
            content = content.trim(),
            updatedAt = isoNow(),
        )
        val updated = listOf(note) + memoriesFlow.first()
        context.mayaDataStore.edit { prefs ->
            prefs[Keys.MEMORIES_JSON] = memoriesAdapter.toJson(updated)
        }
        val api = supabaseApi
        val bearer = bearerHeader()
        if (api != null && bearer != null) {
            withContext(Dispatchers.IO) {
                runCatching { api.upsertMemoryNote(SupabaseConfig.publishableKey, bearer, note = note) }
            }
        }
        return note
    }

    override suspend fun deleteMemory(id: String) {
        val updated = memoriesFlow.first().filterNot { it.id == id }
        context.mayaDataStore.edit { prefs ->
            prefs[Keys.MEMORIES_JSON] = memoriesAdapter.toJson(updated)
        }
        val api = supabaseApi ?: return
        val bearer = bearerHeader() ?: return
        withContext(Dispatchers.IO) {
            runCatching { api.deleteMemoryNote(SupabaseConfig.publishableKey, bearer, eqId = "eq.$id") }
        }
    }

    override suspend fun appendLog(
        screenSummary: String,
        proposedAction: String,
        approved: Boolean,
        status: ActionStatus,
    ): ActionLog {
        val uid = _authSession.value.userId ?: profileFlow.first().id
        val log = ActionLog(
            id = UUID.randomUUID().toString(),
            userId = uid,
            screenSummary = screenSummary,
            proposedAction = proposedAction,
            approvedByUser = approved,
            status = status.apiValue,
            createdAt = isoNow(),
        )
        val updated = (listOf(log) + logsFlow.first()).take(80)
        context.mayaDataStore.edit { prefs ->
            prefs[Keys.LOGS_JSON] = logsAdapter.toJson(updated)
        }
        val api = supabaseApi
        val bearer = bearerHeader()
        if (api != null && bearer != null) {
            withContext(Dispatchers.IO) {
                runCatching { api.insertActionLog(SupabaseConfig.publishableKey, bearer, log = log) }
            }
        }
        return log
    }

    override suspend fun signIn(email: String, password: String): AuthSessionState = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.length < 6) {
            return@withContext AuthSessionState(errorMessage = "Enter a valid email and 6+ character password.").also {
                _authSession.value = it
            }
        }
        val api = supabaseApi
        if (api == null || !SupabaseConfig.isLiveReady) {
            return@withContext AuthSessionState(
                errorMessage = "Configure SUPABASE_URL & SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets first.",
            ).also { _authSession.value = it }
        }

        _authSession.value = _authSession.value.copy(isBusy = true, errorMessage = null)
        runCatching {
            val res = api.signInWithPassword(
                apiKey = SupabaseConfig.publishableKey,
                credentials = AuthCredentialsRequest(cleanEmail, password),
            )
            if (res.isSuccessful) {
                val body = res.body()
                val token = body?.accessToken
                val uid = body?.user?.id
                if (!token.isNullOrBlank() && !uid.isNullOrBlank()) {
                    accessToken = token
                    AuthSessionState(isSignedIn = true, userId = uid, email = body.user.email ?: cleanEmail)
                } else {
                    AuthSessionState(errorMessage = "Signed in, but no session token returned.")
                }
            } else {
                AuthSessionState(errorMessage = "Sign-in failed (HTTP ${res.code()}). Check email/password.")
            }
        }.getOrElse { err ->
            AuthSessionState(errorMessage = "Network error (${err.javaClass.simpleName}).")
        }.also { _authSession.value = it }
    }

    override suspend fun signUp(email: String, password: String): AuthSessionState = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.length < 6) {
            return@withContext AuthSessionState(errorMessage = "Enter a valid email and 6+ character password.").also {
                _authSession.value = it
            }
        }
        val api = supabaseApi
        if (api == null || !SupabaseConfig.isLiveReady) {
            return@withContext AuthSessionState(
                errorMessage = "Configure SUPABASE_URL & SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets first.",
            ).also { _authSession.value = it }
        }

        _authSession.value = _authSession.value.copy(isBusy = true, errorMessage = null)
        runCatching {
            val res = api.signUp(
                apiKey = SupabaseConfig.publishableKey,
                credentials = AuthCredentialsRequest(cleanEmail, password),
            )
            if (res.isSuccessful) {
                val body = res.body()
                val token = body?.accessToken
                val uid = body?.user?.id
                if (!token.isNullOrBlank() && !uid.isNullOrBlank()) {
                    accessToken = token
                    AuthSessionState(isSignedIn = true, userId = uid, email = body.user.email ?: cleanEmail)
                } else {
                    AuthSessionState(
                        isSignedIn = false,
                        email = cleanEmail,
                        errorMessage = "Account created! Verify your email, then Sign In.",
                    )
                }
            } else {
                AuthSessionState(errorMessage = "Sign-up failed (HTTP ${res.code()}).")
            }
        }.getOrElse { err ->
            AuthSessionState(errorMessage = "Network error (${err.javaClass.simpleName}).")
        }.also { _authSession.value = it }
    }

    override suspend fun signOut() {
        val api = supabaseApi
        val bearer = bearerHeader()
        if (api != null && bearer != null) {
            withContext(Dispatchers.IO) {
                runCatching { api.signOut(SupabaseConfig.publishableKey, bearer) }
            }
        }
        accessToken = null
        _authSession.value = AuthSessionState()
    }

    override suspend fun draftReplyViaEdge(incomingMessage: String, preferredTone: String): EdgeDraftOutcome? =
        withContext(Dispatchers.IO) {
            val api = supabaseApi ?: return@withContext null
            val bearer = bearerHeader() ?: return@withContext null
            runCatching {
                val res = api.draftReply(
                    apiKey = SupabaseConfig.publishableKey,
                    bearer = bearer,
                    request = DraftReplyRequest(incomingMessage, preferredTone),
                )
                val body = res.body()
                if (res.isSuccessful && body != null && body.draftReply.isNotBlank()) {
                    EdgeDraftOutcome(
                        draftText = body.draftReply,
                        memoriesReferenced = body.memoriesReferenced,
                        source = "Supabase Edge",
                    )
                } else {
                    null
                }
            }.getOrNull()
        }

    override suspend fun routeIntentViaEdge(utterance: String): String? = withContext(Dispatchers.IO) {
        val api = supabaseApi ?: return@withContext null
        val bearer = bearerHeader() ?: return@withContext null
        runCatching {
            val res = api.routeIntent(
                apiKey = SupabaseConfig.publishableKey,
                bearer = bearer,
                request = RouteIntentRequest(utterance),
            )
            if (res.isSuccessful) res.body()?.intent else null
        }.getOrNull()
    }

    override suspend fun understandScreenViaEdge(appPackage: String, visibleText: String): String? =
        withContext(Dispatchers.IO) {
            val api = supabaseApi ?: return@withContext null
            val bearer = bearerHeader() ?: return@withContext null
            runCatching {
                val res = api.understandScreen(
                    apiKey = SupabaseConfig.publishableKey,
                    bearer = bearer,
                    request = UnderstandScreenRequest(appPackage, visibleText),
                )
                if (res.isSuccessful) res.body()?.screenSummary else null
            }.getOrNull()
        }

    override suspend fun chatViaEdge(
        message: String,
        voiceName: String,
        displayName: String,
        deviceTime: String,
        batteryPercent: Int?,
        history: List<Pair<Boolean, String>>,
    ): String? = withContext(Dispatchers.IO) {
        val api = supabaseApi ?: return@withContext null
        val bearer = bearerHeader() ?: return@withContext null
        runCatching {
            val res = api.chatMaya(
                apiKey = SupabaseConfig.publishableKey,
                bearer = bearer,
                request = ChatMayaRequest(
                    message = message,
                    voiceName = voiceName,
                    displayName = displayName,
                    deviceTime = deviceTime,
                    batteryPercent = batteryPercent,
                    history = history.takeLast(8).map { (fromMaya, text) ->
                        ChatMayaMessage(role = if (fromMaya) "assistant" else "user", content = text)
                    },
                ),
            )
            res.body()?.reply?.takeIf { res.isSuccessful && it.isNotBlank() }
        }.getOrNull()
    }

    override suspend fun testSupabaseConnection(): SupabaseStatus = withContext(Dispatchers.IO) {
        val urlOk = SupabaseConfig.isUrlValid
        val keyOk = SupabaseConfig.isKeyConfigured
        if (!urlOk || !keyOk) {
            return@withContext SupabaseStatus(
                urlConfigured = urlOk,
                keyConfigured = keyOk,
                modeLabel = "Local Vault",
                lastSyncMessage = when {
                    !urlOk && !keyOk -> "Add SUPABASE_URL & SUPABASE_PUBLISHABLE_KEY in Secrets panel to go live."
                    !urlOk -> "Missing SUPABASE_URL in AI Studio Secrets — running safely on local DataStore."
                    else -> "Missing SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets."
                },
            )
        }

        val api = supabaseApi ?: return@withContext SupabaseStatus(
            urlConfigured = false,
            keyConfigured = true,
            modeLabel = "Config Error",
            lastSyncMessage = "SUPABASE_URL must be a valid https:// project URL.",
        )

        runCatching {
            val response = api.authSettings(SupabaseConfig.publishableKey)
                .takeIf { it.isSuccessful }
                ?: api.healthCheck(SupabaseConfig.publishableKey)
            if (response.isSuccessful) {
                SupabaseStatus(
                    urlConfigured = true,
                    keyConfigured = true,
                    modeLabel = if (bearerHeader() != null) "Supabase Live" else "Connected · Sign In",
                    lastSyncMessage = if (bearerHeader() != null) {
                        "Connected to Supabase & RLS session active! Tap Sync Now anytime."
                    } else {
                        "Connected to Supabase! Sign in above to activate owner-only RLS sync."
                    },
                )
            } else {
                SupabaseStatus(
                    urlConfigured = true,
                    keyConfigured = true,
                    modeLabel = "Auth Check (${response.code()})",
                    lastSyncMessage = "Endpoint reached (HTTP ${response.code()}). Verify publishable key & SQL migration.",
                )
            }
        }.getOrElse { err ->
            SupabaseStatus(
                urlConfigured = true,
                keyConfigured = true,
                modeLabel = "Offline Fallback",
                lastSyncMessage = "Couldn't reach Supabase right now (${err.javaClass.simpleName}). Local state is safe.",
            )
        }
    }

    private fun ensureUuid(raw: String): String =
        runCatching { UUID.fromString(raw).toString() }
            .getOrElse { UUID.nameUUIDFromBytes("maya:$raw".toByteArray(Charsets.UTF_8)).toString() }

    override suspend fun syncWithSupabase(): SupabaseStatus = withContext(Dispatchers.IO) {
        val api = supabaseApi
        val bearer = bearerHeader()
        val uid = _authSession.value.userId
        if (!SupabaseConfig.isLiveReady || api == null) {
            return@withContext testSupabaseConnection()
        }
        if (bearer == null || uid == null) {
            return@withContext SupabaseStatus(
                urlConfigured = true,
                keyConfigured = true,
                modeLabel = "Sign In Required",
                lastSyncMessage = "Sign in with your Supabase account first so RLS allows reading & writing your rows.",
            )
        }

        runCatching {
            val localProfile = profileFlow.first().copy(id = uid)
            val profileRes = api.upsertProfile(SupabaseConfig.publishableKey, bearer, profile = localProfile)
            if (!profileRes.isSuccessful) {
                return@withContext SupabaseStatus(
                    urlConfigured = true,
                    keyConfigured = true,
                    modeLabel = "Migration Needed (${profileRes.code()})",
                    lastSyncMessage = "Run supabase/migrations/20261225000000_maya_schema.sql in Supabase SQL Editor first.",
                )
            }

            // Push local rules, notes, and logs using deterministic UUIDs so PostgREST uuid columns accept them cleanly.
            rulesFlow.first().forEach { rule ->
                api.upsertRule(
                    SupabaseConfig.publishableKey,
                    bearer,
                    rule = rule.copy(id = ensureUuid(rule.id), userId = uid),
                )
            }
            memoriesFlow.first().forEach { note ->
                api.upsertMemoryNote(
                    SupabaseConfig.publishableKey,
                    bearer,
                    note = note.copy(id = ensureUuid(note.id), userId = uid),
                )
            }
            logsFlow.first().take(25).forEach { log ->
                api.insertActionLog(
                    SupabaseConfig.publishableKey,
                    bearer,
                    log = log.copy(id = ensureUuid(log.id), userId = uid),
                )
            }

            val remoteProfiles = api.getProfiles(SupabaseConfig.publishableKey, bearer).body()
            val remoteRules = api.getAutomationRules(SupabaseConfig.publishableKey, bearer).body()
            val remoteNotes = api.getMemoryNotes(SupabaseConfig.publishableKey, bearer).body()
            val remoteLogs = api.getActionLogs(SupabaseConfig.publishableKey, bearer).body()

            context.mayaDataStore.edit { prefs ->
                remoteProfiles?.firstOrNull()?.let { prefs[Keys.PROFILE_JSON] = profileAdapter.toJson(it) }
                if (!remoteRules.isNullOrEmpty()) prefs[Keys.RULES_JSON] = rulesAdapter.toJson(remoteRules)
                if (!remoteNotes.isNullOrEmpty()) prefs[Keys.MEMORIES_JSON] = memoriesAdapter.toJson(remoteNotes)
                if (!remoteLogs.isNullOrEmpty()) prefs[Keys.LOGS_JSON] = logsAdapter.toJson(remoteLogs)
            }

            SupabaseStatus(
                urlConfigured = true,
                keyConfigured = true,
                modeLabel = "Synced Live",
                lastSyncMessage = "Synced ${remoteRules?.size ?: 0} rules, ${remoteNotes?.size ?: 0} notes, ${remoteLogs?.size ?: 0} logs.",
            )
        }.getOrElse { err ->
            SupabaseStatus(
                urlConfigured = true,
                keyConfigured = true,
                modeLabel = "Sync Failed",
                lastSyncMessage = "Couldn't sync right now (${err.javaClass.simpleName}). Local DataStore kept safe.",
            )
        }
    }

    private fun isoNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun defaultProfile() = UserProfile(
        id = "local-user",
        displayName = "Dost",
        preferredTone = MayaTone.HINGLISH_WARM.apiValue,
        activeMode = MayaMode.SIDEKICK.apiValue,
        wakeWordEnabled = true,
    )

    private fun defaultRules() = listOf(
        AutomationRule(
            id = ensureUuid("rule-whatsapp-arjun"),
            appPackage = "com.whatsapp",
            triggerKeyword = "match|coffee|late|pahunch",
            autoReplyEnabled = true,
            systemPrompt = "Keep WhatsApp replies warm Hinglish, under 2 short lines, always ask before sending.",
        ),
        AutomationRule(
            id = ensureUuid("rule-whatsapp-family"),
            appPackage = "com.whatsapp",
            triggerKeyword = "mom|dad|ghar|chai|dinner",
            autoReplyEnabled = false,
            systemPrompt = "Respectful, caring tone for family messages. Never auto-send without approval.",
        ),
        AutomationRule(
            id = ensureUuid("rule-youtube-media"),
            appPackage = "com.google.android.youtube",
            triggerKeyword = "pause|resume|rok",
            autoReplyEnabled = true,
            systemPrompt = "Quick media pause/resume when hands-free wake command is received.",
        ),
    )

    private fun defaultMemories() = listOf(
        MemoryNote(
            id = ensureUuid("mem-1"),
            category = MemoryCategory.PEOPLE.apiValue,
            content = "Mom prefers a quick heads-up 15 mins before dinner and loves adrak chai.",
            updatedAt = isoNow(),
        ),
        MemoryNote(
            id = ensureUuid("mem-2"),
            category = MemoryCategory.STYLE.apiValue,
            content = "Keep casual friend replies in friendly Hinglish—no stiff corporate phrasing.",
            updatedAt = isoNow(),
        ),
        MemoryNote(
            id = ensureUuid("mem-3"),
            category = MemoryCategory.ROUTINES.apiValue,
            content = "Avoid sending auto-replies while Focus mode is active except urgent family pings.",
            updatedAt = isoNow(),
        ),
    )

    private fun defaultLogs() = listOf(
        ActionLog(
            id = ensureUuid("log-1"),
            screenSummary = "WhatsApp · Arjun: \"Aaj shaam 6 baje turf pe mil rahe hain?\"",
            proposedAction = "Drafted reply: \"Arre haan bhai, 6 baje pakka! Bas boots ready kar raha hoon.\"",
            approvedByUser = true,
            status = ActionStatus.EXECUTED.apiValue,
            createdAt = isoNow(),
        ),
        ActionLog(
            id = ensureUuid("log-2"),
            screenSummary = "YouTube · Focus Lo-Fi Beats",
            proposedAction = "Suggested: Pause playback during incoming call",
            approvedByUser = false,
            status = ActionStatus.DISMISSED.apiValue,
            createdAt = isoNow(),
        ),
    )
}
