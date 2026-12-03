package com.example.moneymatterconnector.ui.settings

import com.example.moneymatterconnector.data.repository.SimulationResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue

import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.ui.AppViewModel
import com.example.moneymatterconnector.ui.components.AmountText
import com.example.moneymatterconnector.ui.components.PickerField
import com.example.moneymatterconnector.ui.components.StatusPill
import com.example.moneymatterconnector.ui.components.SubPageScaffold
import com.example.moneymatterconnector.ui.components.Tone
import com.example.moneymatterconnector.ui.components.notifStatusLabel
import com.example.moneymatterconnector.ui.components.notifStatusTone
import com.example.moneymatterconnector.ui.components.txStateLabel
import com.example.moneymatterconnector.ui.components.txTypeLabel
import com.example.moneymatterconnector.data.MonitoredApp
import kotlinx.coroutines.launch

/** Sends a typed notification through the same steps as a captured one. It creates real records. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimulateScreen(vm: AppViewModel = hiltViewModel(), onBack: () -> Unit) {
    val monitored by vm.apps.collectAsStateWithLifecycle(initialValue = emptyList())
    val enabledApps = monitored.filter { it.enabled }
    val scope = rememberCoroutineScope()
    var simPackage by remember { mutableStateOf<String?>(null) }
    var simTitle by remember { mutableStateOf("") }
    var simText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SimulationResult?>(null) }
    val simApp: MonitoredApp? = enabledApps.firstOrNull { it.packageName == simPackage }

    SubPageScaffold(title = stringResource(R.string.settings_simulate), onBack = onBack) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.simulate_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (enabledApps.isEmpty()) {
                Text(stringResource(R.string.simulate_no_app), style = MaterialTheme.typography.bodyLarge)
            } else {
                PickerField(
                    label = stringResource(R.string.simulate_app),
                    value = simApp?.label.orEmpty(),
                    options = enabledApps.map { it.packageName to it.label },
                    onSelect = { simPackage = it },
                )
            }
            OutlinedTextField(
                value = simTitle,
                onValueChange = { simTitle = it },
                label = { Text(stringResource(R.string.simulate_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = simText,
                onValueChange = { simText = it },
                label = { Text(stringResource(R.string.simulate_text)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = simApp != null && simText.isNotBlank() && !busy,
                onClick = {
                    val app = simApp ?: return@Button
                    busy = true
                    scope.launch {
                        result = vm.simulate(app, simTitle, simText)
                        busy = false
                    }
                },
            ) { Text(stringResource(if (busy) R.string.simulate_running else R.string.simulate_run)) }

            result?.let { r -> SimulationCard(r) }
        }
    }
}

@Composable
private fun SimulationCard(r: SimulationResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.simulate_result),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                val status = r.status
                StatusPill(
                    label = status?.let { notifStatusLabel(it) } ?: stringResource(R.string.simulate_error),
                    tone = status?.let { notifStatusTone(it) } ?: Tone.ERROR,
                )
            }
            r.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            r.transaction?.let { tx ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AmountText(tx.amountMinor, tx.currency, tx.type, modifier = Modifier.weight(1f))
                    Text(
                        "${txTypeLabel(tx.type)} · ${txStateLabel(tx.state)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
