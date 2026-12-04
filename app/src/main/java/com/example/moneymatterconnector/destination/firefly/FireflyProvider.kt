package com.example.moneymatterconnector.destination.firefly

import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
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
        )

        const val KEY_URL = "url"
        const val KEY_TOKEN = "token"
    }
}
