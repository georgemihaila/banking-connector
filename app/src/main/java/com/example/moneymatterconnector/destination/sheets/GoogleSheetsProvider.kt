package com.example.moneymatterconnector.destination.sheets

import android.content.Context
import androidx.compose.runtime.Composable
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.LocalList
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Describes the Google Sheets destination: a Google sign-in (drive.file only) that creates the spreadsheet, and the
 * account and category names the user types. The sign-in is the custom section below the generic fields.
 */
class GoogleSheetsProvider @Inject constructor(@param:ApplicationContext private val context: Context) : DestinationProvider {

    override val type = DestinationType.GOOGLE_SHEETS

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        // Set by the sign-in section below, after the spreadsheet is created. Required, but not drawn by the form.
        ConfigField(KEY_SPREADSHEET, R.string.sheets_field_spreadsheet, FieldKind.HIDDEN, hintRes = R.string.sheets_hint_spreadsheet),
        ConfigField(
            KEY_ACCOUNTS,
            R.string.sheets_field_accounts,
            FieldKind.LOCAL_LIST,
            required = false,
            hintRes = R.string.sheets_hint_lists,
        ),
        ConfigField(
            KEY_CATEGORIES,
            R.string.sheets_field_categories,
            FieldKind.LOCAL_LIST,
            required = false,
            hintRes = R.string.sheets_hint_lists,
        ),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = GoogleSheetsDestination(
        api = SheetsApi(),
        access = AuthorizationClientAccess(context.applicationContext),
        spreadsheetId = values[KEY_SPREADSHEET].orEmpty().trim(),
        catalog = catalogOf(values),
    )

    override fun localCatalog(values: Map<String, String>): Catalog = catalogOf(values)

    @Composable
    override fun CustomSection(values: Map<String, String>, onValuesChange: (Map<String, String>) -> Unit) {
        SheetsSignInSection(values, onValuesChange)
    }

    companion object {
        /** A spreadsheet is remote, but the account and category names are typed in, so there is no remote catalog. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = false,
            remoteCategories = false,
            requiresAccount = false,
            supportsLocation = true,
        )

        const val KEY_SPREADSHEET = "spreadsheet"
        const val KEY_ACCOUNTS = "accounts"
        const val KEY_CATEGORIES = "categories"

        /** The names become both the id and the name, and a repeated name is dropped. */
        internal fun catalogOf(values: Map<String, String>): Catalog = Catalog(
            accounts = LocalList.decode(values[KEY_ACCOUNTS]).distinct().map { Account(it, it) },
            categories = LocalList.decode(values[KEY_CATEGORIES]).distinct().map { Category(it, it) },
        )
    }
}
