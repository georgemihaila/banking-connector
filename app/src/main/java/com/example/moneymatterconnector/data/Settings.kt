package com.example.moneymatterconnector.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import com.example.moneymatterconnector.net.ClaudePrompts
import com.example.moneymatterconnector.net.LenientJson
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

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

    /**
     * Emits once for every change to a setting, so observers can re-read them. The capture time is
     * left out: it is saved for every captured notification, see [lastCapturedChanges].
     */
    val changes: Flow<Unit> = preferenceChanges { key -> key != KEY_LAST_CAPTURED }

    /** Emits once for every save of the capture time. */
    val lastCapturedChanges: Flow<Unit> = preferenceChanges { key -> key == KEY_LAST_CAPTURED }

    private fun preferenceChanges(accept: (String?) -> Boolean): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (accept(key)) trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    var serverUrl: String by string(KEY_SERVER) { it.trim().trimEnd('/') }
    var email: String by string(KEY_EMAIL) { it.trim() }
    var password: String by string(KEY_PASSWORD)
    var claudeKey: String by string(KEY_CLAUDE_KEY) { it.trim() }
    var claudeModel: String by string(KEY_CLAUDE_MODEL, DEFAULT_MODEL) { it.trim() }

    /** The instructions for classifying a notification. Defaults to [ClaudePrompts.SYSTEM]. */
    var claudeSystemPrompt: String by string(KEY_CLAUDE_SYSTEM, ClaudePrompts.SYSTEM)

    /** The instructions for writing the regex. Defaults to [ClaudePrompts.REGEX]. */
    var claudeRegexPrompt: String by string(KEY_CLAUDE_REGEX, ClaudePrompts.REGEX)
    var defaultCurrency: String by string(KEY_CURRENCY, "RON") { it.trim().uppercase() }
    var defaultAccountId: String? by nullableString(KEY_DEFAULT_ACCOUNT)
    var reviewMode: ReviewMode by enumPref(KEY_REVIEW, ReviewMode.AUTO_TRUSTED)
    var dedupMinutes: Int by int(KEY_DEDUP, 5)

    /** Time (ms) of the last notification captured from a monitored app, for the Home status. */
    var lastCapturedAt: Long by long(KEY_LAST_CAPTURED)

    /** Time (ms) the listener last connected to the system. */
    var lastConnectedAt: Long by long(KEY_LAST_CONNECTED)

    /** Id of the "Auto-imported" tag on the MoneyMatter server. Cleared when the server settings are saved. */
    var autoImportTagId: String? by nullableString(KEY_AUTO_TAG)

    var categories: List<Category> by jsonList(KEY_CATEGORIES, Category.serializer())
    var accounts: List<Account> by jsonList(KEY_ACCOUNTS, Account.serializer())

    val hasClaude: Boolean get() = claudeKey.isNotBlank()
    val hasServer: Boolean get() = serverUrl.isNotBlank() && email.isNotBlank() && password.isNotBlank()

    private fun <T> pref(read: () -> T, write: (T) -> Unit): ReadWriteProperty<Any?, T> =
        object : ReadWriteProperty<Any?, T> {
            override fun getValue(thisRef: Any?, property: KProperty<*>): T = read()
            override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) = write(value)
        }

    /** A text setting. [normalize] runs before every save. */
    private fun string(key: String, default: String = "", normalize: (String) -> String = { it }) = pref(
        read = { prefs.getString(key, default).orEmpty() },
        write = { value -> prefs.edit { putString(key, normalize(value)) } },
    )

    private fun nullableString(key: String) = pref<String?>(
        read = { prefs.getString(key, null) },
        write = { value -> prefs.edit { putString(key, value) } },
    )

    private fun int(key: String, default: Int) = pref(
        read = { prefs.getInt(key, default) },
        write = { value -> prefs.edit { putInt(key, value) } },
    )

    private fun long(key: String, default: Long = 0L) = pref(
        read = { prefs.getLong(key, default) },
        write = { value -> prefs.edit { putLong(key, value) } },
    )

    /** An enum setting, stored by name. An unknown or missing name reads as [default]. */
    private inline fun <reified E : Enum<E>> enumPref(key: String, default: E) = pref(
        read = { enumValues<E>().firstOrNull { it.name == prefs.getString(key, "") } ?: default },
        write = { value -> prefs.edit { putString(key, value.name) } },
    )

    /** A list stored as one JSON string. */
    private fun <T> jsonList(key: String, item: KSerializer<T>): ReadWriteProperty<Any?, List<T>> {
        val listSerializer = ListSerializer(item)
        return pref(
            read = {
                prefs.getString(key, null)?.let { LenientJson.decodeFromString(listSerializer, it) }.orEmpty()
            },
            write = { value -> prefs.edit { putString(key, LenientJson.encodeToString(listSerializer, value)) } },
        )
    }

    companion object {
        const val DEFAULT_MODEL = "claude-sonnet-5-5"
        private const val KEY_SERVER = "server"
        private const val KEY_EMAIL = "email"
        private const val KEY_PASSWORD = "password"
        private const val KEY_CLAUDE_KEY = "claude_key"
        private const val KEY_CLAUDE_MODEL = "claude_model"
        private const val KEY_CLAUDE_SYSTEM = "claude_system_prompt"
        private const val KEY_CLAUDE_REGEX = "claude_regex_prompt"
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
