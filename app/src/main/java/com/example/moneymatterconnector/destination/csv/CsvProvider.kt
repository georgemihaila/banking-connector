package com.example.moneymatterconnector.destination.csv

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import com.example.moneymatterconnector.ui.components.MutedText
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Describes the CSV destination: the file the user picks, and the account and category names. The file is picked
 * with the system "create document" picker, and the app keeps access to it with a persistable URI permission.
 */
class CsvProvider @Inject constructor(@param:ApplicationContext private val context: Context) : DestinationProvider {

    override val type = DestinationType.CSV

    override val capabilities = CAPABILITIES

    override val fields = listOf(
        // Set by the file picker below. It is required, but the generic form does not draw it.
        ConfigField(KEY_FILE, R.string.csv_field_file, FieldKind.HIDDEN, hintRes = R.string.csv_hint_file),
        ConfigField(
            KEY_ACCOUNTS,
            R.string.csv_field_accounts,
            FieldKind.LOCAL_LIST,
            required = false,
            hintRes = R.string.csv_hint_lists,
        ),
        ConfigField(
            KEY_CATEGORIES,
            R.string.csv_field_categories,
            FieldKind.LOCAL_LIST,
            required = false,
            hintRes = R.string.csv_hint_lists,
        ),
    )

    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = CsvDestination(
        store = ContentCsvStore(context.contentResolver, values[KEY_FILE].orEmpty().toUri()),
        catalog = catalogOf(values),
    )

    override fun localCatalog(values: Map<String, String>): Catalog = catalogOf(values)

    @Composable
    override fun CustomSection(values: Map<String, String>, onValuesChange: (Map<String, String>) -> Unit) {
        CsvFileSection(values, onValuesChange)
    }

    companion object {
        /** The file is local, so there is no remote catalog and no network. The location columns are optional. */
        val CAPABILITIES = Capabilities(
            remoteAccounts = false,
            remoteCategories = false,
            requiresAccount = false,
            supportsLocation = true,
        )

        const val KEY_FILE = "file"
        const val KEY_ACCOUNTS = "accounts"
        const val KEY_CATEGORIES = "categories"

        /** Suggested file name in the picker. */
        const val DEFAULT_FILE_NAME = "transactions.csv"

        /** The names become both the id and the name, and a repeated name is dropped. */
        internal fun catalogOf(values: Map<String, String>): Catalog = Catalog(
            accounts = LocalList.decode(values[KEY_ACCOUNTS]).distinct().map { Account(it, it) },
            categories = LocalList.decode(values[KEY_CATEGORIES]).distinct().map { Category(it, it) },
        )
    }
}

/** Chooses the file. The choice is saved with Save, like the other fields. */
@Composable
private fun CsvFileSection(values: Map<String, String>, onValuesChange: (Map<String, String>) -> Unit) {
    val context = LocalContext.current
    val current = values[CsvProvider.KEY_FILE]?.takeIf { it.isNotBlank() }?.toUri()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        resolver.takePersistableUriPermission(uri, ACCESS_FLAGS)
        current?.takeIf { it != uri }?.let { previous ->
            runCatching { resolver.releasePersistableUriPermission(previous, ACCESS_FLAGS) }
        }
        onValuesChange(values + (CsvProvider.KEY_FILE to uri.toString()))
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = { picker.launch(CsvProvider.DEFAULT_FILE_NAME) }) {
            Text(stringResource(if (current == null) R.string.csv_choose_file else R.string.csv_change_file))
        }
        MutedText(current?.lastPathSegment ?: stringResource(R.string.csv_no_file))
    }
}

private val ACCESS_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
