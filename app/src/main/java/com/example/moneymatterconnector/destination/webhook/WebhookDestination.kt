package com.example.moneymatterconnector.destination.webhook

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import com.example.moneymatterconnector.net.LenientJson
import com.example.moneymatterconnector.net.call
import com.example.moneymatterconnector.net.orThrow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.util.HexFormat
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

/**
 * Sends each transaction as a JSON POST to an address the user chooses. The payload and the signature are
 * described in docs/destinations/webhook.md. There is no remote catalog: the accounts and categories are the
 * names the user typed, so the name is also the id.
 */
class WebhookDestination(
    private val url: String,
    private val secret: String?,
    private val accounts: List<String>,
    private val categories: List<String>,
) : Destination {

    override val type: DestinationType = DestinationType.WEBHOOK

    override val capabilities = WebhookProvider.CAPABILITIES

    /** Checks the address and returns the typed lists. Nothing is sent, so this does not prove the server is up. */
    override suspend fun connect(): Catalog {
        httpUrl()
        return Catalog(
            accounts = accounts.map { Account(it, it) },
            categories = categories.map { Category(it, it) },
        )
    }

    override suspend fun send(tx: OutgoingTransaction): String? = withContext(Dispatchers.IO) {
        val target = httpUrl()
        // The signature covers these exact bytes, so the body is serialised once and sent as is.
        val body = tx.toWebhookJson().toString().toByteArray(Charsets.UTF_8)
        val request = Request.Builder()
            .url(target)
            .header("Accept", "application/json")
            .post(body.toRequestBody(JSON_TYPE))
        secret?.let { request.header(WebhookSignature.HEADER, WebhookSignature.sign(it, body)) }
        val response = http.call(request.build()).orThrow("Webhook")
        remoteIdOf(response)
    }

    private fun httpUrl() = url.toHttpUrlOrNull()
        ?: throw IllegalArgumentException("The webhook address must start with http:// or https://")

    /** The optional "id" the receiver returns, or null when it returned none. */
    private fun remoteIdOf(body: String): String? {
        val root = runCatching { LenientJson.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val id = root["id"] as? JsonPrimitive ?: return null
        return if (id is JsonNull) null else id.content
    }

    companion object {
        private val JSON_TYPE = "application/json".toMediaType()

        /** Redirects are not followed, so the body and signature never go to an address the user did not enter. */
        private val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }
    }
}

/**
 * The JSON body for one transaction. Version [VERSION] of the payload; see docs/destinations/webhook.md.
 * The amounts are signed, as in the CSV, Sheets and Notion destinations: income is positive, and expenses and
 * transfer legs are negative.
 */
internal fun OutgoingTransaction.toWebhookJson(): JsonObject {
    val signedMinor = if (type == TxType.INCOME) abs(amountMinor) else -abs(amountMinor)
    val signedAmount = BigDecimal(signedMinor).movePointLeft(2)
    return buildJsonObject {
        put("version", WebhookPayload.VERSION)
        put("externalId", externalId)
        put("id", id)
        put("type", type.name)
        put("amountMinor", signedMinor)
        put("amount", signedAmount.toPlainString())
        put("currency", currency)
        put("merchant", merchant)
        put("cardLast4", cardLast4)
        put("occurredAt", occurredAt)
        put("accountId", accountId)
        put("categoryId", categoryId)
        put("note", note)
        put(
            "location",
            location?.let { point ->
                buildJsonObject {
                    put("latitude", point.latitude)
                    put("longitude", point.longitude)
                }
            } ?: JsonNull,
        )
    }
}

object WebhookPayload {
    /** Bumped when a field is removed or changes meaning. Adding fields does not change it. */
    const val VERSION = 1
}

/** The HMAC-SHA256 scheme for the signature header. */
object WebhookSignature {
    const val HEADER = "X-Signature"

    /** `sha256=` followed by the lowercase hex HMAC-SHA256 of [body], keyed with the UTF-8 bytes of [secret]. */
    fun sign(secret: String, body: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body))
    }
}
