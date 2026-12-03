package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.net.HttpStatusException
import com.example.moneymatterconnector.net.MoneyMatterClientFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Whether the MoneyMatter server can be used right now. */
sealed interface ServerStatus {
    /** Not checked yet. */
    data object Unknown : ServerStatus

    /** No server, email or password is saved, so there is nothing to check. */
    data object NotSetUp : ServerStatus

    /** The server answered and the saved sign-in works. */
    data object Connected : ServerStatus

    /** The server could not be reached over the network. */
    data class Unreachable(val reason: String) : ServerStatus

    /** The server answered, but signing in or reading data was refused. */
    data class Rejected(val reason: String) : ServerStatus
}

/** Checks the MoneyMatter server and keeps the latest result for the screens to show. */
@Singleton
class ServerStatusRepository @Inject constructor(
    private val settings: Settings,
    private val clients: MoneyMatterClientFactory,
) {
    private val _status = MutableStateFlow<ServerStatus>(ServerStatus.Unknown)
    val status: StateFlow<ServerStatus> = _status.asStateFlow()

    /** Signs in and reads the accounts, which proves both the address and the login. Updates [status]. */
    suspend fun check() {
        val configured = withContext(Dispatchers.IO) { settings.hasServer }
        _status.value = if (!configured) {
            ServerStatus.NotSetUp
        } else {
            try {
                withContext(Dispatchers.IO) { clients.create().accounts() }
                ServerStatus.Connected
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpStatusException) {
                // The server answered, so it is reachable. Its answer is the problem.
                ServerStatus.Rejected(e.message?.take(160) ?: "The server refused the request")
            } catch (e: IOException) {
                ServerStatus.Unreachable(e.message?.take(160) ?: e.javaClass.simpleName)
            } catch (e: Exception) {
                ServerStatus.Rejected(e.message?.take(160) ?: e.javaClass.simpleName)
            }
        }
    }
}
