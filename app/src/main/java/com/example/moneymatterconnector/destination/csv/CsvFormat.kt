package com.example.moneymatterconnector.destination.csv

/**
 * RFC 4180 CSV: fields are separated by commas and lines end with CRLF. A field that holds a comma, a double quote
 * or a line break is wrapped in double quotes, and each double quote inside it is doubled.
 */
object CsvFormat {
    const val NEWLINE = "\r\n"

    /** One line for [fields], without a line ending. */
    fun line(fields: List<String>): String = fields.joinToString(",") { escape(it) }

    fun escape(field: String): String =
        if (field.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else {
            field
        }

    /** Every row of [text]. Accepts CRLF and LF line endings; a final line ending does not start an empty row. */
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var touched = false
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        quoted = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> {
                        quoted = true
                        touched = true
                    }
                    ',' -> {
                        row.add(field.toString())
                        field.clear()
                        touched = true
                    }
                    '\r', '\n' -> {
                        if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                        row.add(field.toString())
                        rows.add(row)
                        row = mutableListOf()
                        field.clear()
                        touched = false
                    }
                    else -> {
                        field.append(c)
                        touched = true
                    }
                }
            }
            i++
        }
        if (touched || field.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows
    }
}
