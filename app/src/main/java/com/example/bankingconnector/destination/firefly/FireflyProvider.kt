package com.example.bankingconnector.destination.firefly

import com.example.bankingconnector.R
import com.example.bankingconnector.destination.Capabilities
import com.example.bankingconnector.destination.ConfigField
import com.example.bankingconnector.destination.Destination
import com.example.bankingconnector.destination.DestinationMemo
import com.example.bankingconnector.destination.DestinationProvider
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.FieldKind
import javax.inject.Inject

/** Describes the Firefly III destination: a server address and a personal access token. */
class FireflyProvider @Inject constructor() : DestinationProvider {

    override val type = DestinationType.FIREFLY

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        ConfigField(KEY_URL, R.string.firefly_field_url, FieldKind.URL, hintRes = R.string.firefly_hint_url),
        ConfigField(KEY_TOKEN, R.string.firefly_field_token, FieldKind.SECRET, hintRes = R.string.firefly_hint_token),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = FireflyDestination(
        baseUrl = FireflyDestination.parseBaseUrl(values[KEY_URL].orEmpty()),
        token = values[KEY_TOKEN].orEmpty().trim(),
    )

    companion object {
        /** Firefly lists its asset accounts and categories, and needs an asset account for every transaction. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = true,
            remoteCategories = true,
            requiresAccount = true,
            supportsLocation = false,
            supportsRemoteDelete = true,
        )

        const val KEY_URL = "url"
        const val KEY_TOKEN = "token"
    }
}
