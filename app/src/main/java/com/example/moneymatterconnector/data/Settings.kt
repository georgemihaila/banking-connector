package com.example.moneymatterconnector.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.DestinationJson
import com.example.moneymatterconnector.destination.DestinationKeys
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.LegacyMigration
import com.example.moneymatterconnector.destination.newInstallId
import com.example.moneymatterconnector.net.ClaudePrompts
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class ReviewMode { AUTO_TRUSTED, ALWAYS_REVIEW, ALWAYS_AUTO }

/**
 * All settings live in encrypted shared preferences: the Claude key, the app's own options, and per destination
 * (see [DestinationSettings]) the saved credentials, cached catalog, default account and memo.
 */
class Settings(context: Context) : DestinationSettings {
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

    init {
        migrateLegacyMoneyMatterSettings()
    }

    /** Emits once for every save of the capture time. */
    val lastCapturedChanges: Flow<Unit> = preferenceChanges { key -> key == KEY_LAST_CAPTURED }

    private fun preferenceChanges(accept: (String?) -> Boolean): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (accept(key)) trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    override var activeDestination: DestinationType by enumPref(DestinationKeys.ACTIVE, DestinationType.MONEYMATTER)

    override val activeDestinationChanges: Flow<DestinationType> =
        preferenceChanges { key -> key == DestinationKeys.ACTIVE }
            .map { activeDestination }
            .onStart { emit(activeDestination) }
            .distinctUntilChanged()

    var claudeKey: String by string(KEY_CLAUDE_KEY) { it.trim() }
    var claudeModel: String by string(KEY_CLAUDE_MODEL, DEFAULT_MODEL) { it.trim() }

    /** The instructions for classifying a notification. Defaults to [ClaudePrompts.SYSTEM]. */
    var claudeSystemPrompt: String by string(KEY_CLAUDE_SYSTEM, ClaudePrompts.SYSTEM)

    /** The instructions for writing the regex. Defaults to [ClaudePrompts.REGEX]. */
    var claudeRegexPrompt: String by string(KEY_CLAUDE_REGEX, ClaudePrompts.REGEX)
    var defaultCurrency: String by string(KEY_CURRENCY, "RON") { it.trim().uppercase() }
    var reviewMode: ReviewMode by enumPref(KEY_REVIEW, ReviewMode.AUTO_TRUSTED)
    var dedupMinutes: Int by int(KEY_DEDUP, 5)

    /** Time (ms) of the last notification captured from a monitored app, for the Home status. */
    var lastCapturedAt: Long by long(KEY_LAST_CAPTURED)

    /** Time (ms) the listener last connected to the system. */
    var lastConnectedAt: Long by long(KEY_LAST_CONNECTED)

    val hasClaude: Boolean get() = claudeKey.isNotBlank()

    /** Made on first use and saved, so every later send from this install uses the same id. */
    @Synchronized
    override fun installId(): String {
        prefs.getString(KEY_INSTALL_ID, null)?.takeIf { it.isNotEmpty() }?.let { return it }
        val created = newInstallId()
        prefs.edit { putString(KEY_INSTALL_ID, created) }
        return created
    }

    override fun config(type: DestinationType): Map<String, String> =
        DestinationJson.decodeMap(prefs.getString(DestinationKeys.config(type), null))

    override fun saveConfig(type: DestinationType, values: Map<String, String>) {
        prefs.edit {
            putString(DestinationKeys.config(type), DestinationJson.encodeMap(values))
            // Facts the destination remembered belonged to the old values, so they are forgotten.
            remove(DestinationKeys.memo(type))
        }
    }

    override fun clearConfig(type: DestinationType) {
        prefs.edit {
            remove(DestinationKeys.config(type))
            remove(DestinationKeys.memo(type))
        }
    }

    override fun catalog(type: DestinationType): Catalog = Catalog(
        accounts = DestinationJson.decodeAccounts(prefs.getString(DestinationKeys.accounts(type), null)),
        categories = DestinationJson.decodeCategories(prefs.getString(DestinationKeys.categories(type), null)),
    )

    override fun saveCatalog(type: DestinationType, catalog: Catalog) {
        prefs.edit {
            putString(DestinationKeys.accounts(type), DestinationJson.encodeAccounts(catalog.accounts))
            putString(DestinationKeys.categories(type), DestinationJson.encodeCategories(catalog.categories))
        }
    }

    override fun defaultAccountId(type: DestinationType): String? =
        prefs.getString(DestinationKeys.defaultAccount(type), null)

    override fun setDefaultAccountId(type: DestinationType, accountId: String?) {
        prefs.edit { putString(DestinationKeys.defaultAccount(type), accountId) }
    }

    override fun memoValue(type: DestinationType, key: String): String? =
        DestinationJson.decodeMap(prefs.getString(DestinationKeys.memo(type), null))[key]

    override fun setMemoValue(type: DestinationType, key: String, value: String?) {
        val memo = DestinationJson.decodeMap(prefs.getString(DestinationKeys.memo(type), null)).toMutableMap()
        if (value == null) memo.remove(key) else memo[key] = value
        prefs.edit { putString(DestinationKeys.memo(type), DestinationJson.encodeMap(memo)) }
    }

    /**
     * Moves the MoneyMatter settings saved before destinations existed into the MoneyMatter destination's keys.
     * Runs once: the marker key is written afterwards, so a second run does nothing.
     */
    private fun migrateLegacyMoneyMatterSettings() {
        if (prefs.contains(LegacyMigration.MARKER_KEY)) return
        val legacy = LegacyMigration.LEGACY_KEYS.mapNotNull { key -> prefs.getString(key, null)?.let { key to it } }.toMap()
        val changes = LegacyMigration.plan(legacy)
        prefs.edit {
            changes.forEach { (key, value) -> if (value == null) remove(key) else putString(key, value) }
            putString(LegacyMigration.MARKER_KEY, "1")
        }
    }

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

    companion object {
        const val DEFAULT_MODEL = "claude-sonnet-5-5"
        private const val KEY_CLAUDE_KEY = "claude_key"
        private const val KEY_CLAUDE_MODEL = "claude_model"
        private const val KEY_CLAUDE_SYSTEM = "claude_system_prompt"
        private const val KEY_CLAUDE_REGEX = "claude_regex_prompt"
        private const val KEY_CURRENCY = "currency"
        private const val KEY_REVIEW = "review_mode"
        private const val KEY_DEDUP = "dedup_minutes"
        private const val KEY_LAST_CAPTURED = "last_captured"
        private const val KEY_LAST_CONNECTED = "last_connected"
        private const val KEY_INSTALL_ID = "install_id"
    }
}
