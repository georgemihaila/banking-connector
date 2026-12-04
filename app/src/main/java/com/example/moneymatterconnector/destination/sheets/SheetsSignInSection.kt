package com.example.moneymatterconnector.destination.sheets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.ui.components.MutedText
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Value of the placeholder that app/build.gradle.kts writes when GOOGLE_OAUTH_CLIENT_ID is not set. */
private const val OAUTH_UNSET = "GOOGLE_OAUTH_UNSET"

/**
 * Google sign-in and spreadsheet creation. Tapping the button asks for the drive.file scope. Then the app creates
 * the spreadsheet (once) and stores its id in the form; Save writes it to the settings. Signing in again only
 * refreshes the grant for the spreadsheet already stored.
 */
@Composable
internal fun SheetsSignInSection(values: Map<String, String>, onValuesChange: (Map<String, String>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestValues by rememberUpdatedState(values)
    val latestOnChange by rememberUpdatedState(onValuesChange)
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    // Strings are read here, in composition, and the flow below only uses these values.
    val configured = stringResource(R.string.google_oauth_client_id) != OAUTH_UNSET
    val signInAgain = stringResource(R.string.sheets_error_sign_in_again)
    val signedIn = stringResource(R.string.sheets_signed_in)
    val created = stringResource(R.string.sheets_created)
    val googleFailed = stringResource(R.string.sheets_error_google_failed)
    val hasSpreadsheet = !latestValues[GoogleSheetsProvider.KEY_SPREADSHEET].isNullOrBlank()

    // Creates the spreadsheet with the token of the sign-in, when there is no spreadsheet yet.
    suspend fun setUp(token: String?) {
        if (token == null) {
            message = signInAgain
            return
        }
        if (hasSpreadsheet) {
            message = signedIn
            return
        }
        val id = withContext(Dispatchers.IO) {
            SheetsApi().createSpreadsheet(token, GoogleSheetsDestination.TITLE, GoogleSheetsDestination.TAB)
        }
        latestOnChange(latestValues + (GoogleSheetsProvider.KEY_SPREADSHEET to id))
        message = created
    }

    fun errorText(e: Throwable): String = when (e) {
        is ApiException -> googleFailed.format(e.statusCode)
        else -> e.message ?: signInAgain
    }

    // Finishes the sign-in after the account chooser or consent screen, which runs as a separate activity.
    val signIn = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        scope.launch {
            message = runCatching {
                val authorization = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
                setUp(authorization.accessToken)
            }.exceptionOrNull()?.let(::errorText)
            busy = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MutedText(stringResource(R.string.sheets_hint_sign_in))
        Button(
            enabled = configured && !busy,
            onClick = {
                scope.launch {
                    busy = true
                    message = null
                    try {
                        val authorization = Identity.getAuthorizationClient(context).authorizeAwait(SheetsSignIn.request())
                        if (authorization.hasResolution()) {
                            // The user has to choose the account or accept the scope. The launcher above finishes the flow.
                            signIn.launch(IntentSenderRequest.Builder(authorization.pendingIntent!!.intentSender).build())
                            return@launch
                        }
                        setUp(authorization.accessToken)
                    } catch (e: Exception) {
                        message = errorText(e)
                    }
                    busy = false
                }
            },
        ) {
            Text(stringResource(if (hasSpreadsheet) R.string.sheets_sign_in_again else R.string.sheets_sign_in))
        }
        if (!configured) MutedText(stringResource(R.string.sheets_not_configured))
        message?.let { MutedText(it) }
    }
}
