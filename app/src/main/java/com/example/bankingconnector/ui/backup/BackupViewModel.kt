package com.example.bankingconnector.ui.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.R
import com.example.bankingconnector.data.Settings
import com.example.bankingconnector.backup.BackupException
import com.example.bankingconnector.backup.BackupFormat
import com.example.bankingconnector.backup.DailyBackups
import com.example.bankingconnector.backup.BackupManager
import com.example.bankingconnector.backup.DriveAuth
import com.example.bankingconnector.backup.DriveBackup
import com.example.bankingconnector.backup.DriveBackupApi
import com.example.bankingconnector.backup.ParsedBackup
import com.example.bankingconnector.net.HttpStatusException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDateTime
import javax.inject.Inject

/** A backup file that has been read and is waiting for the user to confirm the restore. */
class PendingRestore(
    val bytes: ByteArray,
    val encrypted: Boolean,
    /** Null for an encrypted file, whose contents are only known after the password is given. */
    val createdAt: Long?,
    val includesHistory: Boolean?,
)

/** Everything the backup screen shows. */
data class BackupUiState(
    val driveConfigured: Boolean = false,
    val includeHistory: Boolean = true,
    val encrypt: Boolean = true,
    val password: String = "",
    val passwordConfirm: String = "",
    val passwordVisible: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
    /** The Drive backups, newest first. Null until the list is loaded. */
    val driveFiles: List<DriveBackup>? = null,
    /** A Google screen the user must finish before a Drive action can run. */
    val consent: PendingIntent? = null,
    val pendingRestore: PendingRestore? = null,
    val restoreError: String? = null,
    /** Set after a restore. The screen then asks the user to continue, which calls its onRestored. */
    val restored: Boolean = false,
    val deleteCandidate: DriveBackup? = null,
    /** Daily backup: the file and Drive switches, the folder, and whether history is included. */
    val dailyFile: Boolean = false,
    val dailyDrive: Boolean = false,
    val dailyFolderChosen: Boolean = false,
    val dailyIncludeHistory: Boolean = true,
    /** True once a daily password is saved. The password itself is never shown again. */
    val dailyPasswordSaved: Boolean = false,
    val dailyPassword: String = "",
    val dailyPasswordConfirm: String = "",
    /** True while a saved daily password is being replaced. The fields show only then, or before one is saved. */
    val dailyPasswordEditing: Boolean = false,
    /** When the last daily backup ran (ms), 0 when none has run yet, and its error (empty when it worked). */
    val dailyLastRun: Long = 0L,
    val dailyLastError: String = "",
)

/**
 * Backup and restore. Files are read and written through the content resolver the screen gives it. Drive actions
 * get a token first; when Google needs the user to approve the scope, the action is kept and run again after the
 * consent screen returns.
 */
@HiltViewModel
class BackupViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val backups: BackupManager,
    private val drive: DriveBackupApi,
    private val driveAuth: DriveAuth,
    private val settings: Settings,
) : ViewModel() {

    private val _state = MutableStateFlow(
        BackupUiState(
            driveConfigured = driveAuth.configured,
            dailyFile = settings.dailyBackupFile,
            dailyDrive = settings.dailyBackupDrive,
            dailyFolderChosen = settings.dailyBackupFolder.isNotBlank(),
            dailyIncludeHistory = settings.dailyBackupIncludeHistory,
            dailyPasswordSaved = settings.dailyBackupPassword.isNotEmpty(),
            dailyLastRun = settings.dailyBackupLastRun,
            dailyLastError = settings.dailyBackupLastError,
        ),
    )
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    /** The Drive action waiting for the consent screen. */
    private var pendingDriveAction: (suspend (String) -> Unit)? = null

    fun setDailyFile(on: Boolean) {
        if (on && settings.dailyBackupFolder.isBlank()) return showError(context.getString(R.string.backup_daily_error_no_folder))
        if (on && !dailyPasswordReady()) return showError(context.getString(R.string.backup_daily_error_no_password))
        settings.dailyBackupFile = on
        _state.update { it.copy(dailyFile = on) }
        DailyBackups.apply(context, settings)
    }

    /**
     * Turns the Drive copy on or off. Turning it on asks Google for access now, while the user is here, so the
     * daily job can upload later without a screen.
     */
    fun setDailyDrive(on: Boolean) {
        if (on && !driveAuth.configured) return showError(context.getString(R.string.sheets_not_configured))
        if (on && !dailyPasswordReady()) return showError(context.getString(R.string.backup_daily_error_no_password))
        settings.dailyBackupDrive = on
        _state.update { it.copy(dailyDrive = on) }
        DailyBackups.apply(context, settings)
        if (on) withDrive { } // Only asks for access; the action itself has nothing to do.
    }

    fun setDailyIncludeHistory(value: Boolean) {
        settings.dailyBackupIncludeHistory = value
        _state.update { it.copy(dailyIncludeHistory = value) }
    }

    /** Keeps the folder the user picked, with permission to write to it after a restart. */
    fun setDailyFolder(uri: Uri) = background {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        settings.dailyBackupFolder = uri.toString()
        _state.update { it.copy(dailyFolderChosen = true) }
        showMessage(context.getString(R.string.backup_daily_folder_saved))
    }

    fun setDailyPassword(value: String) = _state.update { it.copy(dailyPassword = value) }
    fun setDailyPasswordConfirm(value: String) = _state.update { it.copy(dailyPasswordConfirm = value) }

    /** Saves the password the daily backups are encrypted with, after checking it twice. */
    fun saveDailyPassword() {
        val s = state.value
        val problem = when {
            s.dailyPassword.length < BackupFormat.MIN_PASSWORD -> R.string.backup_error_password_short
            s.dailyPassword != s.dailyPasswordConfirm -> R.string.backup_error_password_mismatch
            else -> null
        }
        if (problem != null) return showError(context.getString(problem))
        settings.dailyBackupPassword = s.dailyPassword
        _state.update {
            it.copy(dailyPassword = "", dailyPasswordConfirm = "", dailyPasswordSaved = true, dailyPasswordEditing = false)
        }
        DailyBackups.apply(context, settings)
        showMessage(context.getString(R.string.backup_daily_password_saved))
    }

    /** Opens the password fields to replace the saved daily password. */
    fun startChangeDailyPassword() = _state.update { it.copy(dailyPasswordEditing = true) }

    /** Closes the fields without changing the saved password. */
    fun cancelChangeDailyPassword() = _state.update {
        it.copy(dailyPasswordEditing = false, dailyPassword = "", dailyPasswordConfirm = "")
    }

    private fun dailyPasswordReady(): Boolean = settings.dailyBackupPassword.length >= BackupFormat.MIN_PASSWORD

    fun setIncludeHistory(value: Boolean) = _state.update { it.copy(includeHistory = value) }
    fun setEncrypt(value: Boolean) = _state.update { it.copy(encrypt = value) }
    fun setPassword(value: String) = _state.update { it.copy(password = value) }
    fun setPasswordConfirm(value: String) = _state.update { it.copy(passwordConfirm = value) }
    fun togglePasswordVisible() = _state.update { it.copy(passwordVisible = !it.passwordVisible) }

    /** Checks the password before a backup is made. Shows the problem and returns false when there is one. */
    fun checkOptions(): Boolean {
        val s = state.value
        if (!s.encrypt) return true
        val problem = when {
            s.password.length < MIN_PASSWORD -> R.string.backup_error_password_short
            s.password != s.passwordConfirm -> R.string.backup_error_password_mismatch
            else -> return true
        }
        showError(context.getString(problem))
        return false
    }

    /** Writes a backup to a file the user picked in the save dialog. */
    fun saveToFile(uri: Uri) = background {
        val bytes = backups.export(state.value.includeHistory, passwordForFile())
        val written = context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes); true } ?: false
        if (!written) throw IOException("The file could not be opened for writing")
        showMessage(context.getString(R.string.backup_saved_file))
    }

    /** Reads a backup from a file the user picked, and asks for confirmation before anything is replaced. */
    fun loadFile(uri: Uri) = background {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("The file could not be opened for reading")
        stageRestore(bytes)
    }

    fun cancelRestore() = _state.update { it.copy(pendingRestore = null, restoreError = null) }

    /** Restores the staged file. A wrong password keeps the dialog open with the error. */
    fun confirmRestore(password: String) {
        val pending = state.value.pendingRestore ?: return
        background {
            val failure = runCatching {
                backups.restore(pending.bytes, password.takeIf { pending.encrypted })
            }.exceptionOrNull()
            if (failure == null) {
                _state.update { it.copy(pendingRestore = null, restoreError = null, restored = true) }
            } else if (failure is BackupException && failure.reason == BackupException.Reason.WRONG_PASSWORD) {
                // The dialog stays open, so the password can be typed again.
                _state.update { it.copy(restoreError = errorText(failure)) }
            } else {
                _state.update { it.copy(pendingRestore = null, restoreError = null) }
                throw failure
            }
        }
    }

    /** Loads the Drive list. Asks for Google access first when needed. */
    fun refreshDrive() = withDrive { token -> refreshList(token) }

    /** Uploads a new backup made with the current options. */
    fun uploadToDrive() {
        if (!checkOptions()) return
        withDrive { token ->
            val bytes = backups.export(state.value.includeHistory, passwordForFile())
            drive.upload(token, BackupFormat.defaultFileName(LocalDateTime.now()), bytes)
            refreshList(token)
            showMessage(context.getString(R.string.backup_uploaded))
        }
    }

    /** Downloads a Drive backup and asks for confirmation before anything is replaced. */
    fun restoreFromDrive(file: DriveBackup) = withDrive { token ->
        stageRestore(drive.download(token, file.id))
    }

    fun askDelete(file: DriveBackup) = _state.update { it.copy(deleteCandidate = file) }
    fun cancelDelete() = _state.update { it.copy(deleteCandidate = null) }

    /** Deletes a Drive backup for good. The screen confirms first, see [askDelete]. */
    fun confirmDelete() {
        val file = state.value.deleteCandidate ?: return
        _state.update { it.copy(deleteCandidate = null) }
        withDrive { token ->
            drive.delete(token, file.id)
            refreshList(token)
        }
    }

    /** Runs the result of the Google consent screen. [data] is null when the user backed out of it. */
    fun onConsentResult(data: Intent?) {
        val action = pendingDriveAction
        pendingDriveAction = null
        _state.update { it.copy(consent = null) }
        if (action == null) return
        if (data == null) {
            showError(context.getString(R.string.backup_drive_cancelled))
            return
        }
        background {
            action(driveAuth.tokenFromConsent(data))
        }
    }

    /** Parses a file and stages it for the confirm dialog. Throws [BackupException] when it is not a usable backup. */
    private fun stageRestore(bytes: ByteArray) {
        val pending = when (val parsed = backups.parse(bytes)) {
            is ParsedBackup.Encrypted -> PendingRestore(bytes, encrypted = true, createdAt = null, includesHistory = null)
            is ParsedBackup.Plain -> PendingRestore(
                bytes = bytes,
                encrypted = false,
                createdAt = parsed.document.createdAt,
                includesHistory = parsed.document.contents.history != null,
            )
        }
        _state.update { it.copy(pendingRestore = pending, restoreError = null) }
    }

    private fun refreshList(token: String) {
        val files = drive.list(token)
        _state.update { it.copy(driveFiles = files) }
    }

    private fun withDrive(action: suspend (String) -> Unit) {
        if (!state.value.driveConfigured) return
        background {
            when (val outcome = driveAuth.authorize()) {
                is DriveAuth.Outcome.Token -> action(outcome.value)
                is DriveAuth.Outcome.NeedsConsent -> {
                    pendingDriveAction = action
                    _state.update { it.copy(consent = outcome.intent) }
                }
            }
        }
    }

    /** The password for the file, or null for a plain file. */
    private fun passwordForFile(): String? = state.value.password.takeIf { state.value.encrypt }

    /**
     * Runs one job at a time on an IO thread. A failure is shown as a message, except a cancelled coroutine, which
     * is passed on. Jobs started while one is running are dropped.
     */
    private fun background(block: suspend () -> Unit) {
        if (state.value.busy) return
        _state.update { it.copy(busy = true, message = null, messageIsError = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(errorText(e))
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    private fun showMessage(text: String) = _state.update { it.copy(message = text, messageIsError = false) }
    private fun showError(text: String) = _state.update { it.copy(message = text, messageIsError = true) }

    /** The text for a failure. Drive's own messages already name the service, so they are shown as they are. */
    private fun errorText(e: Throwable): String = when (e) {
        is BackupException -> context.getString(
            when (e.reason) {
                BackupException.Reason.NOT_A_BACKUP -> R.string.backup_error_not_backup
                BackupException.Reason.NEWER_VERSION -> R.string.backup_error_newer_version
                BackupException.Reason.DAMAGED -> R.string.backup_error_damaged
                BackupException.Reason.PASSWORD_REQUIRED -> R.string.backup_error_password_required
                BackupException.Reason.WRONG_PASSWORD -> R.string.backup_error_wrong_password
            },
        )
        is HttpStatusException -> e.message ?: context.getString(R.string.backup_error_io)
        is IOException -> context.getString(R.string.backup_error_io)
        else -> context.getString(R.string.backup_error_generic, e.message ?: e.javaClass.simpleName)
    }

    companion object {
        /** The shortest password accepted for an encrypted backup. */
        const val MIN_PASSWORD = BackupFormat.MIN_PASSWORD
    }
}
