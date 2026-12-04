package com.example.moneymatterconnector.ui.destinations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.ui.components.CardListItem
import com.example.moneymatterconnector.ui.components.DestinationIcon
import com.example.moneymatterconnector.ui.components.MutedText
import com.example.moneymatterconnector.ui.components.SubPageScaffold
import com.example.moneymatterconnector.ui.components.listContentPadding
import com.example.moneymatterconnector.ui.components.rememberResumeKey

/**
 * Every destination, with whether it is set up. The radio button makes one active; tapping the row opens its
 * settings. Only a destination that is set up can be made active.
 */
@Composable
fun DestinationsScreen(
    vm: DestinationsViewModel = hiltViewModel(),
    onBack: () -> Unit,
    onOpen: (DestinationType) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val resume = rememberResumeKey()
    LaunchedEffect(resume) { vm.onResume() }

    SubPageScaffold(title = stringResource(R.string.settings_destination), onBack = onBack) { padding ->
        LazyColumn(
            contentPadding = listContentPadding(padding, extraBottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item { MutedText(stringResource(R.string.destinations_intro)) }
            items(state.rows, key = { it.type.name }) { row ->
                CardListItem(
                    leading = { DestinationIcon(row.type) },
                    headline = { Text(row.name) },
                    supporting = {
                        Text(
                            stringResource(
                                if (row.configured) R.string.destinations_configured else R.string.destinations_not_set_up,
                            ),
                        )
                    },
                    onClick = { onOpen(row.type) },
                    trailing = {
                        RadioButton(
                            selected = row.active,
                            enabled = row.configured,
                            onClick = { vm.setActive(row.type) },
                        )
                    },
                )
            }
        }
    }
}
