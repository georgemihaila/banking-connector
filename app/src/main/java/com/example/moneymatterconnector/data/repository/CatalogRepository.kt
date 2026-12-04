package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.destination.DestinationType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The outcome of a connection test. */
sealed interface ConnectResult {
    /** The form is missing a required field. Nothing was tried. */
    data object NotConfigured : ConnectResult

    /** The service accepted the credentials. The catalog is saved for this destination. */
    data class Connected(val accountCount: Int, val categoryCount: Int) : ConnectResult

    data class Failed(val message: String) : ConnectResult
}

/** Checks a destination's credentials and keeps the accounts and categories it offers. */
@Singleton
class CatalogRepository @Inject constructor(
    private val settings: DestinationSettings,
    private val registry: DestinationRegistry,
) {
    /** Connects with the saved settings, then saves the catalog for [type]. */
    suspend fun connect(type: DestinationType): ConnectResult = withContext(Dispatchers.IO) {
        val destination = registry.forType(type) ?: return@withContext ConnectResult.NotConfigured
        try {
            val catalog = destination.connect()
            settings.saveCatalog(type, catalog)
            ConnectResult.Connected(catalog.accounts.size, catalog.categories.size)
        } catch (e: Exception) {
            ConnectResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
}
