package com.example.moneymatterconnector.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.moneymatterconnector.net.Account
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.example.moneymatterconnector.R

/**
 * A read-only field that opens a dropdown of [options]. Each option is (id, label); a null id means "none".
 * The field shows the label of the option whose id is [selectedId], or "Choose" when nothing matches.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerField(
    label: String,
    selectedId: String?,
    options: List<Pair<String?, String>>,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val value = options.firstOrNull { it.first == selectedId }?.second.orEmpty()
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = { Text(stringResource(R.string.choose)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelect(id)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** The account choices for a picker. With [defaultLabel] the first entry is "use default", whose id is null. */
fun List<Account>.accountOptions(defaultLabel: String? = null): List<Pair<String?, String>> {
    val accounts: List<Pair<String?, String>> = map { it.id to it.name }
    return if (defaultLabel == null) accounts else listOf<Pair<String?, String>>(null to defaultLabel) + accounts
}

/** The name of the account with [id], or null when there is none. */
fun List<Account>.nameOf(id: String?): String? = firstOrNull { it.id == id }?.name
