package com.phantom.ghost.auth

import com.phantom.ghost.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface AuthResult {
    data class Authenticated(val session: AuthSession) : AuthResult
    data object VerificationRequired : AuthResult
    data class Failure(val code: String, val message: String) : AuthResult
}

interface AuthRepository {
    suspend fun signUp(email: String, password: String, fullName: String, username: String): AuthResult
    suspend fun verifyEmail(email: String, sixDigitCode: String, fullName: String, username: String): AuthResult
    suspend fun verifyEmailLink(tokenHash: String, type: String): AuthResult
    suspend fun resendVerification(email: String): AuthResult
    suspend fun signIn(email: String, password: String): AuthResult
    suspend fun currentAccessToken(): String?
    suspend fun signOut()
}

/** Supabase Auth REST client. Uses only the public anon key; never ship a service-role key. */
class SupabaseAuthRepository(
    private val sessions: SessionManager,
    private val baseUrl: String = BuildConfig.SUPABASE_URL,
    private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val now: () -> Long = System::currentTimeMillis
) : AuthRepository {
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private fun configured() = baseUrl.startsWith("https://") && anonKey.isNotBlank()

    override suspend fun signUp(email: String, password: String, fullName: String, username: String): AuthResult = withContext(Dispatchers.IO) {
        if (!configured()) return@withContext AuthResult.Failure("NOT_CONFIGURED", "Configure SUPABASE_URL and SUPABASE_ANON_KEY.")
        if (!validEmail(email)) return@withContext AuthResult.Failure("INVALID_EMAIL", "Enter a valid email address.")
        if (password.length < 10) return@withContext AuthResult.Failure("WEAK_PASSWORD", "Use at least 10 characters.")
        if (fullName.isBlank() || fullName.length > 80) return@withContext AuthResult.Failure("INVALID_NAME", "Enter your full name.")
        if (!username.matches(Regex("^[A-Za-z0-9_]{3,24}$"))) return@withContext AuthResult.Failure("INVALID_USERNAME", "Username must be 3–24 characters using letters, numbers or underscores.")
        val metadata = JSONObject().put("full_name", fullName.trim()).put("username", username.lowercase())
        val payload = JSONObject().put("email", email.trim()).put("password", password).put("data", metadata)
        val (status, body) = request("POST", "/auth/v1/signup", payload)
        if (status in 200..299) {
            if (body.optString("access_token").isNotBlank()) AuthResult.Authenticated(storeSession(body))
            else AuthResult.VerificationRequired
        } else mapError(status, body)
    }

    override suspend fun verifyEmail(email: String, sixDigitCode: String, fullName: String, username: String): AuthResult = withContext(Dispatchers.IO) {
        if (!configured()) return@withContext AuthResult.Failure("NOT_CONFIGURED", "Configure SUPABASE_URL and SUPABASE_ANON_KEY.")
        if (!sixDigitCode.matches(Regex("^\\d{6}$"))) {
            return@withContext AuthResult.Failure("INVALID_VERIFICATION_CODE", "The code must contain exactly six digits.")
        }
        val payload = JSONObject().put("type", "signup").put("email", email.trim()).put("token", sixDigitCode)
        val (status, body) = request("POST", "/auth/v1/verify", payload)
        if (status in 200..299 && body.optString("access_token").isNotBlank()) {
            AuthResult.Authenticated(storeSession(body))
        } else mapError(status, body)
    }

    override suspend fun verifyEmailLink(tokenHash: String, type: String): AuthResult = withContext(Dispatchers.IO) {
        if (!configured()) return@withContext AuthResult.Failure("NOT_CONFIGURED", "Configure SUPABASE_URL and SUPABASE_ANON_KEY.")
        if (tokenHash.isBlank() || tokenHash.length > 512) {
            return@withContext AuthResult.Failure("INVALID_LINK", "The verification link is incomplete or invalid.")
        }
        // Supabase confirmation links redirect token_hash + type; they do not provide a raw session token.
        if (type !in setOf("signup", "email", "magiclink", "invite", "recovery", "email_change")) {
            return@withContext AuthResult.Failure("INVALID_LINK", "Unsupported verification link type.")
        }
        val payload = JSONObject().put("type", type).put("token_hash", tokenHash)
        val (status, body) = request("POST", "/auth/v1/verify", payload)
        if (status in 200..299 && body.optString("access_token").isNotBlank()) {
            AuthResult.Authenticated(storeSession(body))
        } else mapError(status, body)
    }

    override suspend fun resendVerification(email: String): AuthResult = withContext(Dispatchers.IO) {
        if (!configured()) return@withContext AuthResult.Failure("NOT_CONFIGURED", "Configure SUPABASE_URL and SUPABASE_ANON_KEY.")
        if (!validEmail(email)) return@withContext AuthResult.Failure("INVALID_EMAIL", "Enter a valid email address.")
        val payload = JSONObject().put("type", "signup").put("email", email.trim())
        val (status, body) = request("POST", "/auth/v1/resend", payload)
        if (status in 200..299) AuthResult.VerificationRequired else mapError(status, body)
    }

    override suspend fun signIn(email: String, password: String): AuthResult = withContext(Dispatchers.IO) {
        if (!configured()) return@withContext AuthResult.Failure("NOT_CONFIGURED", "Configure SUPABASE_URL and SUPABASE_ANON_KEY.")
        if (!validEmail(email)) return@withContext AuthResult.Failure("INVALID_EMAIL", "Enter a valid email address.")
        if (password.isBlank()) return@withContext AuthResult.Failure("MISSING_PASSWORD", "Enter your password.")
        val payload = JSONObject().put("email", email.trim()).put("password", password)
        val (status, body) = request("POST", "/auth/v1/token?grant_type=password", payload)
        if (status in 200..299 && body.optString("access_token").isNotBlank()) {
            AuthResult.Authenticated(storeSession(body))
        } else mapError(status, body)
    }

    override suspend fun currentAccessToken(): String? = withContext(Dispatchers.IO) {
        sessions.getValidAccessToken { old ->
            val (status, body) = request(
                "POST", "/auth/v1/token?grant_type=refresh_token",
                JSONObject().put("refresh_token", old.refreshToken)
            )
            if (status in 200..299 && body.optString("access_token").isNotBlank()) {
                storeSession(body)
            } else {
                if (status in 400..499) sessions.clear()
                null
            }
        }
    }

    override suspend fun signOut() = withContext(Dispatchers.IO) {
        val access = sessions.load()?.accessToken
        if (!access.isNullOrBlank() && configured()) request("POST", "/auth/v1/logout", JSONObject(), access)
        sessions.clear()
    }

    private fun request(method: String, path: String, payload: JSONObject, bearer: String? = null): Pair<Int, JSONObject> {
        if (!configured()) return 0 to JSONObject().put("message", "Supabase is not configured.")
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + path)
            .header("apikey", anonKey)
            .header("Authorization", "Bearer " + (bearer ?: anonKey))
            .method(method, payload.toString().toRequestBody(mediaType))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                response.code to (runCatching { JSONObject(text) }
                    .getOrElse { JSONObject().put("message", text.take(400)) })
            }
        } catch (error: java.io.InterruptedIOException) {
            -2 to JSONObject().put("message", "The authentication request exceeded its 30-second deadline.")
        } catch (error: java.net.UnknownHostException) {
            -3 to JSONObject().put("message", "No internet connection or DNS is unavailable.")
        } catch (error: IOException) {
            -1 to JSONObject().put("message", error.message ?: "Network error.")
        }
    }

    private fun storeSession(body: JSONObject): AuthSession {
        val user = body.getJSONObject("user")
        val session = AuthSession(
            userId = user.getString("id"),
            accessToken = body.getString("access_token"),
            refreshToken = body.getString("refresh_token"),
            expiresAtMillis = now() + body.optLong("expires_in", 3600L) * 1000L
        )
        sessions.save(session)
        return session
    }

    private fun mapError(status: Int, body: JSONObject): AuthResult.Failure {
        val message = body.optString("msg").ifBlank {
            body.optString("message").ifBlank { body.optString("error_description").ifBlank { "Authentication failed ($status)." } }
        }
        val lower = message.lowercase()
        val code = when {
            status == 0 -> "NOT_CONFIGURED"
            status == 422 || "already registered" in lower || "already exists" in lower -> "USER_ALREADY_EXISTS"
            status == 401 || "invalid jwt" in lower || "invalid login credentials" in lower -> "INVALID_JWT_OR_CREDENTIALS"
            "email not confirmed" in lower -> "EMAIL_NOT_VERIFIED"
            status == -2 -> "NETWORK_TIMEOUT"
            status == -3 -> "NO_INTERNET"
            status == -1 -> "NETWORK_ERROR"
            status == 400 && ("invalid" in lower || "token" in lower || "otp" in lower) -> "INVALID_CODE"
            status >= 500 -> "SERVER_ERROR"
            else -> "AUTH_ERROR"
        }
        return AuthResult.Failure(code, message)
    }

    private fun validEmail(email: String) =
        email.trim().matches(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
}
