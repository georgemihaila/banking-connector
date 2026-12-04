package com.example.moneymatterconnector.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.repository.CatalogRepository
import com.example.moneymatterconnector.data.repository.ConnectResult
import com.example.moneymatterconnector.data.repository.SettingsRepository
import com.example.moneymatterconnector.destination.DestinationText
import com.example.moneymatterconnector.destination.DestinationType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The MoneyMatter page: the server form, the connection test in progress, and its result. */
data class ServerSettingsUiState(
    val serverUrl: String,
    val email: String,
    val password: String,
    val showPassword: Boolean = false,
    val testing: Boolean = false,
    /** The message from the last connection test, or null before one has run. */
    val result: String? = null,
    /** True after a save and until the form is edited again. */
    val saved: Boolean = false,
)

@HiltViewModel
class ServerSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val catalog: CatalogRepository,
    private val text: DestinationText,
) : ViewModel() {

    private val form = MutableStateFlow(
        settings.state.value.let {
            ServerSettingsUiState(serverUrl = it.serverUrl, email = it.email, password = it.password)
        },
    )
    val uiState: StateFlow<ServerSettingsUiState> = form.asStateFlow()

    fun onServerUrlChange(value: String) = form.update { it.copy(serverUrl = value, saved = false) }
    fun onEmailChange(value: String) = form.update { it.copy(email = value, saved = false) }
    fun onPasswordChange(value: String) = form.update { it.copy(password = value, saved = false) }
    fun onToggleShowPassword() = form.update { it.copy(showPassword = !it.showPassword) }

    /** Keeps the values as typed. */
    fun save() {
        val f = form.value
        settings.saveServer(f.serverUrl, f.email, f.password)
        form.update { it.copy(saved = true) }
    }

    /** Saves the values, then signs in to check them. */
    fun testConnection() {
        save()
        form.update { it.copy(testing = true, result = null) }
        viewModelScope.launch {
            val message = when (val result = catalog.connect(DestinationType.MONEYMATTER)) {
                ConnectResult.NotConfigured -> text.format(R.string.moneymatter_connect_missing)
                is ConnectResult.Connected -> text.format(
                    R.string.moneymatter_connect_ok,
                    result.accountCount,
                    result.categoryCount,
                )
                is ConnectResult.Failed -> text.format(R.string.moneymatter_connect_failed, result.message)
            }
            form.update { it.copy(testing = false, result = message) }
        }
    }
}
