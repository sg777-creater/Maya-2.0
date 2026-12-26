package com.example.data.supabase

import com.example.data.model.ActionLog
import com.example.data.model.AutomationRule
import com.example.data.model.MemoryNote
import com.example.data.model.UserProfile
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class AuthCredentialsRequest(
    val email: String,
    val password: String,
)

@JsonClass(generateAdapter = true)
data class SupabaseAuthUser(
    val id: String,
    val email: String? = null,
)

@JsonClass(generateAdapter = true)
data class SupabaseAuthResponse(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "token_type") val tokenType: String? = null,
    @Json(name = "refresh_token") val refreshToken: String? = null,
    val user: SupabaseAuthUser? = null,
)

@JsonClass(generateAdapter = true)
data class UnderstandScreenRequest(
    @Json(name = "app_package") val appPackage: String,
    @Json(name = "visible_text") val visibleText: String,
    @Json(name = "screenshot_base64") val screenshotBase64: String? = null,
)

@JsonClass(generateAdapter = true)
data class UnderstandScreenResponse(
    @Json(name = "screen_summary") val screenSummary: String,
    @Json(name = "app_package") val appPackage: String,
    @Json(name = "suggested_intent") val suggestedIntent: String,
)

@JsonClass(generateAdapter = true)
data class RouteIntentRequest(
    val utterance: String,
)

@JsonClass(generateAdapter = true)
data class RouteIntentResponse(
    val intent: String,
    @Json(name = "target_app") val targetApp: String,
    @Json(name = "requires_confirmation") val requiresConfirmation: Boolean,
    val confidence: Float,
)

@JsonClass(generateAdapter = true)
data class DraftReplyRequest(
    @Json(name = "incoming_message") val incomingMessage: String,
    @Json(name = "preferred_tone") val preferredTone: String,
)

@JsonClass(generateAdapter = true)
data class DraftReplyResponse(
    @Json(name = "draft_reply") val draftReply: String,
    @Json(name = "tone_used") val toneUsed: String,
    @Json(name = "memories_referenced") val memoriesReferenced: Int,
)

@JsonClass(generateAdapter = true)
data class ChatMayaMessage(
    val role: String,
    val content: String,
)

@JsonClass(generateAdapter = true)
data class ChatMayaRequest(
    val message: String,
    @Json(name = "voice_name") val voiceName: String,
    @Json(name = "display_name") val displayName: String,
    @Json(name = "device_time") val deviceTime: String,
    @Json(name = "battery_percent") val batteryPercent: Int?,
    val history: List<ChatMayaMessage>,
)

@JsonClass(generateAdapter = true)
data class ChatMayaResponse(
    val reply: String,
    @Json(name = "voice_name") val voiceName: String? = null,
)

/**
 * Retrofit contract targeting Supabase Auth (/auth/v1/), PostgREST (/rest/v1/),
 * and Edge Functions (/functions/v1/).
 * Requires apikey header and user JWT Bearer token so RLS owner isolation holds.
 */
interface SupabaseApi {
    @GET("rest/v1/")
    suspend fun healthCheck(
        @Header("apikey") apiKey: String,
    ): Response<ResponseBody>

    @GET("auth/v1/settings")
    suspend fun authSettings(
        @Header("apikey") apiKey: String,
    ): Response<ResponseBody>

    @POST("auth/v1/signup")
    suspend fun signUp(
        @Header("apikey") apiKey: String,
        @Body credentials: AuthCredentialsRequest,
    ): Response<SupabaseAuthResponse>

    @POST("auth/v1/token")
    suspend fun signInWithPassword(
        @Header("apikey") apiKey: String,
        @Query("grant_type") grantType: String = "password",
        @Body credentials: AuthCredentialsRequest,
    ): Response<SupabaseAuthResponse>

    @POST("auth/v1/logout")
    suspend fun signOut(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
    ): Response<ResponseBody>

    @GET("rest/v1/user_profiles")
    suspend fun getProfiles(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
    ): Response<List<UserProfile>>

    @POST("rest/v1/user_profiles")
    suspend fun upsertProfile(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates",
        @Query("on_conflict") onConflict: String = "id",
        @Body profile: UserProfile,
    ): Response<ResponseBody>

    @GET("rest/v1/automation_rules")
    suspend fun getAutomationRules(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
    ): Response<List<AutomationRule>>

    @POST("rest/v1/automation_rules")
    suspend fun upsertRule(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates",
        @Body rule: AutomationRule,
    ): Response<ResponseBody>

    @DELETE("rest/v1/automation_rules")
    suspend fun deleteRule(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("id") eqId: String,
    ): Response<ResponseBody>

    @GET("rest/v1/action_logs")
    suspend fun getActionLogs(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 50,
    ): Response<List<ActionLog>>

    @POST("rest/v1/action_logs")
    suspend fun insertActionLog(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates",
        @Body log: ActionLog,
    ): Response<ResponseBody>

    @GET("rest/v1/memory_notes")
    suspend fun getMemoryNotes(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
        @Query("order") order: String = "updated_at.desc",
    ): Response<List<MemoryNote>>

    @POST("rest/v1/memory_notes")
    suspend fun upsertMemoryNote(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates",
        @Body note: MemoryNote,
    ): Response<ResponseBody>

    @DELETE("rest/v1/memory_notes")
    suspend fun deleteMemoryNote(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("id") eqId: String,
    ): Response<ResponseBody>

    @POST("functions/v1/understand-screen")
    suspend fun understandScreen(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Body request: UnderstandScreenRequest,
    ): Response<UnderstandScreenResponse>

    @POST("functions/v1/route-intent")
    suspend fun routeIntent(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Body request: RouteIntentRequest,
    ): Response<RouteIntentResponse>

    @POST("functions/v1/draft-reply")
    suspend fun draftReply(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Body request: DraftReplyRequest,
    ): Response<DraftReplyResponse>

    @POST("functions/v1/chat-maya")
    suspend fun chatMaya(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Body request: ChatMayaRequest,
    ): Response<ChatMayaResponse>
}
