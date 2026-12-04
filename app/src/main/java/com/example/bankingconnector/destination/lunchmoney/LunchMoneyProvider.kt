package com.example.bankingconnector.destination.lunchmoney

import com.example.bankingconnector.R
import com.example.bankingconnector.destination.Capabilities
import com.example.bankingconnector.destination.ConfigField
import com.example.bankingconnector.destination.Destination
import com.example.bankingconnector.destination.DestinationMemo
import com.example.bankingconnector.destination.DestinationProvider
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.FieldKind
import javax.inject.Inject

/** Describes the Lunch Money destination: one access token. Accounts and categories come from the account. */
class LunchMoneyProvider @Inject constructor() : DestinationProvider {

    override val type = DestinationType.LUNCH_MONEY

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        ConfigField(KEY_TOKEN, R.string.lunch_money_field_token, FieldKind.SECRET, hintRes = R.string.lunch_money_hint_token),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = LunchMoneyDestination(
        api = LunchMoneyApi(LunchMoneyApi.BASE_URL, values[KEY_TOKEN].orEmpty().trim()),
    )

    companion object {
        /** Manual accounts and categories are listed by the API, and a transaction is booked to one account. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = true,
            remoteCategories = true,
            requiresAccount = true,
            supportsLocation = false,
            supportsRemoteDelete = true,
        )

        const val KEY_TOKEN = "token"
    }
}
