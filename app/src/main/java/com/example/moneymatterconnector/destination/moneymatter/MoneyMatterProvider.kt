package com.example.moneymatterconnector.destination.moneymatter

import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import javax.inject.Inject

/** Describes the MoneyMatter destination: a server address, an email and a password. */
class MoneyMatterProvider @Inject constructor() : DestinationProvider {

    override val type = DestinationType.MONEYMATTER

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        ConfigField(KEY_URL, R.string.moneymatter_field_url, FieldKind.URL, hintRes = R.string.moneymatter_hint_url),
        ConfigField(KEY_EMAIL, R.string.moneymatter_field_email, FieldKind.TEXT),
        ConfigField(KEY_PASSWORD, R.string.moneymatter_field_password, FieldKind.SECRET),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = MoneyMatterDestination(
        baseUrl = values[KEY_URL].orEmpty().trim().trimEnd('/'),
        email = values[KEY_EMAIL].orEmpty().trim(),
        password = values[KEY_PASSWORD].orEmpty(),
        memo = memo,
    )

    companion object {
        /** The MoneyMatter server lists accounts and categories and needs an account for every transaction. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = true,
            remoteCategories = true,
            requiresAccount = true,
            supportsLocation = true,
        )

        const val KEY_URL = "url"
        const val KEY_EMAIL = "email"
        const val KEY_PASSWORD = "password"
    }
}
