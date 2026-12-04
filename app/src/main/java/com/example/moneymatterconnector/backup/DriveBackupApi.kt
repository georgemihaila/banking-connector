package com.example.moneymatterconnector.backup

import com.example.moneymatterconnector.net.HttpStatusException
import com.example.moneymatterconnector.net.LenientJson
import com.example.moneymatterconnector.net.call
import com.example.moneymatterconnector.net.orThrow
import com.example.moneymatterconnector.net.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** A backup file in the app's Drive folder. [createdAt] is null when Drive did not return a readable time. */
data class DriveBackup(val id: String, val name: String, val sizeBytes: Long, val createdAt: Instant?)

/**
 * The Drive REST v3 calls for backups, over OkHttp. Files go in the app-data folder (the `drive.appdata` scope), where
 * only this app can read them. Each call takes the access token of the moment. The calls block, so run them on an IO
 * dispatcher. Redirects are not followed, so the token never goes anywhere but Google.
 */
class DriveBackupApi @Inject constructor() {

    /** Uploads [content] as a new file in the app-data folder. Returns the new file's id. */
    fun upload(token: String, name: String, content: ByteArray): String {
        val metadata = buildJsonObject {
            put("name", name)
            put("mimeType", "application/json")
            put("parents", buildJsonArray { add(JsonPrimitive(APP_DATA_FOLDER)) })
        }
        // multipart/related: the metadata part first, then the file itself.
        val body = MultipartBody.Builder()
            .setType(RELATED_TYPE)
            .addPart(metadata.toString().toRequestBody(JSON_TYPE))
            .addPart(content.toRequestBody(JSON_TYPE))
            .build()
        val url = baseUrl().newBuilder()
            .addPathSegments("upload/drive/v3/files")
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", "id")
            .build()
        val response = http.call(authorized(url, token).post(body).build()).orThrow(LABEL, withBody = false)
        return LenientJson.parseToJsonElement(response).jsonObject.str("id")
            ?: throw HttpStatusException("$LABEL did not return a file id")
    }

    /** The backup files in the app-data folder, newest first. Other files are not listed. */
    fun list(token: String): List<DriveBackup> {
        val url = baseUrl().newBuilder()
            .addPathSegments("drive/v3/files")
            .addQueryParameter("spaces", APP_DATA_FOLDER)
            .addQueryParameter("fields", "files(id,name,size,createdTime)")
            .addQueryParameter("orderBy", "createdTime desc")
            .addQueryParameter("pageSize", "100")
            .build()
        val response = http.call(authorized(url, token).get().build()).orThrow(LABEL, withBody = false)
        return parseList(response)
    }

    /** The content of one file, as text. Backups are JSON, so the text is the file. */
    fun download(token: String, id: String): ByteArray {
        val url = baseUrl().newBuilder()
            .addPathSegments("drive/v3/files")
            .addPathSegment(id)
            .addQueryParameter("alt", "media")
            .build()
        return http.call(authorized(url, token).get().build()).orThrow(LABEL, withBody = false).toByteArray(Charsets.UTF_8)
    }

    /** Deletes one file. Drive removes it at once; it is not kept in the trash. */
    fun delete(token: String, id: String) {
        val url = baseUrl().newBuilder()
            .addPathSegments("drive/v3/files")
            .addPathSegment(id)
            .build()
        http.call(authorized(url, token).delete().build()).orThrow(LABEL, withBody = false)
    }

    private fun baseUrl(): HttpUrl = BASE

    private fun authorized(url: HttpUrl, token: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("Authorization", "Bearer $token")

    companion object {
        const val LABEL = "Google Drive"
        const val APP_DATA_FOLDER = "appDataFolder"
        private val BASE = "https://www.googleapis.com/".toHttpUrl()
        private val JSON_TYPE = "application/json".toMediaType()
        private val RELATED_TYPE = "multipart/related".toMediaType()

        private val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

        /**
         * The backup files in a `files.list` response. Files whose name does not start with [BackupFormat.FILE_PREFIX]
         * are skipped, so the list never offers a file the app did not make.
         */
        fun parseList(json: String): List<DriveBackup> {
            val files = LenientJson.parseToJsonElement(json).jsonObject["files"] as? JsonArray ?: return emptyList()
            return files.mapNotNull { element ->
                val file = element as? JsonObject ?: return@mapNotNull null
                val id = file.str("id") ?: return@mapNotNull null
                val name = file.str("name") ?: return@mapNotNull null
                if (!name.startsWith(BackupFormat.FILE_PREFIX)) return@mapNotNull null
                DriveBackup(
                    id = id,
                    name = name,
                    sizeBytes = file.str("size")?.toLongOrNull() ?: 0L,
                    createdAt = file.str("createdTime")?.let { runCatching { Instant.parse(it) }.getOrNull() },
                )
            }
        }
    }
}
