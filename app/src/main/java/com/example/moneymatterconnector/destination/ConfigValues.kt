package com.example.moneymatterconnector.destination

/**
 * A list the user types, such as account or category names for a destination without a remote catalog.
 * Stored as one name per line. Blank and repeated names are dropped.
 */
object LocalList {
    fun encode(items: List<String>): String = items
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString("\n")

    fun decode(raw: String?): List<String> = raw.orEmpty()
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

/** The fields that must have a value before the destination counts as set up. Same rule as the registry. */
fun missingRequiredFields(fields: List<ConfigField>, values: Map<String, String>): List<ConfigField> =
    fields.filter { it.required && values[it.key].isNullOrBlank() }

/**
 * Tidies typed values before they are saved: surrounding spaces are removed, and a trailing slash is removed from
 * URLs. Secrets are kept exactly as typed, since a space can be part of a password.
 */
fun normalizeConfigValues(fields: List<ConfigField>, values: Map<String, String>): Map<String, String> =
    values.mapValues { (key, value) ->
        when (fields.firstOrNull { it.key == key }?.kind) {
            FieldKind.SECRET, FieldKind.LOCAL_LIST -> value
            FieldKind.URL -> value.trim().trimEnd('/')
            else -> value.trim()
        }
    }
