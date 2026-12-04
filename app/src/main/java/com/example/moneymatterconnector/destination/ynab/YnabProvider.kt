package com.example.moneymatterconnector.destination.ynab

import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.Choice
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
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
