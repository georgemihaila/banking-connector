package com.example.bankingconnector.ui.backup

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.bankingconnector.R
import com.example.bankingconnector.backup.BackupCrypto
import com.example.bankingconnector.backup.BackupFormat
import com.example.bankingconnector.backup.DriveBackup
import com.example.bankingconnector.ui.components.CardListItem
import com.example.bankingconnector.ui.components.ConfirmDialog
import com.example.bankingconnector.ui.components.MutedText
import com.example.bankingconnector.ui.components.PasswordField
import com.example.bankingconnector.ui.components.ResultText
import com.example.bankingconnector.ui.components.SectionTitle
import com.example.bankingconnector.ui.components.SubPageScaffold
import com.example.bankingconnector.ui.components.listContentPadding
import java.time.LocalDateTime
import java.util.Locale

/**
 * Backup and restore. The backup part saves a file or uploads to Google Drive, optionally encrypted with a password.
 * The restore part reads a file or a Drive backup, and replaces the data once the user has confirmed it.
 *
 * [restoreOnly] shows just the restore part, for a setup screen that offers "Restore from backup" on first launch.
 * [onRestored] runs after a restore completes and the user taps OK. Settings passes a function that restarts the app.
 */
@Composable
fun BackupScreen(
    onBack: () -> Unit,
    onRestored: () -> Unit,
    restoreOnly: Boolean = false,
    vm: BackupViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::saveToFile)
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::loadFile)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(vm::setDailyFolder)
    }
    // The Google consent screen runs as its own activity; its result comes back here and retries the Drive action.
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        vm.onConsentResult(result.data)
    }
    state.consent?.let { consent ->
        LaunchedEffect(consent) { consentLauncher.launch(IntentSenderRequest.Builder(consent.intentSender).build()) }
    }

    BackupContent(
        state = state,
        restoreOnly = restoreOnly,
        onBack = onBack,
        onIncludeHistory = vm::setIncludeHistory,
        onEncrypt = vm::setEncrypt,
        onPassword = vm::setPassword,
        onPasswordConfirm = vm::setPasswordConfirm,
        onToggleVisible = vm::togglePasswordVisible,
        onSaveToFile = {
            if (vm.checkOptions()) saveLauncher.launch(BackupFormat.defaultFileName(LocalDateTime.now()))
        },
        onRestoreFromFile = { openLauncher.launch(arrayOf("*/*")) },
        onDriveRefresh = vm::refreshDrive,
        onDriveUpload = vm::uploadToDrive,
        onDriveRestore = vm::restoreFromDrive,
        onDriveAskDelete = vm::askDelete,
        onDailyFile = vm::setDailyFile,
        onChooseFolder = { folderLauncher.launch(null) },
        onDailyDrive = vm::setDailyDrive,
        onDailyHistory = vm::setDailyIncludeHistory,
        onDailyPassword = vm::setDailyPassword,
        onDailyPasswordConfirm = vm::setDailyPasswordConfirm,
        onSaveDailyPassword = vm::saveDailyPassword,
        onStartChangeDailyPassword = vm::startChangeDailyPassword,
        onCancelChangeDailyPassword = vm::cancelChangeDailyPassword,
    )

    state.pendingRestore?.let { pending ->
        RestoreDialog(
            pending = pending,
            error = state.restoreError,
            onConfirm = vm::confirmRestore,
            onDismiss = vm::cancelRestore,
        )
    }
    state.deleteCandidate?.let { file ->
        ConfirmDialog(
            title = stringResource(R.string.backup_drive_delete_title),
            text = stringResource(R.string.backup_drive_delete_text, file.name),
            confirmLabel = stringResource(R.string.backup_drive_delete_confirm),
            onConfirm = vm::confirmDelete,
            onDismiss = vm::cancelDelete,
            destructive = true,
        )
    }
    if (state.restored) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.backup_restore_done_title)) },
            text = { Text(stringResource(R.string.backup_restore_done_text)) },
            confirmButton = { TextButton(onClick = onRestored) { Text(stringResource(R.string.backup_restore_done_ok)) } },
        )
    }
}

/** The page without its state. Every action is a callback, so the page can be shown in any state. */
@Composable
private fun BackupContent(
    state: BackupUiState,
    restoreOnly: Boolean,
    onBack: () -> Unit,
    onIncludeHistory: (Boolean) -> Unit,
    onEncrypt: (Boolean) -> Unit,
    onPassword: (String) -> Unit,
    onPasswordConfirm: (String) -> Unit,
    onToggleVisible: () -> Unit,
    onSaveToFile: () -> Unit,
    onRestoreFromFile: () -> Unit,
    onDriveRefresh: () -> Unit,
    onDriveUpload: () -> Unit,
    onDriveRestore: (DriveBackup) -> Unit,
    onDriveAskDelete: (DriveBackup) -> Unit,
    onDailyFile: (Boolean) -> Unit,
    onChooseFolder: () -> Unit,
    onDailyDrive: (Boolean) -> Unit,
    onDailyHistory: (Boolean) -> Unit,
    onDailyPassword: (String) -> Unit,
    onDailyPasswordConfirm: (String) -> Unit,
    onSaveDailyPassword: () -> Unit,
    onStartChangeDailyPassword: () -> Unit,
    onCancelChangeDailyPassword: () -> Unit,
) {
    val context = LocalContext.current
    val iterations = remember { String.format(Locale.US, "%,d", BackupCrypto.ITERATIONS) }
    SubPageScaffold(
        title = stringResource(if (restoreOnly) R.string.backup_restore_only_title else R.string.backup_title),
        onBack = onBack,
    ) { padding ->
        LazyColumn(
            contentPadding = listContentPadding(padding, extraBottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (restoreOnly) item { MutedText(stringResource(R.string.backup_restore_intro)) }
            state.message?.let { text -> item { ResultText(text, ok = !state.messageIsError) } }
            if (state.busy) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }

            if (!restoreOnly) {
                item { SectionTitle(stringResource(R.string.backup_section_daily)) }
                item {
                    ToggleRow(
                        title = stringResource(R.string.backup_daily_file),
                        hint = stringResource(R.string.backup_daily_file_hint),
                        checked = state.dailyFile,
                        onCheckedChange = onDailyFile,
                    )
                }
                item {
                    OutlinedButton(onClick = onChooseFolder, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.backup_daily_folder_choose))
                    }
                }
                if (state.driveConfigured) {
                    item {
                        ToggleRow(
                            title = stringResource(R.string.backup_daily_drive),
                            hint = stringResource(R.string.backup_daily_drive_hint),
                            checked = state.dailyDrive,
                            onCheckedChange = onDailyDrive,
                        )
                    }
                }
                item {
                    ToggleRow(
                        title = stringResource(R.string.backup_daily_history),
                        hint = null,
                        checked = state.dailyIncludeHistory,
                        onCheckedChange = onDailyHistory,
                    )
                }
                item { MutedText(stringResource(R.string.backup_daily_password_explain)) }
                // Once a password is saved, the fields stay hidden until the user asks to replace it.
                if (state.dailyPasswordSaved && !state.dailyPasswordEditing) {
                    item {
                        OutlinedButton(
                            onClick = onStartChangeDailyPassword,
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.backup_daily_password_change))
                        }
                    }
                } else {
                    item {
                        PasswordField(
                            value = state.dailyPassword,
                            onValueChange = onDailyPassword,
                            label = stringResource(R.string.backup_password),
                            visible = state.passwordVisible,
                            onToggleVisible = onToggleVisible,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        PasswordField(
                            value = state.dailyPasswordConfirm,
                            onValueChange = onDailyPasswordConfirm,
                            label = stringResource(R.string.backup_password_confirm),
                            visible = state.passwordVisible,
                            onToggleVisible = onToggleVisible,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        Button(onClick = onSaveDailyPassword, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.backup_daily_password_save))
                        }
                    }
                    if (state.dailyPasswordSaved) {
                        item {
                            TextButton(onClick = onCancelChangeDailyPassword, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }
                item {
                    MutedText(
                        if (state.dailyLastRun == 0L) {
                            stringResource(R.string.backup_daily_last_none)
                        } else {
                            stringResource(R.string.backup_daily_last, formatTime(context, state.dailyLastRun))
                        },
                    )
                }
                if (state.dailyLastError.isNotEmpty()) {
                    item { ResultText(stringResource(R.string.backup_daily_last_failed, state.dailyLastError), ok = false) }
                }

                item { SectionTitle(stringResource(R.string.backup_section_backup)) }
                item {
                    ToggleRow(
                        title = stringResource(R.string.backup_include_history),
                        hint = stringResource(R.string.backup_include_history_hint),
                        checked = state.includeHistory,
                        onCheckedChange = onIncludeHistory,
                    )
                }
                item {
                    ToggleRow(
                        title = stringResource(R.string.backup_encrypt),
                        hint = null,
                        checked = state.encrypt,
                        onCheckedChange = onEncrypt,
                    )
                }
                if (state.encrypt) {
                    item { MutedText(stringResource(R.string.backup_encrypt_explain, iterations)) }
                    item {
                        PasswordField(
                            value = state.password,
                            onValueChange = onPassword,
                            label = stringResource(R.string.backup_password),
                            visible = state.passwordVisible,
                            onToggleVisible = onToggleVisible,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        PasswordField(
                            value = state.passwordConfirm,
                            onValueChange = onPasswordConfirm,
                            label = stringResource(R.string.backup_password_confirm),
                            visible = state.passwordVisible,
                            onToggleVisible = onToggleVisible,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    item { ResultText(stringResource(R.string.backup_plain_warning), ok = false) }
                }
                item {
                    Button(onClick = onSaveToFile, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.backup_save_file))
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.backup_section_drive)) }
            if (!state.driveConfigured) {
                item { MutedText(stringResource(R.string.sheets_not_configured)) }
            } else {
                if (!restoreOnly) item { MutedText(stringResource(R.string.backup_drive_hint)) }
                if (!restoreOnly) item {
                    Button(onClick = onDriveUpload, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.backup_drive_upload))
                    }
                }
                item {
                    OutlinedButton(onClick = onDriveRefresh, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.backup_drive_refresh))
                    }
                }
                state.driveFiles?.let { files ->
                    if (files.isEmpty()) {
                        item { MutedText(stringResource(R.string.backup_drive_empty)) }
                    } else {
                        items(files, key = { it.id }) { file ->
                            DriveBackupRow(
                                file = file,
                                enabled = !state.busy,
                                onRestore = { onDriveRestore(file) },
                                onDelete = { onDriveAskDelete(file) },
                            )
                        }
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.backup_section_restore)) }
            item {
                OutlinedButton(onClick = onRestoreFromFile, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.backup_restore_file))
                }
            }
        }
    }
}

/** A switch with a title and an optional explanation under it. */
@Composable
private fun ToggleRow(title: String, hint: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            hint?.let { MutedText(it, style = MaterialTheme.typography.bodySmall) }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** One Drive backup: when it was made and its size, the restore action and a delete button. */
@Composable
private fun DriveBackupRow(file: DriveBackup, enabled: Boolean, onRestore: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    CardListItem(
        headline = { Text(madeText(context, file)) },
        supporting = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onRestore, enabled = enabled) { Text(stringResource(R.string.backup_restore_confirm)) }
                IconButton(onClick = onDelete, enabled = enabled) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                }
            }
        },
    )
}

/**
 * The confirmation before a restore. It names what is replaced, says whether the file has history, and asks for the
 * password when the file is encrypted.
 */
@Composable
private fun RestoreDialog(
    pending: PendingRestore,
    error: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_restore_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pending.createdAt?.let { made ->
                    MutedText(stringResource(R.string.backup_restore_made, formatTime(context, made)))
                }
                Text(stringResource(R.string.backup_restore_warning))
                pending.includesHistory?.let { hasHistory ->
                    MutedText(
                        stringResource(
                            if (hasHistory) R.string.backup_restore_history_yes else R.string.backup_restore_history_no,
                        ),
                    )
                }
                if (pending.encrypted) {
                    MutedText(stringResource(R.string.backup_restore_password_prompt))
                    PasswordField(
                        value = password,
                        onValueChange = { password = it },
                        label = stringResource(R.string.backup_password),
                        visible = visible,
                        onToggleVisible = { visible = !visible },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let { ResultText(it, ok = false) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = !pending.encrypted || password.isNotEmpty(),
            ) {
                Text(stringResource(R.string.backup_restore_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private fun madeText(context: Context, file: DriveBackup): String {
    val made = file.createdAt?.let { formatTime(context, it.toEpochMilli()) } ?: file.name
    val size = Formatter.formatShortFileSize(context, file.sizeBytes)
    return context.getString(R.string.backup_drive_created, made, size)
}

private fun formatTime(context: Context, millis: Long): String = DateUtils.formatDateTime(
    context,
    millis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)
