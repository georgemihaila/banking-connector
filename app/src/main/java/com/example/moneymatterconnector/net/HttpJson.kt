package com.example.moneymatterconnector.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** The JSON reader used for stored settings and every server response. Unknown keys are ignored. */
val LenientJson = Json { ignoreUnknownKeys = true }

private val JSON_TYPE = "application/json".toMediaType()

/** This object as a JSON request body. */
fun JsonObject.toJsonBody(): RequestBody = toString().toRequestBody(JSON_TYPE)

/** The status code and text of one HTTP response. */
class HttpResult(val code: Int, val body: String) {
    val isSuccessful: Boolean get() = code in 200..299
}

/** Runs [request] and reads the whole response. The response is closed before this returns. */
fun OkHttpClient.call(request: Request): HttpResult =
    newCall(request).execute().use { HttpResult(it.code, it.body?.string().orEmpty()) }

/**
 * The body when the request succeeded. Otherwise throws an IOException that starts with [label].
 * With [withBody] false the message is only the label and the status code.
 */
fun HttpResult.orThrow(label: String, withBody: Boolean = true): String {
    if (!isSuccessful) {
        throw HttpStatusException(if (withBody) "$label HTTP $code: ${body.take(200)}" else "$label: HTTP $code")
    }
    return body
}

/**
 * The server answered with an error status. It is still an IOException, so existing retry logic keeps
 * working, but it tells "the server refused" apart from "the server could not be reached".
 */
class HttpStatusException(message: String) : IOException(message)

/** A string member, or null when it is missing. */
fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.content
