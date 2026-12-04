package com.example.bankingconnector.destination.notion

import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.destination.Destination
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.OutgoingTransaction
import com.example.bankingconnector.net.Account
import com.example.bankingconnector.net.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId

/**
 * The property ids the user chose, from the database's schema. Ids survive a rename of the property. The lists are
 * used for accounts and categories when their property is missing or a text property, which has no options.
 */
data class NotionConfig(
    val dataSourceId: String,
    val titlePropertyId: String,
    val amountPropertyId: String,
    val datePropertyId: String,
    val referencePropertyId: String,
    val categoryPropertyId: String?,
    val accountPropertyId: String?,
    val localAccounts: List<String>,
    val localCategories: List<String>,
)

/**
 * A Notion database (a data source, in the current API). Each transaction becomes one page. The reference property
 * holds the external id and is searched before each create, so a retry after a timeout returns the page that
 * exists rather than making a second. See docs/destinations/notion.md.
 */
class NotionDestination(
    private val api: NotionApi,
    private val config: NotionConfig,
) : Destination {

    override val type: DestinationType = DestinationType.NOTION

    override val capabilities = NotionProvider.CAPABILITIES

    /** The accounts and categories: the options of the mapped select or status properties, else the local lists. */
    override suspend fun connect(): Catalog = withContext(Dispatchers.IO) {
        val mapping = mappingOf(api.properties(config.dataSourceId))
        Catalog(
            accounts = choicesOf(mapping.account, config.localAccounts).map { Account(it, it) },
            categories = choicesOf(mapping.category, config.localCategories).map { Category(it, it) },
        )
    }

    /** Reads the current user. Cheap, and it proves the token. */
    override suspend fun ping() {
        withContext(Dispatchers.IO) { api.me() }
    }

    override suspend fun send(tx: OutgoingTransaction): String? = withContext(Dispatchers.IO) {
        val mapping = mappingOf(api.properties(config.dataSourceId))
        api.findPage(config.dataSourceId, mapping.reference.name, tx.externalId)?.let { return@withContext it }
        api.createPage(config.dataSourceId, propertiesOf(tx, mapping))
    }

    override suspend fun deleteRemote(remoteId: String) {
        withContext(Dispatchers.IO) { api.archivePage(remoteId) }
    }

    /** The properties of one page. The amount is signed: money going out is negative, as in the other destinations. */
    private fun propertiesOf(tx: OutgoingTransaction, mapping: Mapping): JsonObject {
        val magnitude = tx.amount.abs()
        val signed = if (tx.type == TxType.INCOME) magnitude else magnitude.negate()
        val party = tx.merchant?.trim()?.takeIf { it.isNotEmpty() } ?: UNKNOWN_MERCHANT
        return buildJsonObject {
            put(mapping.title.name, buildJsonObject { put("title", richText(party.take(MAX_TEXT))) })
            put(mapping.amount.name, buildJsonObject { put("number", signed) })
            put(mapping.date.name, buildJsonObject {
                put("date", buildJsonObject { put("start", tx.occurredAt.toNotionDate()) })
            })
            put(mapping.reference.name, buildJsonObject { put("rich_text", richText(tx.externalId)) })
            mapping.category?.let { property ->
                tx.categoryId?.takeIf { it.isNotBlank() }?.let { put(property.name, choiceValue(property, it)) }
            }
            mapping.account?.let { property ->
                tx.accountId?.takeIf { it.isNotBlank() }?.let { put(property.name, choiceValue(property, it)) }
            }
        }
    }

    /** The chosen properties from the schema, checked for type. Throws with the reason when one is missing or wrong. */
    private fun mappingOf(schema: List<NotionProperty>): Mapping {
        fun pick(id: String, role: String, vararg types: String): NotionProperty {
            val property = schema.firstOrNull { it.id == id }
                ?: throw IllegalStateException("The $role property is not in the Notion database any more. Choose it again in settings.")
            require(property.type in types) {
                "The $role property must be ${types.joinToString(" or ")}, but \"${property.name}\" is ${property.type}."
            }
            return property
        }
        return Mapping(
            reference = pick(config.referencePropertyId, "reference", RICH_TEXT),
            title = pick(config.titlePropertyId, "title", TITLE),
            amount = pick(config.amountPropertyId, "amount", NUMBER),
            date = pick(config.datePropertyId, "date", DATE),
            category = config.categoryPropertyId?.let { pick(it, "category", SELECT, STATUS, RICH_TEXT) },
            account = config.accountPropertyId?.let { pick(it, "account", SELECT, STATUS, RICH_TEXT) },
        )
    }

    private class Mapping(
        val reference: NotionProperty,
        val title: NotionProperty,
        val amount: NotionProperty,
        val date: NotionProperty,
        val category: NotionProperty?,
        val account: NotionProperty?,
    )

    companion object {
        const val TITLE = "title"
        const val NUMBER = "number"
        const val DATE = "date"
        const val RICH_TEXT = "rich_text"
        const val SELECT = "select"
        const val STATUS = "status"

        /** Used when a transaction has no merchant, since the title property must have text. */
        const val UNKNOWN_MERCHANT = "Unknown merchant"

        /** Notion's limit on the text of one rich text item. */
        const val MAX_TEXT = 2000

        /** The options of a select or status property, or the local list when the property is missing or text. */
        internal fun choicesOf(property: NotionProperty?, local: List<String>): List<String> = when {
            property == null || property.type == RICH_TEXT -> local.distinct()
            else -> property.options.distinct()
        }

        /** A one-item rich text array, as Notion's text values take it. */
        internal fun richText(content: String): JsonArray = buildJsonArray {
            add(buildJsonObject { put("text", buildJsonObject { put("content", content) }) })
        }

        /** The value of an account or category property: an option by name for select and status, else text. */
        internal fun choiceValue(property: NotionProperty, value: String): JsonObject = when (property.type) {
            SELECT, STATUS -> buildJsonObject {
                put(property.type, buildJsonObject { put("name", value) })
            }
            else -> buildJsonObject { put("rich_text", richText(value.take(MAX_TEXT))) }
        }

        /** The day in the device's time zone, as an ISO date (yyyy-MM-dd). Notion's date property takes it as is. */
        internal fun Long.toNotionDate(): String = Instant.ofEpochMilli(this)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()
    }
}
