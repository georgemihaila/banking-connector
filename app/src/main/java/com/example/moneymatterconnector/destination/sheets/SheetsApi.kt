package com.example.moneymatterconnector.destination.sheets

import com.example.moneymatterconnector.net.LenientJson
import com.example.moneymatterconnector.net.call
import com.example.moneymatterconnector.net.orThrow
import com.example.moneymatterconnector.net.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * The three Sheets REST calls the destination makes. Every call takes the access token of the moment. The calls block,
 * so run them on an IO dispatcher. See docs/destinations/sheets.md for the endpoints and their shapes.
 */
class SheetsApi(private val baseUrl: HttpUrl = DEFAULT_BASE) {

    /** `spreadsheets.get` with `fields=spreadsheetId`: one cheap call that proves the token can reach the file. */
    fun checkSpreadsheet(token: String, spreadsheetId: String) {
        val url = baseUrl.newBuilder()
            .addPathSegments("v4/spreadsheets")
            .addPathSegment(spreadsheetId)
            .addQueryParameter("fields", "spreadsheetId")
            .build()
        http.call(authorized(url, token).get().build()).orThrow(LABEL)
    }

    /** `spreadsheets.create`: a spreadsheet with one tab named [tab]. Returns the new spreadsheet id. */
    fun createSpreadsheet(token: String, title: String, tab: String): String {
        val body = buildJsonObject {
            put("properties", buildJsonObject { put("title", title) })
            put(
                "sheets",
                buildJsonArray {
                    add(buildJsonObject { put("properties", buildJsonObject { put("title", tab) }) })
                },
            )
        }
        val url = baseUrl.newBuilder().addPathSegments("v4/spreadsheets").build()
        val response = http.call(authorized(url, token).post(body.toString().toRequestBody(JSON_TYPE)).build())
            .orThrow(LABEL)
        return LenientJson.parseToJsonElement(response).jsonObject.str("spreadsheetId")
            ?: throw IllegalStateException("$LABEL did not return a spreadsheet id")
    }

    /** The first cell of every row of [tab] (column A). Empty when the tab has no values. */
    fun firstColumn(token: String, spreadsheetId: String, tab: String): List<String> {
        val url = valuesUrl(spreadsheetId, "$tab!A:A").build()
        val root = LenientJson.parseToJsonElement(http.call(authorized(url, token).get().build()).orThrow(LABEL))
            .jsonObject
        val rows = root["values"] as? JsonArray ?: return emptyList()
        return rows.mapNotNull { row -> (row as? JsonArray)?.getOrNull(0)?.let(::textOf) }
    }

    /**
     * `spreadsheets.values.append` with `valueInputOption=RAW`. Each row is stored as given: text stays text and no
     * cell is read as a formula. `insertDataOption=INSERT_ROWS` adds the rows below the table.
     */
    fun append(token: String, spreadsheetId: String, range: String, rows: List<JsonArray>) {
        val body = buildJsonObject {
            put("majorDimension", "ROWS")
            put("values", JsonArray(rows))
        }
        val url = valuesUrl(spreadsheetId, "$range:append").apply {
            addQueryParameter("valueInputOption", "RAW")
            addQueryParameter("insertDataOption", "INSERT_ROWS")
        }.build()
        http.call(authorized(url, token).post(body.toString().toRequestBody(JSON_TYPE)).build()).orThrow(LABEL)
    }

    private fun valuesUrl(spreadsheetId: String, range: String): HttpUrl.Builder = baseUrl.newBuilder()
        .addPathSegments("v4/spreadsheets")
        .addPathSegment(spreadsheetId)
        .addPathSegment("values")
        .addPathSegment(range)

    private fun authorized(url: HttpUrl, token: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("Authorization", "Bearer $token")

    private fun textOf(element: JsonElement): String? = (element as? JsonPrimitive)?.contentOrNull

    companion object {
        const val LABEL = "Google Sheets"
        val DEFAULT_BASE = "https://sheets.googleapis.com/".toHttpUrl()
        private val JSON_TYPE = "application/json".toMediaType()

        /** Redirects are not followed, so the token never goes to an address other than Google's. */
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
