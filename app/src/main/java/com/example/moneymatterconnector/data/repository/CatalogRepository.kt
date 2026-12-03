package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.net.MoneyMatterClientFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The accounts and categories cached from MoneyMatter, and the check that the server answers. */
@Singleton
class CatalogRepository @Inject constructor(
    private val settings: Settings,
    private val clients: MoneyMatterClientFactory,
) {
    /** Signs in, then refreshes the cached accounts and categories. Returns a message for the UI. */
    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        if (!settings.hasServer) return@withContext "Fill in the server, email and password first"
        try {
            val client = clients.create()
            client.signIn()
            val accounts = client.accounts()
            val categories = client.categories()
            settings.accounts = accounts
            settings.categories = categories
            "Connected. ${accounts.size} accounts, ${categories.size} categories"
        } catch (e: Exception) {
            "Failed: ${e.message}"
        }
    }
}
