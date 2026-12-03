package com.example.moneymatterconnector.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

enum class ReviewMode { AUTO_TRUSTED, ALWAYS_REVIEW, ALWAYS_AUTO }

/**
 * All settings live in encrypted shared preferences: server credentials, the Claude key
 * and the cached lists from MoneyMatter.
 */
class Settings(context: Context) {
    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "connector_settings",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val json = Json { ignoreUnknownKeys = true }

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER, "").orEmpty()
        set(v) = prefs.edit { putString(KEY_SERVER, v.trim().trimEnd('/')) }

    var email: String
        get() = prefs.getString(KEY_EMAIL, "").orEmpty()
        set(v) = prefs.edit { putString(KEY_EMAIL, v.trim()) }

    var password: String
        get() = prefs.getString(KEY_PASSWORD, "").orEmpty()
        set(v) = prefs.edit { putString(KEY_PASSWORD, v) }

    var claudeKey: String
        get() = prefs.getString(KEY_CLAUDE_KEY, "").orEmpty()
        set(v) = prefs.edit { putString(KEY_CLAUDE_KEY, v.trim()) }

    var claudeModel: String
        get() = prefs.getString(KEY_CLAUDE_MODEL, DEFAULT_MODEL).orEmpty()
        set(v) = prefs.edit { putString(KEY_CLAUDE_MODEL, v.trim()) }

    var defaultCurrency: String
        get() = prefs.getString(KEY_CURRENCY, "RON").orEmpty()
        set(v) = prefs.edit { putString(KEY_CURRENCY, v.trim().uppercase()) }

    var defaultAccountId: String?
        get() = prefs.getString(KEY_DEFAULT_ACCOUNT, null)
        set(v) = prefs.edit { putString(KEY_DEFAULT_ACCOUNT, v) }

    var reviewMode: ReviewMode
        get() = runCatching { ReviewMode.valueOf(prefs.getString(KEY_REVIEW, "")!!) }
            .getOrDefault(ReviewMode.AUTO_TRUSTED)
        set(v) = prefs.edit { putString(KEY_REVIEW, v.name) }

    var dedupMinutes: Int
        get() = prefs.getInt(KEY_DEDUP, 5)
        set(v) = prefs.edit { putInt(KEY_DEDUP, v) }

    /** Time (ms) of the last notification the listener received, for the Home status. */
    var lastCapturedAt: Long
        get() = prefs.getLong(KEY_LAST_CAPTURED, 0L)
        set(v) = prefs.edit { putLong(KEY_LAST_CAPTURED, v) }

    /** Time (ms) the listener last connected to the system. */
    var lastConnectedAt: Long
        get() = prefs.getLong(KEY_LAST_CONNECTED, 0L)
        set(v) = prefs.edit { putLong(KEY_LAST_CONNECTED, v) }

    /** Id of the "Auto-imported" tag on the MoneyMatter server. Cleared when the server settings are saved. */
    var autoImportTagId: String?
        get() = prefs.getString(KEY_AUTO_TAG, null)
        set(v) = prefs.edit { putString(KEY_AUTO_TAG, v) }

    val hasClaude: Boolean get() = claudeKey.isNotBlank()
    val hasServer: Boolean get() = serverUrl.isNotBlank() && email.isNotBlank() && password.isNotBlank()

    var categories: List<Category>
        get() = prefs.getString(KEY_CATEGORIES, null)?.let {
            json.decodeFromString(ListSerializer(Category.serializer()), it)
        }.orEmpty()
        set(v) = prefs.edit { putString(KEY_CATEGORIES, json.encodeToString(ListSerializer(Category.serializer()), v)) }

    var accounts: List<Account>
        get() = prefs.getString(KEY_ACCOUNTS, null)?.let {
            json.decodeFromString(ListSerializer(Account.serializer()), it)
        }.orEmpty()
        set(v) = prefs.edit { putString(KEY_ACCOUNTS, json.encodeToString(ListSerializer(Account.serializer()), v)) }

    companion object {
        const val DEFAULT_MODEL = "claude-sonnet-5-5"
        private const val KEY_SERVER = "server"
        private const val KEY_EMAIL = "email"
        private const val KEY_PASSWORD = "password"
        private const val KEY_CLAUDE_KEY = "claude_key"
        private const val KEY_CLAUDE_MODEL = "claude_model"
        private const val KEY_CURRENCY = "currency"
        private const val KEY_DEFAULT_ACCOUNT = "default_account"
        private const val KEY_REVIEW = "review_mode"
        private const val KEY_DEDUP = "dedup_minutes"
        private const val KEY_CATEGORIES = "categories"
        private const val KEY_ACCOUNTS = "accounts"
        private const val KEY_LAST_CAPTURED = "last_captured"
        private const val KEY_LAST_CONNECTED = "last_connected"
        private const val KEY_AUTO_TAG = "auto_import_tag_id"
    }
}
