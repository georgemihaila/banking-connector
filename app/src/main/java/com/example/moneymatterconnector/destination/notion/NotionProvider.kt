package com.example.moneymatterconnector.destination.notion

import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.Choice
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.LocalList
import com.example.moneymatterconnector.destination.notion.NotionDestination.Companion.DATE
import com.example.moneymatterconnector.destination.notion.NotionDestination.Companion.NUMBER
import com.example.moneymatterconnector.destination.notion.NotionDestination.Companion.RICH_TEXT
import com.example.moneymatterconnector.destination.notion.NotionDestination.Companion.SELECT
import com.example.moneymatterconnector.destination.notion.NotionDestination.Companion.STATUS
import com.example.moneymatterconnector.destination.notion.NotionDestination.Companion.TITLE
import javax.inject.Inject

/**
 * Describes the Notion destination: an integration token, the database (data source) to write to, and which property
 * holds each part of a transaction. Accounts and categories come from the options of the mapped select properties.
 */
class NotionProvider @Inject constructor() : DestinationProvider {

    override val type = DestinationType.NOTION

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        ConfigField(KEY_TOKEN, R.string.notion_field_token, FieldKind.SECRET, hintRes = R.string.notion_hint_token),
        ConfigField(KEY_DATABASE, R.string.notion_field_database, FieldKind.REMOTE_CHOICE, hintRes = R.string.notion_hint_database),
        ConfigField(KEY_TITLE, R.string.notion_field_title, FieldKind.REMOTE_CHOICE, hintRes = R.string.notion_hint_title),
        ConfigField(KEY_AMOUNT, R.string.notion_field_amount, FieldKind.REMOTE_CHOICE, hintRes = R.string.notion_hint_amount),
        ConfigField(KEY_DATE, R.string.notion_field_date, FieldKind.REMOTE_CHOICE, hintRes = R.string.notion_hint_date),
        ConfigField(KEY_REFERENCE, R.string.notion_field_reference, FieldKind.REMOTE_CHOICE, hintRes = R.string.notion_hint_reference),
        ConfigField(
            KEY_CATEGORY,
            R.string.notion_field_category,
            FieldKind.REMOTE_CHOICE,
            required = false,
            hintRes = R.string.notion_hint_category,
        ),
        ConfigField(
            KEY_ACCOUNT,
            R.string.notion_field_account,
            FieldKind.REMOTE_CHOICE,
            required = false,
            hintRes = R.string.notion_hint_account,
        ),
        ConfigField(KEY_ACCOUNTS, R.string.notion_field_accounts, FieldKind.LOCAL_LIST, required = false, hintRes = R.string.notion_hint_lists),
        ConfigField(KEY_CATEGORIES, R.string.notion_field_categories, FieldKind.LOCAL_LIST, required = false, hintRes = R.string.notion_hint_lists),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = NotionDestination(
        api = NotionApi(token = values[KEY_TOKEN].orEmpty().trim()),
        config = NotionConfig(
            dataSourceId = values[KEY_DATABASE].orEmpty().trim(),
            titlePropertyId = values[KEY_TITLE].orEmpty(),
            amountPropertyId = values[KEY_AMOUNT].orEmpty(),
            datePropertyId = values[KEY_DATE].orEmpty(),
            referencePropertyId = values[KEY_REFERENCE].orEmpty(),
            categoryPropertyId = values[KEY_CATEGORY]?.takeIf { it.isNotBlank() },
            accountPropertyId = values[KEY_ACCOUNT]?.takeIf { it.isNotBlank() },
            localAccounts = LocalList.decode(values[KEY_ACCOUNTS]),
            localCategories = LocalList.decode(values[KEY_CATEGORIES]),
        ),
    )

    /** The databases the token can see, then the properties of the chosen database, filtered by the role's type. */
    override suspend fun options(key: String, values: Map<String, String>): List<Choice> {
        val token = values[KEY_TOKEN].orEmpty().trim()
        if (token.isEmpty()) return emptyList()
        val api = NotionApi(token)
        if (key == KEY_DATABASE) return api.dataSources().map { Choice(it.id, it.title) }
        val database = values[KEY_DATABASE].orEmpty().trim()
        if (database.isEmpty() || key !in PROPERTY_TYPES) return emptyList()
        return propertyChoices(key, api.properties(database))
    }

    companion object {
        /** Accounts and categories come from select options, and a transaction does not need an account. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = true,
            remoteCategories = true,
            requiresAccount = false,
            supportsLocation = false,
        )

        const val KEY_TOKEN = "token"
        const val KEY_DATABASE = "database"
        const val KEY_TITLE = "titleProperty"
        const val KEY_AMOUNT = "amountProperty"
        const val KEY_DATE = "dateProperty"
        const val KEY_REFERENCE = "referenceProperty"
        const val KEY_CATEGORY = "categoryProperty"
        const val KEY_ACCOUNT = "accountProperty"
        const val KEY_ACCOUNTS = "accounts"
        const val KEY_CATEGORIES = "categories"

        /** The property types each mapping role accepts. */
        private val PROPERTY_TYPES: Map<String, Set<String>> = mapOf(
            KEY_TITLE to setOf(TITLE),
            KEY_AMOUNT to setOf(NUMBER),
            KEY_DATE to setOf(DATE),
            KEY_REFERENCE to setOf(RICH_TEXT),
            KEY_CATEGORY to setOf(SELECT, STATUS, RICH_TEXT),
            KEY_ACCOUNT to setOf(SELECT, STATUS, RICH_TEXT),
        )

        /** The properties offered for a role: those of an accepted type, shown by name, saved by id. */
        internal fun propertyChoices(key: String, properties: List<NotionProperty>): List<Choice> {
            val types = PROPERTY_TYPES[key] ?: return emptyList()
            return properties.filter { it.type in types }.map { Choice(it.id, it.name) }
        }
    }
}
