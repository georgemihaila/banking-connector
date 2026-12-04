package com.example.moneymatterconnector.destination.actual

import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import javax.inject.Inject

/**
 * Describes the Actual Budget destination: the address of the actual-http-api wrapper the user runs, its API key, the
 * budget's sync id, and the budget's encryption password when it has one.
 */
class ActualProvider @Inject constructor() : DestinationProvider {

    override val type = DestinationType.ACTUAL

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        ConfigField(KEY_URL, R.string.actual_field_url, FieldKind.URL, hintRes = R.string.actual_hint_url),
        ConfigField(KEY_API_KEY, R.string.actual_field_api_key, FieldKind.SECRET, hintRes = R.string.actual_hint_api_key),
        ConfigField(KEY_BUDGET_ID, R.string.actual_field_budget_id, FieldKind.TEXT, hintRes = R.string.actual_hint_budget_id),
        ConfigField(
            KEY_ENCRYPTION_PASSWORD,
            R.string.actual_field_encryption_password,
            FieldKind.SECRET,
            required = false,
            hintRes = R.string.actual_hint_encryption_password,
        ),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = ActualDestination(
        ActualApi(
            wrapperUrl = ActualApi.parseWrapperUrl(values[KEY_URL].orEmpty()),
            apiKey = values[KEY_API_KEY].orEmpty().trim(),
            budgetSyncId = values[KEY_BUDGET_ID].orEmpty().trim(),
            encryptionPassword = values[KEY_ENCRYPTION_PASSWORD]?.takeIf { it.isNotEmpty() },
        ),
    )

    companion object {
        /** Accounts and categories are listed by the wrapper, and a transaction is booked to one account. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = true,
            remoteCategories = true,
            requiresAccount = true,
            supportsLocation = false,
        )

        const val KEY_URL = "url"
        const val KEY_API_KEY = "apiKey"
        const val KEY_BUDGET_ID = "budgetId"
        const val KEY_ENCRYPTION_PASSWORD = "encryptionPassword"
    }
}
