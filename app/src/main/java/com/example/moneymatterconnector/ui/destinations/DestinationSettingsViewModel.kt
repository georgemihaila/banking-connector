package com.example.moneymatterconnector.ui.destinations

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.repository.CatalogRepository
import com.example.moneymatterconnector.data.repository.ConnectResult
import com.example.moneymatterconnector.data.repository.DestinationStatusRepository
import com.example.moneymatterconnector.destination.Choice
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.destination.DestinationText
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.LocalList
import com.example.moneymatterconnector.destination.missingRequiredFields
import com.example.moneymatterconnector.destination.normalizeConfigValues
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The outcome of a connection test, as the form shows it. */
data class ConnectionMessage(val text: String, val ok: Boolean)

/**
 * One destination's settings page. [values] are the form's values as typed; [configured] and [active] describe
 * what is saved. [available] is false when no provider exists for the type yet.
 */
data class DestinationFormState(
    val type: DestinationType,
    val name: String,
    val available: Boolean,
    val fields: List<ConfigField>,
    val values: Map<String, String>,
    val revealed: Set<String> = emptySet(),
    /** Options for each [FieldKind.REMOTE_CHOICE] field, loaded once the credentials are saved. */
    val choices: Map<String, List<Choice>> = emptyMap(),
    val configured: Boolean,
    val active: Boolean,
    val testing: Boolean = false,
    val message: ConnectionMessage? = null,
    val saved: Boolean = false,
    val confirmRemove: Boolean = false,
)

/**
 * The settings page of one destination. The type comes from the route argument `type`.
 * Save keeps the values; Test connection saves them and then connects. Remove credentials keeps the picks.
 */
@HiltViewModel
class DestinationSettingsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val settings: DestinationSettings,
    private val registry: DestinationRegistry,
    private val catalog: CatalogRepository,
    private val status: DestinationStatusRepository,
    private val text: DestinationText,
) : ViewModel() {

    val type: DestinationType = DestinationType.valueOf(checkNotNull(savedStateHandle.get<String>(ARG_TYPE)))

    /** The provider that draws the form and talks to the service. Null when the destination is not available yet. */
    val provider: DestinationProvider? = registry.provider(type)

    private val form = MutableStateFlow(initialState())
    val uiState: StateFlow<DestinationFormState> = form.asStateFlow()

    init {
        loadChoices()
    }

    private fun initialState() = DestinationFormState(
        type = type,
        name = text.nameOf(type),
        available = provider != null,
        fields = provider?.fields.orEmpty(),
        values = settings.config(type),
        configured = registry.isConfigured(type),
        active = settings.activeDestination == type,
    )

    fun onValueChange(key: String, value: String) =
        form.update { it.copy(values = it.values + (key to value), saved = false, message = null) }

    /** The custom section (a sign-in button, a file picker) replaces the whole set of values. */
    fun onCustomValues(values: Map<String, String>) = form.update { it.copy(values = values, saved = false) }

    fun toggleReveal(key: String) = form.update {
        it.copy(revealed = if (key in it.revealed) it.revealed - key else it.revealed + key)
    }

    fun addListItem(key: String, item: String) {
        onValueChange(key, LocalList.encode(LocalList.decode(form.value.values[key]) + item))
    }

    fun removeListItem(key: String, item: String) {
        onValueChange(key, LocalList.encode(LocalList.decode(form.value.values[key]) - item))
    }

    /** Saves the values as typed, without checking them against the service. */
    fun save() {
        persist()
    }

    /** Saves the values, then checks the required fields and connects. The catalog is kept for this type. */
    fun testConnection() {
        val p = provider ?: return
        val values = persist()
        val missing = missingRequiredFields(p.fields, values)
        if (missing.isNotEmpty()) {
            val names = missing.joinToString(", ") { text.format(it.labelRes) }
            form.update { it.copy(message = ConnectionMessage(text.format(R.string.destination_missing_fields, names), ok = false)) }
            return
        }
        form.update { it.copy(testing = true, message = null) }
        viewModelScope.launch {
            val result = catalog.connect(type)
            val message = when (result) {
                ConnectResult.NotConfigured -> ConnectionMessage(text.format(R.string.destination_connect_missing), ok = false)
                is ConnectResult.Connected -> ConnectionMessage(
                    text.format(R.string.destination_connect_ok, result.accountCount, result.categoryCount),
                    ok = true,
                )
                is ConnectResult.Failed -> ConnectionMessage(text.format(R.string.destination_connect_failed, result.message), ok = false)
            }
            form.update { it.copy(testing = false, message = message) }
            if (result is ConnectResult.Connected) loadChoices()
            if (type == settings.activeDestination) status.check()
        }
    }

    fun askRemove() = form.update { it.copy(confirmRemove = true) }

    fun cancelRemove() = form.update { it.copy(confirmRemove = false) }

    /** Deletes the saved credentials. The catalog and the account and category picks are kept. */
    fun removeCredentials() {
        settings.clearConfig(type)
        form.update {
            it.copy(
                values = emptyMap(),
                revealed = emptySet(),
                choices = emptyMap(),
                configured = false,
                saved = false,
                message = null,
                confirmRemove = false,
            )
        }
        if (type == settings.activeDestination) viewModelScope.launch { status.check() }
    }

    /** Saves the normalised values and returns them. Does nothing when the destination has no provider. */
    private fun persist(): Map<String, String> {
        val f = form.value
        val normalized = normalizeConfigValues(f.fields, f.values)
        val p = provider ?: return normalized
        settings.saveConfig(type, normalized)
        // A destination with no remote catalog has nothing to fetch, so its saved lists are the catalog now.
        if (!p.capabilities.remoteAccounts && !p.capabilities.remoteCategories) {
            settings.saveCatalog(type, p.localCatalog(normalized))
        }
        form.update {
            it.copy(
                values = normalized,
                saved = true,
                message = null,
                configured = registry.isConfigured(type),
            )
        }
        return normalized
    }

    /** Loads the options of the remote-choice fields, once the credentials are saved. A failed load shows no options. */
    private fun loadChoices() {
        val p = provider ?: return
        val remote = p.fields.filter { it.kind == FieldKind.REMOTE_CHOICE }
        if (remote.isEmpty() || !registry.isConfigured(type)) return
        val values = form.value.values
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                remote.associate { field -> field.key to optionsOf(p, field.key, values) }
            }
            form.update { it.copy(choices = loaded) }
        }
    }

    private suspend fun optionsOf(p: DestinationProvider, key: String, values: Map<String, String>): List<Choice> = try {
        p.options(key, values)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    companion object {
        /** The route argument that names the destination. */
        const val ARG_TYPE = "type"
    }
}
