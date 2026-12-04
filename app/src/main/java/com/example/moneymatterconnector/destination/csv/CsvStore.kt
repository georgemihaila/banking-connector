package com.example.moneymatterconnector.destination.csv

import android.content.ContentResolver
import android.net.Uri
import java.io.FileNotFoundException

/** The file transactions are written to. [CsvDestination] uses this so its logic can be tested without Android. */
interface CsvStore {
    /** True while the app still holds read and write access to the file. */
    fun hasAccess(): Boolean

    /** The whole file as text. Empty when the file is empty. */
    fun readAll(): String

    /** Adds [text] at the end of the file. */
    fun append(text: String)
}

/** A file the user picked with the system file picker, reached through its content URI. */
class ContentCsvStore(private val resolver: ContentResolver, private val uri: Uri) : CsvStore {

    override fun hasAccess(): Boolean = resolver.persistedUriPermissions.any {
        it.uri == uri && it.isReadPermission && it.isWritePermission
    }

    override fun readAll(): String {
        val input = resolver.openInputStream(uri) ?: throw FileNotFoundException("The CSV file cannot be opened")
        return input.use { String(it.readBytes(), Charsets.UTF_8) }
    }

    override fun append(text: String) {
        val output = resolver.openOutputStream(uri, "wa") ?: throw FileNotFoundException("The CSV file cannot be opened")
        output.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}
