package com.example.moneymatterconnector.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.destination.sheets.authorizeAwait
import com.example.moneymatterconnector.net.HttpStatusException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Google sign-in for the Drive backups. It uses the same Android OAuth client as Google Sheets (matched by package and
 * signing certificate), and asks for one scope: `drive.appdata`, which covers only the app's own folder.
 */
class DriveAuth @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** A token, or the Google screen the user has to finish before there is one. */
    sealed interface Outcome {
        data class Token(val value: String) : Outcome
        data class NeedsConsent(val intent: PendingIntent) : Outcome
    }

    /** True when the build has a Google OAuth client. Without one, the Drive section is shown as unavailable. */
    val configured: Boolean
        get() = context.getString(R.string.google_oauth_client_id) != OAUTH_UNSET

    /** A token without any screen when the scope was granted before. Otherwise the consent screen to show. */
    suspend fun authorize(): Outcome = outcomeOf(Identity.getAuthorizationClient(context).authorizeAwait(request()))

    /** The token from the consent screen the user just finished, using the result data of that screen. */
    suspend fun tokenFromConsent(data: Intent?): String {
        val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        return when (val outcome = outcomeOf(result)) {
            is Outcome.Token -> outcome.value
            is Outcome.NeedsConsent -> throw HttpStatusException(context.getString(R.string.backup_drive_sign_in_again))
        }
    }

    private fun outcomeOf(result: AuthorizationResult): Outcome {
        val pending = result.pendingIntent
        if (result.hasResolution() && pending != null) return Outcome.NeedsConsent(pending)
        val token = result.accessToken ?: throw HttpStatusException(context.getString(R.string.backup_drive_sign_in_again))
        return Outcome.Token(token)
    }

    companion object {
        /** Value of the placeholder that app/build.gradle.kts writes when GOOGLE_OAUTH_CLIENT_ID is not set. */
        private const val OAUTH_UNSET = "GOOGLE_OAUTH_UNSET"

        /**
         * Gives access only to the app's own hidden folder in the user's Drive, not to the rest of the Drive. The folder
         * is not shown in the Drive app and other apps cannot open it. Chosen over drive.file, which would put the
         * backup in the user's visible files. See docs/backup.md.
         */
        const val DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"

        private fun request(): AuthorizationRequest = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_APPDATA)))
            .build()
    }
}
