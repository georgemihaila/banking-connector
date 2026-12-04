package com.example.moneymatterconnector.destination.lunchmoney

import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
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
        )

        const val KEY_TOKEN = "token"
    }
}
