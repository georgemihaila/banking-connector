package com.example.bankingconnector.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject

/** Why a Claude key was not accepted: the API refused it, or it could not be reached to be checked. */
enum class ClaudeKeyProblem { REJECTED, UNREACHABLE }

/** Checks a Claude key against the API before the app keeps it. */
interface ClaudeKeyCheck {
    /** Null when the key works. Otherwise the reason it does not. */
    suspend fun check(key: String): ClaudeKeyProblem?
}

/** Checks the key by listing one model. That request uses no tokens. */
class HttpClaudeKeyCheck @Inject constructor(private val http: OkHttpClient) : ClaudeKeyCheck {
    override suspend fun check(key: String): ClaudeKeyProblem? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/models?limit=1")
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .get()
            .build()
        try {
            val result = http.call(request)
            when {
                result.isSuccessful -> null
                result.code == 401 || result.code == 403 -> ClaudeKeyProblem.REJECTED
                else -> ClaudeKeyProblem.UNREACHABLE
            }
        } catch (e: IOException) {
            ClaudeKeyProblem.UNREACHABLE
        }
    }
}
