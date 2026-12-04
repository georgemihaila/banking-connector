package com.example.bankingconnector.destination.ynab

import com.example.bankingconnector.R
import com.example.bankingconnector.destination.Capabilities
import com.example.bankingconnector.destination.Choice
import com.example.bankingconnector.destination.ConfigField
import com.example.bankingconnector.destination.Destination
import com.example.bankingconnector.destination.DestinationMemo
import com.example.bankingconnector.destination.DestinationProvider
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.FieldKind
import javax.inject.Inject

/** Describes the YNAB destination: a personal access token, then a budget picked from the token's budgets. */
class YnabProvider @Inject constructor() : DestinationProvider {

    override val type = DestinationType.YNAB

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        ConfigField(KEY_TOKEN, R.string.ynab_field_token, FieldKind.SECRET, hintRes = R.string.ynab_hint_token),
        ConfigField(KEY_BUDGET, R.string.ynab_field_budget, FieldKind.REMOTE_CHOICE, hintRes = R.string.ynab_hint_budget),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = YnabDestination(
        api = YnabApi(YnabApi.BASE_URL, values[KEY_TOKEN].orEmpty().trim()),
        planId = values[KEY_BUDGET].orEmpty().trim(),
    )

    /** The budgets, once a token is typed. Other fields have no options. */
    override suspend fun options(key: String, values: Map<String, String>): List<Choice> {
        if (key != KEY_BUDGET) return emptyList()
        val token = values[KEY_TOKEN].orEmpty().trim()
        if (token.isEmpty()) return emptyList()
        return YnabApi(YnabApi.BASE_URL, token).budgets()
    }

    companion object {
        /** YNAB has accounts and categories for each budget, and an account is needed for every transaction. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = true,
            remoteCategories = true,
            requiresAccount = true,
            supportsLocation = false,
        )

        const val KEY_TOKEN = "token"
        const val KEY_BUDGET = "budget"
    }
}
