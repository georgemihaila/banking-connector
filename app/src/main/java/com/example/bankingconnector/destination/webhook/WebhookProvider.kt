package com.example.bankingconnector.destination.webhook

import com.example.bankingconnector.R
import com.example.bankingconnector.destination.Capabilities
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.destination.ConfigField
import com.example.bankingconnector.destination.Destination
import com.example.bankingconnector.destination.DestinationMemo
import com.example.bankingconnector.destination.DestinationProvider
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.FieldKind
import com.example.bankingconnector.destination.LocalList
import com.example.bankingconnector.net.Account
import com.example.bankingconnector.net.Category
import javax.inject.Inject

/** Describes the webhook destination: an address, an optional signing secret, and the account and category names. */
class WebhookProvider @Inject constructor() : DestinationProvider {

    override val type = DestinationType.WEBHOOK

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        ConfigField(KEY_URL, R.string.webhook_field_url, FieldKind.URL, hintRes = R.string.webhook_hint_url),
        ConfigField(
            KEY_SECRET,
            R.string.webhook_field_secret,
            FieldKind.SECRET,
            required = false,
            hintRes = R.string.webhook_hint_secret,
        ),
        ConfigField(
            KEY_ACCOUNTS,
            R.string.webhook_field_accounts,
            FieldKind.LOCAL_LIST,
            required = false,
            hintRes = R.string.webhook_hint_lists,
        ),
        ConfigField(
            KEY_CATEGORIES,
            R.string.webhook_field_categories,
            FieldKind.LOCAL_LIST,
            required = false,
            hintRes = R.string.webhook_hint_lists,
        ),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = WebhookDestination(
        url = values[KEY_URL].orEmpty().trim(),
        secret = values[KEY_SECRET]?.takeIf { it.isNotBlank() },
        // Names are the ids here, so a repeated name would give two rows with the same id.
        accounts = LocalList.decode(values[KEY_ACCOUNTS]).distinct(),
        categories = LocalList.decode(values[KEY_CATEGORIES]).distinct(),
    )

    override fun localCatalog(values: Map<String, String>): Catalog = Catalog(
        accounts = LocalList.decode(values[KEY_ACCOUNTS]).distinct().map { Account(it, it) },
        categories = LocalList.decode(values[KEY_CATEGORIES]).distinct().map { Category(it, it) },
    )

    companion object {
        /** The receiver has no catalog of its own, and an account is optional: the payload simply carries none. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = false,
            remoteCategories = false,
            requiresAccount = false,
            supportsLocation = true,
        )

        const val KEY_URL = "url"
        const val KEY_SECRET = "secret"
        const val KEY_ACCOUNTS = "accounts"
        const val KEY_CATEGORIES = "categories"
    }
}
