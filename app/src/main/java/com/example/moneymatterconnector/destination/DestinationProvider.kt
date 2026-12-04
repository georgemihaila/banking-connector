package com.example.moneymatterconnector.destination

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import dagger.MapKey

/** How one configuration field is shown and stored. */
enum class FieldKind {
    TEXT,
    URL,
    SECRET,
    MULTILINE,

    /** A list the user types, such as account or category names for a destination without a catalog. */
    LOCAL_LIST,

    /** A choice whose options come from the service, see [DestinationProvider.options]. */
    REMOTE_CHOICE,

    /**
     * Saved with the other values but not drawn by the generic form. The provider's [DestinationProvider.CustomSection]
     * sets it, for example a file address picked with a file picker. Still required when [ConfigField.required] is true.
     */
    HIDDEN,
}

/**
 * One field of a destination's settings form. Values are stored by [key] in a map, as JSON.
 */
data class ConfigField(
    val key: String,
    @param:StringRes val labelRes: Int,
    val kind: FieldKind,
    val required: Boolean = true,
    @param:StringRes val hintRes: Int? = null,
)

/** One option of a [FieldKind.REMOTE_CHOICE] field. */
data class Choice(val id: String, val label: String)

/**
 * Describes one destination type to the app: its form, and how to build it from saved values.
 * Each destination provides one of these through a Hilt `@IntoMap` binding keyed by [DestinationType].
 */
interface DestinationProvider {
    val type: DestinationType

    /** What the destination can do. Known before it is set up, so the screens can ask the right questions. */
    val capabilities: Capabilities
    val fields: List<ConfigField>

    /** Builds a destination from its saved values. [memo] keeps small facts between sends, such as a cached tag id. */
    fun create(values: Map<String, String>, memo: DestinationMemo): Destination

    /** The options for a [FieldKind.REMOTE_CHOICE] field, from the credentials typed so far. */
    suspend fun options(key: String, values: Map<String, String>): List<Choice> = emptyList()

    /**
     * The accounts and categories of a destination with no remote catalog, read from the saved values without any
     * network call. Saving the form writes this to the catalog cache, so the pickers update without Test connection.
     */
    fun localCatalog(values: Map<String, String>): Catalog = Catalog.EMPTY

    /** A slot for custom UI, such as a sign-in button or a file picker. Shown below the generic fields. */
    @Composable
    fun CustomSection(values: Map<String, String>, onValuesChange: (Map<String, String>) -> Unit) {
    }
}

/** A small store a destination can keep facts in. It is cleared when that destination's settings are saved. */
interface DestinationMemo {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

/** Hilt map key: one provider per [DestinationType]. */
@MapKey
annotation class DestinationKey(val value: DestinationType)
