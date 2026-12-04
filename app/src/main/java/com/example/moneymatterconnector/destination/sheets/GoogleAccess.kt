package com.example.moneymatterconnector.destination.sheets

import android.content.Context
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.net.HttpStatusException
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Gives the Sheets destination a current access token. Tests replace it with a fake. */
interface GoogleAccess {
    /**
     * A token for this send, refreshed without showing any UI. Throws [HttpStatusException] when the user has to sign
     * in again, so the outbox reports the send as rejected with that hint.
     */
    suspend fun token(): String
}

/**
 * Google's AuthorizationClient, asking only for the `drive.file` scope. The client is matched to the app by package
 * name and signing certificate (the Android OAuth client in Google Cloud), so no client ID is passed here.
 */
class AuthorizationClientAccess(private val context: Context) : GoogleAccess {

    override suspend fun token(): String {
        val result = try {
            Identity.getAuthorizationClient(context).authorizeAwait(SheetsSignIn.request())
        } catch (e: ApiException) {
            throw HttpStatusException(context.getString(R.string.sheets_error_google_failed, e.statusCode))
        }
        if (result.hasResolution()) {
            throw HttpStatusException(context.getString(R.string.sheets_error_sign_in_again))
        }
        return result.accessToken
            ?: throw HttpStatusException(context.getString(R.string.sheets_error_sign_in_again))
    }
}

/** The scope and request shared by the silent refresh and the interactive sign-in. */
object SheetsSignIn {
    /** Only files the app creates or opens are visible to it. This is not a restricted scope. */
    const val DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"

    fun request(): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE)))
        .build()
}

/** [AuthorizationClient.authorize] as a suspending call. */
suspend fun AuthorizationClient.authorizeAwait(request: AuthorizationRequest): AuthorizationResult =
    suspendCancellableCoroutine { continuation ->
        authorize(request)
            .addOnSuccessListener { continuation.resume(it) }
            .addOnFailureListener { continuation.resumeWithException(it) }
    }
