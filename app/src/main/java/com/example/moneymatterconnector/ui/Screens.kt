package com.example.moneymatterconnector.ui

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.example.moneymatterconnector.net.Account
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.NotifStatus
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxType
import java.math.BigDecimal
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(vm: AppViewModel = viewModel()) {
    val context = LocalContext.current
    val recent by vm.recent.collectAsState(initial = emptyList())
    val queue by vm.queueCount.collectAsState(initial = 0)
    val pending by vm.pending.collectAsState(initial = emptyList())
    val listening = vm.listenerEnabled()

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("Home", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            StatusCard(
                title = if (listening) "Listening to notifications" else "Notification access is off",
                body = if (listening) "Enabled apps are being captured."
                else "Turn on access so the app can read notifications from your chosen apps.",
            ) {
                if (!listening) {
                    Button(onClick = { context.startActivity(vm.listenerSettingsIntent()) }) {
                        Text("Open access settings")
                    }
                }
            }
        }
        item {
            StatusCard(
                title = "$queue waiting to send",
                body = "${pending.size} waiting for your review",
            ) {}
        }
        item {
            val unrestricted = vm.batteryUnrestricted()
            StatusCard(
                title = if (unrestricted) "Battery use is unrestricted" else "Battery optimisation may stop listening",
                body = "Android can stop background apps. Unrestricted battery use keeps the listener alive.",
            ) {
                if (!unrestricted) {
                    OutlinedButton(onClick = { context.startActivity(vm.batteryIntent()) }) {
                        Text("Allow unrestricted battery")
                    }
                }
            }
        }
        item {
            StatusCard(
                title = "Last notification: ${formatTime(vm.settings.lastCapturedAt)}",
                body = "Listener last connected: ${formatTime(vm.settings.lastConnectedAt)}",
            ) {}
        }
        item { Text("Recent notifications", style = MaterialTheme.typography.titleMedium) }
        items(recent, key = { it.id }) { NotificationRow(it) }
    }
}

@Composable
private fun NotificationRow(n: CapturedNotification) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(n.appLabel, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                AssistChip(onClick = {}, label = { Text(statusLabel(n.status)) })
            }
            Text(n.title.ifBlank { "(no title)" }, style = MaterialTheme.typography.bodyMedium)
            Text(n.text, style = MaterialTheme.typography.bodySmall)
            n.note?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
        }
    }
}

private fun statusLabel(s: NotifStatus) = when (s) {
    NotifStatus.NEW -> "New"
    NotifStatus.IGNORED -> "Ignored"
    NotifStatus.UNCLASSIFIED -> "Needs attention"
    NotifStatus.DUPLICATE -> "Duplicate"
    NotifStatus.TRANSACTION -> "Transaction"
}

@Composable
private fun StatusCard(title: String, body: String, actions: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            actions()
        }
    }
}

@Composable
fun InboxScreen(vm: AppViewModel = viewModel()) {
    val pending by vm.pending.collectAsState(initial = emptyList())
    val queue by vm.queueCount.collectAsState(initial = 0)
    val outbox by vm.outbox.collectAsState(initial = emptyList())

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Inbox", style = MaterialTheme.typography.headlineMedium) }
        item {
            Text(
                "Expenses Claude found for the first time. Approve to send them and to trust similar ones next time.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (pending.isEmpty()) item { Text("Nothing to review.") }
        items(pending, key = { it.id }) { tx ->
            TransactionCard(tx) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.approve(tx) }) { Text("Approve") }
                    OutlinedButton(onClick = { vm.reject(tx) }) { Text("Reject") }
                }
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            Text("Send queue ($queue)", style = MaterialTheme.typography.titleMedium)
            if (queue > 0) {
                OutlinedButton(onClick = { vm.retryQueue() }) { Text("Retry now") }
            }
        }
        items(outbox, key = { it.transactionId }) { item ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Transaction #${item.transactionId}")
                    Text("Attempts: ${item.attempts}", style = MaterialTheme.typography.bodySmall)
                    item.lastError?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}

@Composable
private fun TransactionCard(tx: TransactionRecord, actions: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "${if (tx.type == TxType.INCOME) "+" else "-"}${formatMinor(tx.amountMinor)} ${tx.currency}",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(tx.merchant ?: "Unknown merchant", style = MaterialTheme.typography.bodyMedium)
            Text(
                listOfNotNull(
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(tx.occurredAt)),
                    tx.cardLast4?.let { "card ••$it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
            actions()
        }
    }
}

@Composable
fun AppsScreen(vm: AppViewModel = viewModel()) {
    val monitored by vm.apps.collectAsState(initial = emptyList())
    var installed by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { installed = vm.installedApps() }

    val selectedPkgs = monitored.filter { it.enabled }.map { it.packageName }.toSet()
    val selected = monitored.filter { it.enabled }.sortedBy { it.label.lowercase() }
    val accounts = vm.settings.accounts
    val defaultAccount = vm.settings.defaultAccountId
    val available = installed
        .filter { it.packageName !in selectedPkgs }
        .filter { it.label.contains(query, ignoreCase = true) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item { Text("Apps", style = MaterialTheme.typography.headlineMedium) }
        item {
            Text(
                "Turn on the apps whose notifications should be read. Only these are captured.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }
        if (selected.isNotEmpty()) {
            item { Text("Selected (${selected.size})", style = MaterialTheme.typography.titleMedium) }
            items(selected, key = { "sel-${it.packageName}" }) { m ->
                val app = InstalledApp(m.packageName, m.label)
                Column {
                    AppRow(app, checked = true) { vm.setAppEnabled(app, it) }
                    AccountPicker(
                        selectedId = m.accountId,
                        accounts = accounts,
                        defaultId = defaultAccount,
                        onSelect = { vm.setAppAccount(app, it) },
                    )
                }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text("Add apps", style = MaterialTheme.typography.titleMedium)
        }
        items(available, key = { "avail-${it.packageName}" }) { app ->
            AppRow(app, checked = false) { vm.setAppEnabled(app, it) }
        }
    }
}

@Composable
private fun AppRow(app: InstalledApp, checked: Boolean, onToggle: (Boolean) -> Unit) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(initialValue = null, app.packageName) {
        value = withContext(Dispatchers.IO) { loadIcon(context, app.packageName) }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val bitmap = icon
        if (bitmap != null) {
            Image(bitmap = bitmap, contentDescription = null, modifier = Modifier.size(40.dp))
        } else {
            Spacer(Modifier.size(40.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label)
            Text(app.packageName, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

private fun loadIcon(context: Context, pkg: String): ImageBitmap? = try {
    context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
} catch (e: PackageManager.NameNotFoundException) {
    null
}

@Composable
private fun AccountPicker(
    selectedId: String?,
    accounts: List<Account>,
    defaultId: String?,
    onSelect: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val defaultName = accounts.firstOrNull { it.id == defaultId }?.name ?: "not set"
    val currentName = accounts.firstOrNull { it.id == selectedId }?.name

    Box(Modifier.padding(start = 52.dp)) {
        if (accounts.isEmpty()) {
            Text(
                "Load accounts with Save & test in Settings",
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            TextButton(onClick = { open = true }) {
                Text(
                    if (currentName != null) "Account: $currentName"
                    else "Account: default ($defaultName)"
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text("Use default ($defaultName)") },
                    onClick = {
                        onSelect(null)
                        open = false
                    },
                )
                accounts.forEach { acc ->
                    DropdownMenuItem(
                        text = { Text(acc.name) },
                        onClick = {
                            onSelect(acc.id)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun RulesScreen(vm: AppViewModel = viewModel()) {
    val rules by vm.rules.collectAsState(initial = emptyList())
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("Rules", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Regular expressions that read notifications. Claude writes them for new formats; you can switch them off or delete them.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (rules.isEmpty()) item { Text("No rules yet.") }
        items(rules, key = { it.id }) { rule -> RuleCard(rule, vm) }
    }
}

@Composable
private fun RuleCard(rule: ParseRule, vm: AppViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${rule.packageName} · ${rule.type.name.lowercase()} · ${rule.source.name.lowercase()}" +
                        if (rule.trusted) " · trusted" else " · needs approval",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = rule.enabled, onCheckedChange = { vm.setRuleEnabled(rule, it) })
                IconButton(onClick = { vm.deleteRule(rule) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete rule")
                }
            }
            Text(rule.pattern, style = MaterialTheme.typography.bodySmall)
            Text("Matched ${rule.hitCount} times", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel = viewModel()) {
    val s = vm.settings
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var serverUrl by remember { mutableStateOf(s.serverUrl) }
    var email by remember { mutableStateOf(s.email) }
    var password by remember { mutableStateOf(s.password) }
    var claudeKey by remember { mutableStateOf(s.claudeKey) }
    var claudeModel by remember { mutableStateOf(s.claudeModel) }
    var currency by remember { mutableStateOf(s.defaultCurrency) }
    var dedup by remember { mutableStateOf(s.dedupMinutes.toString()) }
    var review by remember { mutableStateOf(s.reviewMode) }
    var defaultAccount by remember { mutableStateOf(s.defaultAccountId) }
    var message by remember { mutableStateOf("") }
    val accounts = s.accounts

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Settings", style = MaterialTheme.typography.headlineMedium) }
        item {
            Text("MoneyMatter server", style = MaterialTheme.typography.titleMedium)
            Text(
                "Use your computer's LAN or Tailscale address, e.g. http://100.x.y.z:8080. The phone cannot reach localhost.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item { OutlinedTextField(serverUrl, { serverUrl = it }, label = { Text("Server URL") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item {
            OutlinedTextField(
                password, { password = it }, label = { Text("Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {
                    saveServer(s, serverUrl, email, password)
                    scope.launch { message = vm.testConnection() }
                }) { Text("Save & test") }
                if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (accounts.isNotEmpty()) {
            item { Text("Default account", style = MaterialTheme.typography.titleSmall) }
            items(accounts, key = { it.id }) { acc ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            defaultAccount = acc.id
                            s.defaultAccountId = acc.id
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = defaultAccount == acc.id, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Text(acc.name, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)); Text("Claude", style = MaterialTheme.typography.titleMedium) }
        item {
            Text(
                "Used only for notifications that no rule matches yet. Stored encrypted on this phone.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            OutlinedTextField(
                claudeKey, { claudeKey = it }, label = { Text("Anthropic API key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
            )
        }
        item { OutlinedTextField(claudeModel, { claudeModel = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { Text("Behaviour", style = MaterialTheme.typography.titleMedium) }
        item { OutlinedTextField(currency, { currency = it }, label = { Text("Default currency") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item {
            OutlinedTextField(
                dedup, { dedup = it.filter(Char::isDigit) }, label = { Text("Duplicate window (minutes)") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Text("Review mode", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ReviewMode.entries.forEach { mode ->
                    FilterChip(
                        selected = review == mode,
                        onClick = { review = mode },
                        label = { Text(reviewLabel(mode)) },
                    )
                }
            }
        }
        item {
            Button(onClick = {
                s.claudeKey = claudeKey
                s.claudeModel = claudeModel
                s.defaultCurrency = currency
                s.dedupMinutes = dedup.toIntOrNull() ?: 5
                s.reviewMode = review
                message = "Saved"
            }) { Text("Save preferences") }
        }
        item {
            OutlinedButton(onClick = { context.startActivity(vm.listenerSettingsIntent()) }) {
                Text("Notification access settings")
            }
        }
    }
}

private fun saveServer(s: com.example.moneymatterconnector.data.Settings, url: String, email: String, password: String) {
    s.serverUrl = url
    s.email = email
    s.password = password
}

private fun formatTime(ms: Long): String =
    if (ms == 0L) "never" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

private fun reviewLabel(mode: ReviewMode) = when (mode) {
    ReviewMode.AUTO_TRUSTED -> "Auto for trusted"
    ReviewMode.ALWAYS_REVIEW -> "Always review"
    ReviewMode.ALWAYS_AUTO -> "Always auto"
}

private fun formatMinor(minor: Long): String =
    BigDecimal(minor).movePointLeft(2).setScale(2).toPlainString()
