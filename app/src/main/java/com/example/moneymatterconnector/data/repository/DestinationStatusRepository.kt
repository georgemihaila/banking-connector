package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.net.HttpStatusException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Whether the active destination can be used right now. */
sealed interface ServerStatus {
    /** Not checked yet. */
    data object Unknown : ServerStatus

    /** The active destination has no saved credentials, so there is nothing to check. */
    data object NotSetUp : ServerStatus

    /** The service answered and the saved sign-in works. */
    data object Connected : ServerStatus

    /** The service could not be reached over the network. */
    data class Unreachable(val reason: String) : ServerStatus

    /** The service answered, but signing in or reading data was refused. */
    data class Rejected(val reason: String) : ServerStatus
}

/** Checks the active destination and keeps the latest result for the screens to show. */
@Singleton
class DestinationStatusRepository @Inject constructor(
    private val registry: DestinationRegistry,
) {
    private val _status = MutableStateFlow<ServerStatus>(ServerStatus.Unknown)
    val status: StateFlow<ServerStatus> = _status.asStateFlow()

    /** Runs the active destination's cheap check. Updates [status]. */
    suspend fun check() {
        _status.value = try {
            val destination = withContext(Dispatchers.IO) { registry.active() }
            if (destination == null) {
                ServerStatus.NotSetUp
            } else {
                withContext(Dispatchers.IO) { destination.ping() }
                ServerStatus.Connected
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpStatusException) {
            // The service answered, so it is reachable. Its answer is the problem.
            ServerStatus.Rejected(e.message?.take(160) ?: "The service refused the request")
        } catch (e: IOException) {
            ServerStatus.Unreachable(e.message?.take(160) ?: e.javaClass.simpleName)
        } catch (e: Exception) {
            ServerStatus.Rejected(e.message?.take(160) ?: e.javaClass.simpleName)
        }
    }
}
