package com.example.bankingconnector.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.bankingconnector.backup.BackupException
import com.example.bankingconnector.backup.DestinationDto
import com.example.bankingconnector.backup.SettingsDto
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.destination.DestinationJson
import com.example.bankingconnector.destination.DestinationKeys
import com.example.bankingconnector.destination.DestinationSettings
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.LegacyMigration
import com.example.bankingconnector.destination.newInstallId
import com.example.bankingconnector.net.AiProvider
import com.example.bankingconnector.net.ClaudePrompts
import com.example.bankingconnector.security.AppLockMode
import com.example.bankingconnector.security.LockGrace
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

/** The app's colour theme. [SYSTEM] follows the phone's light or dark setting; [OLED] is dark with pure black. */
enum class ThemeMode { SYSTEM, LIGHT, DARK, OLED }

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

    /** Which AI service answers unmatched notifications: [AiProvider] by name. Claude until changed. */
    var aiProvider: String by string(KEY_AI_PROVIDER, AiProvider.CLAUDE.name) { it.trim() }

    /** OpenAI's key and model name, used when [aiProvider] is OPENAI. */
    var openAiKey: String by string(KEY_OPENAI_KEY) { it.trim() }
    var openAiModel: String by string(KEY_OPENAI_MODEL) { it.trim() }

    /** A server that speaks OpenAI's chat API: its address up to the version, its optional key and its model name. */
    var customUrl: String by string(KEY_CUSTOM_URL) { it.trim() }
    var customKey: String by string(KEY_CUSTOM_KEY) { it.trim() }
    var customModel: String by string(KEY_CUSTOM_MODEL) { it.trim() }

    var defaultCurrency: String by string(KEY_CURRENCY, "RON") { it.trim().uppercase() }
    var reviewMode: ReviewMode by enumPref(KEY_REVIEW, ReviewMode.AUTO_TRUSTED)
    var dedupMinutes: Int by int(KEY_DEDUP, 5)

    /** Whether the colours come from the wallpaper (Android 12 and later). Off uses the app's own palette. */
    var wallpaperColors: Boolean by bool(KEY_WALLPAPER_COLORS, false)

    /** Light, dark, or dark with pure black (OLED). Follows the system until changed. */
    var themeMode: ThemeMode by enumPref(KEY_THEME_MODE, ThemeMode.SYSTEM)

    /** Time (ms) of the last notification captured from a monitored app, for the Home status. */
    var lastCapturedAt: Long by long(KEY_LAST_CAPTURED)

    /** Time (ms) the listener last connected to the system. */
    var lastConnectedAt: Long by long(KEY_LAST_CONNECTED)

    /**
     * Whether the first-run setup is finished. Null until it has been decided on this install, see
     * [com.example.bankingconnector.data.repository.SetupRepository]. Not part of a backup.
     */
    var setupCompleted: Boolean?
        get() = if (prefs.contains(KEY_SETUP_COMPLETED)) prefs.getBoolean(KEY_SETUP_COMPLETED, false) else null
        set(value) {
            // Written at once, so a restore that restarts the app right after does not lose it.
            prefs.edit(commit = true) {
                if (value == null) remove(KEY_SETUP_COMPLETED) else putBoolean(KEY_SETUP_COMPLETED, value)
            }
        }

    /**
     * Daily backups. They are kept on this phone only and are never part of a backup: the folder is a device
     * permission, and the password is kept here so a backup can run without the app open.
     */
    var dailyBackupFile: Boolean by bool(KEY_DAILY_FILE, false)
    var dailyBackupDrive: Boolean by bool(KEY_DAILY_DRIVE, false)
    var dailyBackupIncludeHistory: Boolean by bool(KEY_DAILY_HISTORY, true)

    /** The folder the daily file goes to, as a document-tree URI. Empty until one is chosen. */
    var dailyBackupFolder: String by string(KEY_DAILY_FOLDER)

    /** The password the daily backups are encrypted with. Empty when none is saved. */
    var dailyBackupPassword: String by string(KEY_DAILY_PASSWORD)

    /** When the last daily backup ran (ms), and why it failed. The error is empty when it worked. */
    var dailyBackupLastRun: Long by long(KEY_DAILY_LAST_RUN)
    var dailyBackupLastError: String by string(KEY_DAILY_LAST_ERROR)

    /** App lock settings. The PIN is kept only as a salted hash, see [com.example.bankingconnector.security.PinHasher]. */
    var appLockMode: AppLockMode by enumPref(KEY_APP_LOCK_MODE, AppLockMode.OFF)
    var appLockGrace: LockGrace by enumPref(KEY_APP_LOCK_GRACE, LockGrace.THIRTY_SECONDS)

    /** The PIN record, or an empty string when no PIN is set. */
    var appLockPinRecord: String by string(KEY_APP_LOCK_PIN)
    var appLockFailedAttempts: Int by int(KEY_APP_LOCK_FAILURES, 0)

    /** Time (ms) until which PIN entry is refused after too many wrong PINs. 0 when there is no lockout. */
    var appLockLockedUntil: Long by long(KEY_APP_LOCK_LOCKED_UNTIL)

    /**
     * Whether the chosen AI service has what it needs: its key (Claude and OpenAI), or its address and model name
     * (custom). A custom server may need no key.
     */
    val hasAi: Boolean
        get() = when (AiProvider.fromStored(aiProvider)) {
            AiProvider.CLAUDE -> claudeKey.isNotBlank()
            AiProvider.OPENAI -> openAiKey.isNotBlank() && openAiModel.isNotBlank()
            AiProvider.CUSTOM -> customUrl.isNotBlank() && customModel.isNotBlank()
        }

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
     * Every saved option, for a backup. Status values (the times of the last capture and connection) are left out.
     * A destination with nothing saved is not listed.
     */
    fun backupSettings(): SettingsDto = SettingsDto(
        activeDestination = activeDestination.name,
        installId = prefs.getString(KEY_INSTALL_ID, null),
        claudeKey = prefs.getString(KEY_CLAUDE_KEY, null),
        claudeModel = prefs.getString(KEY_CLAUDE_MODEL, null),
        claudeSystemPrompt = prefs.getString(KEY_CLAUDE_SYSTEM, null),
        claudeRegexPrompt = prefs.getString(KEY_CLAUDE_REGEX, null),
        aiProvider = prefs.getString(KEY_AI_PROVIDER, null),
        openAiKey = prefs.getString(KEY_OPENAI_KEY, null),
        openAiModel = prefs.getString(KEY_OPENAI_MODEL, null),
        customUrl = prefs.getString(KEY_CUSTOM_URL, null),
        customKey = prefs.getString(KEY_CUSTOM_KEY, null),
        customModel = prefs.getString(KEY_CUSTOM_MODEL, null),
        defaultCurrency = prefs.getString(KEY_CURRENCY, null),
        reviewMode = prefs.getString(KEY_REVIEW, null),
        dedupMinutes = if (prefs.contains(KEY_DEDUP)) prefs.getInt(KEY_DEDUP, 0) else null,
        destinations = DestinationType.entries.mapNotNull { type ->
            destinationBackup(type)?.let { type.name to it }
        }.toMap(),
    )

    private fun destinationBackup(type: DestinationType): DestinationDto? {
        val config = config(type)
        val catalog = catalog(type)
        val defaultAccount = defaultAccountId(type)
        val memo = DestinationJson.decodeMap(prefs.getString(DestinationKeys.memo(type), null))
        if (config.isEmpty() && catalog.accounts.isEmpty() && catalog.categories.isEmpty() && defaultAccount == null && memo.isEmpty()) {
            return null
        }
        return DestinationDto(
            config = config,
            accounts = catalog.accounts,
            categories = catalog.categories,
            defaultAccountId = defaultAccount,
            memo = memo,
        )
    }

    /**
     * Replaces every option with the backed-up one, in one write. An option the backup does not have goes back to its
     * default, and a destination it does not list is cleared. Names are checked before anything is written.
     */
    fun restoreBackupSettings(backup: SettingsDto) {
        val active = backup.activeDestination?.let(::destinationOf)
        val destinations = backup.destinations.mapKeys { (name, _) -> destinationOf(name) }
        backup.reviewMode?.let { name -> ReviewMode.entries.firstOrNull { it.name == name } ?: throw damagedBackup() }

        prefs.edit(commit = true) {
            fun put(key: String, value: String?) = if (value == null) remove(key) else putString(key, value)
            DestinationType.entries.forEach { type ->
                remove(DestinationKeys.config(type))
                remove(DestinationKeys.memo(type))
                remove(DestinationKeys.accounts(type))
                remove(DestinationKeys.categories(type))
                remove(DestinationKeys.defaultAccount(type))
            }
            destinations.forEach { (type, saved) ->
                putString(DestinationKeys.config(type), DestinationJson.encodeMap(saved.config))
                putString(DestinationKeys.accounts(type), DestinationJson.encodeAccounts(saved.accounts))
                putString(DestinationKeys.categories(type), DestinationJson.encodeCategories(saved.categories))
                put(DestinationKeys.defaultAccount(type), saved.defaultAccountId)
                putString(DestinationKeys.memo(type), DestinationJson.encodeMap(saved.memo))
            }
            put(DestinationKeys.ACTIVE, active?.name)
            put(KEY_INSTALL_ID, backup.installId)
            put(KEY_CLAUDE_KEY, backup.claudeKey)
            put(KEY_CLAUDE_MODEL, backup.claudeModel)
            put(KEY_CLAUDE_SYSTEM, backup.claudeSystemPrompt)
            put(KEY_CLAUDE_REGEX, backup.claudeRegexPrompt)
            put(KEY_AI_PROVIDER, backup.aiProvider)
            put(KEY_OPENAI_KEY, backup.openAiKey)
            put(KEY_OPENAI_MODEL, backup.openAiModel)
            put(KEY_CUSTOM_URL, backup.customUrl)
            put(KEY_CUSTOM_KEY, backup.customKey)
            put(KEY_CUSTOM_MODEL, backup.customModel)
            put(KEY_CURRENCY, backup.defaultCurrency)
            put(KEY_REVIEW, backup.reviewMode)
            if (backup.dedupMinutes == null) remove(KEY_DEDUP) else putInt(KEY_DEDUP, backup.dedupMinutes)
        }
    }

    private fun destinationOf(name: String): DestinationType =
        DestinationType.entries.firstOrNull { it.name == name } ?: throw damagedBackup()

    private fun damagedBackup() = BackupException(BackupException.Reason.DAMAGED)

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

    private fun bool(key: String, default: Boolean) = pref(
        read = { prefs.getBoolean(key, default) },
        write = { value -> prefs.edit { putBoolean(key, value) } },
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
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_OPENAI_KEY = "openai_key"
        private const val KEY_OPENAI_MODEL = "openai_model"
        private const val KEY_CUSTOM_URL = "custom_url"
        private const val KEY_CUSTOM_KEY = "custom_key"
        private const val KEY_CUSTOM_MODEL = "custom_model"
        private const val KEY_CURRENCY = "currency"
        private const val KEY_REVIEW = "review_mode"
        private const val KEY_DEDUP = "dedup_minutes"
        private const val KEY_WALLPAPER_COLORS = "wallpaper_colors"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_LAST_CAPTURED = "last_captured"
        private const val KEY_LAST_CONNECTED = "last_connected"
        private const val KEY_INSTALL_ID = "install_id"
        private const val KEY_APP_LOCK_MODE = "app_lock_mode"
        private const val KEY_APP_LOCK_GRACE = "app_lock_grace"
        private const val KEY_APP_LOCK_PIN = "app_lock_pin"
        private const val KEY_APP_LOCK_FAILURES = "app_lock_failures"
        private const val KEY_APP_LOCK_LOCKED_UNTIL = "app_lock_locked_until"
        private const val KEY_SETUP_COMPLETED = "setup_completed"
        private const val KEY_DAILY_FILE = "daily_backup_file"
        private const val KEY_DAILY_DRIVE = "daily_backup_drive"
        private const val KEY_DAILY_HISTORY = "daily_backup_history"
        private const val KEY_DAILY_FOLDER = "daily_backup_folder"
        private const val KEY_DAILY_PASSWORD = "daily_backup_password"
        private const val KEY_DAILY_LAST_RUN = "daily_backup_last_run"
        private const val KEY_DAILY_LAST_ERROR = "daily_backup_last_error"
    }
}
