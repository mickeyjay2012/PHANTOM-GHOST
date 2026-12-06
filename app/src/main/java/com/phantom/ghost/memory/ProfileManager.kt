package com.phantom.ghost.memory

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.util.UUID

/** Device-local identity and preferences, isolated into a separate encrypted store per account. */
class ProfileManager(context: Context) {
    private val appContext = context.applicationContext
    private val masterKey = MasterKey.Builder(appContext)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()
    private val devicePreferences = createPreferences("phantom_local_profile")

    @Volatile
    private var preferences: SharedPreferences = devicePreferences

    private fun createPreferences(name: String): SharedPreferences =
        EncryptedSharedPreferences.create(
            appContext,
            name,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )

    /**
     * Switches to the encrypted local profile belonging to this signed-in account.
     * The same account restores its previous onboarding and local-memory identity.
     */
    @Synchronized
    fun activateAccount(userId: String): Boolean {
        require(userId.isNotBlank()) { "A signed-in account ID is required." }
        val suffix = MessageDigest.getInstance("SHA-256")
            .digest(userId.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        val accountPreferences = createPreferences("phantom_local_profile_$suffix")

        // One-time migration for installs that created a device profile before account scoping.
        if (!devicePreferences.getBoolean(KEY_ACCOUNT_MIGRATED, false)) {
            if (!accountPreferences.contains(KEY_PROFILE) && devicePreferences.contains(KEY_PROFILE)) {
                val editor = accountPreferences.edit()
                devicePreferences.getString(KEY_PROFILE, null)?.let { editor.putString(KEY_PROFILE, it) }
                editor.putBoolean(KEY_AUTO_LEARN, devicePreferences.getBoolean(KEY_AUTO_LEARN, false))
                editor.putString(KEY_GHOST_NAME, devicePreferences.getString(KEY_GHOST_NAME, "Phantom"))
                editor.putString(KEY_PREFERRED_NAME, devicePreferences.getString(KEY_PREFERRED_NAME, ""))
                editor.putString(KEY_SELF_REFERENCE, devicePreferences.getString(KEY_SELF_REFERENCE, ""))
                editor.putBoolean(KEY_HANDS_FREE_REQUESTED, devicePreferences.getBoolean(KEY_HANDS_FREE_REQUESTED, false))
                editor.putBoolean(KEY_VOICE_INPUT_ENABLED, devicePreferences.getBoolean(KEY_VOICE_INPUT_ENABLED, false))
                editor.putBoolean(KEY_ONBOARDING_COMPLETE, devicePreferences.getBoolean(KEY_ONBOARDING_COMPLETE, false))
                check(editor.commit()) { "Could not migrate the existing local profile." }
            }
            check(devicePreferences.edit().putBoolean(KEY_ACCOUNT_MIGRATED, true).commit()) {
                "Could not complete local profile migration."
            }
        }

        preferences = accountPreferences
        return accountPreferences.getBoolean(KEY_ONBOARDING_COMPLETE, false)
    }

    val localProfileId: String
        get() = synchronized(this) {
            preferences.getString(KEY_PROFILE, null) ?: UUID.randomUUID().toString().also {
                check(preferences.edit().putString(KEY_PROFILE, it).commit()) {
                    "Could not persist local profile."
                }
            }
        }

    var autoLearnEnabled: Boolean
        get() = preferences.getBoolean(KEY_AUTO_LEARN, false)
        set(value) { check(preferences.edit().putBoolean(KEY_AUTO_LEARN, value).commit()) }

    var ghostName: String
        get() = preferences.getString(KEY_GHOST_NAME, "Phantom") ?: "Phantom"
        set(value) { check(preferences.edit().putString(KEY_GHOST_NAME, value.trim().take(32)).commit()) }

    var preferredName: String
        get() = preferences.getString(KEY_PREFERRED_NAME, "") ?: ""
        set(value) { check(preferences.edit().putString(KEY_PREFERRED_NAME, value.trim().take(40)).commit()) }

    var selfReference: String
        get() = preferences.getString(KEY_SELF_REFERENCE, "") ?: ""
        set(value) { check(preferences.edit().putString(KEY_SELF_REFERENCE, value.trim().take(40)).commit()) }

    var handsFreeRequested: Boolean
        get() = preferences.getBoolean(KEY_HANDS_FREE_REQUESTED, false)
        set(value) { check(preferences.edit().putBoolean(KEY_HANDS_FREE_REQUESTED, value).commit()) }

    var voiceInputEnabled: Boolean
        get() = preferences.getBoolean(KEY_VOICE_INPUT_ENABLED, false)
        set(value) { check(preferences.edit().putBoolean(KEY_VOICE_INPUT_ENABLED, value).commit()) }

    var onboardingComplete: Boolean
        get() = preferences.getBoolean(KEY_ONBOARDING_COMPLETE, false)
        set(value) { check(preferences.edit().putBoolean(KEY_ONBOARDING_COMPLETE, value).commit()) }

    companion object {
        private const val KEY_PROFILE = "local_profile_id"
        private const val KEY_AUTO_LEARN = "auto_learn_enabled"
        private const val KEY_GHOST_NAME = "ghost_name"
        private const val KEY_PREFERRED_NAME = "preferred_name"
        private const val KEY_SELF_REFERENCE = "self_reference"
        private const val KEY_HANDS_FREE_REQUESTED = "hands_free_requested"
        private const val KEY_VOICE_INPUT_ENABLED = "voice_input_enabled"
        private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
        private const val KEY_ACCOUNT_MIGRATED = "account_profile_migrated"
    }
}
