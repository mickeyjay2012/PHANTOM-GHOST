package com.phantom.ghost.auth

import com.phantom.ghost.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Syncs the named Ghost identity after onboarding; never sends local memory or voice data. */
class ProfileSyncService(
    private val baseUrl: String = BuildConfig.SUPABASE_URL,
    private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    suspend fun upsertProfile(
        userId: String,
        localProfileId: String,
        displayName: String,
        ghostName: String,
        accessToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(userId.isNotBlank() && accessToken.isNotBlank()) { "A signed-in session is required." }
            require(localProfileId.matches(Regex("^[0-9a-fA-F-]{36}$"))) { "Invalid local profile ID." }
            require(ghostName.isNotBlank() && ghostName.length <= 32) { "Enter a valid Ghost name." }
            val payload = JSONObject()
                .put("id", userId)
                .put("local_profile_id", localProfileId)
                .put("display_name", displayName.trim().ifBlank { ghostName }.take(80))
                .put("ghost_name", ghostName.trim().take(32))
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/rest/v1/profiles?on_conflict=id")
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $accessToken")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val detail = response.body?.string().orEmpty().take(300)
                    error("Profile sync failed (${response.code}): $detail")
                }
            }
        }
    }
}
