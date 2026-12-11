package com.watchwatcher.app.data.backup

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

/** The next step of signing in: either access to Drive, or a Google screen the user has to go through. */
sealed interface SignInStep {
    data class Granted(val token: String) : SignInStep
    data class NeedsUser(val intent: PendingIntent) : SignInStep
}

/** Something Google sign-in told us, in words a user can act on. Null message: the user backed out. */
class GoogleSignInException(message: String?, cause: Throwable? = null) : java.io.IOException(message, cause)

/** Access to the app's folder in the user's Google Drive. */
interface GoogleDriveAuth {
    /** Starts signing in; [email] picks the account when the user signed in before. */
    suspend fun begin(email: String? = null): SignInStep

    /** Reads the result of the Google screen started from [SignInStep.NeedsUser]. */
    fun finish(data: Intent?): String

    /** A token for [email] without showing anything, or null when the user has to sign in again. */
    suspend fun silentToken(email: String): String?

    /** Forgets a token Drive refused, so the next request gets a fresh one. */
    suspend fun invalidate(token: String)

    suspend fun signOut(email: String)
}

/** [GoogleDriveAuth] through Google Play services, asking only for the app's own Drive folder. */
class PlayServicesDriveAuth(private val context: Context) : GoogleDriveAuth {
    private val client get() = Identity.getAuthorizationClient(context)
    private val scopes = listOf(Scope(DriveBackupStore.SCOPE))

    override suspend fun begin(email: String?): SignInStep {
        checkPlayServices()
        val result = authorize(email)
        val intent = result.pendingIntent
        return if (result.hasResolution() && intent != null) SignInStep.NeedsUser(intent) else SignInStep.Granted(result.token())
    }

    override fun finish(data: Intent?): String {
        val result = try {
            client.getAuthorizationResultFromIntent(data)
        } catch (e: ApiException) {
            throw GoogleSignInException(messageFor(e.statusCode), e)
        }
        return result.token()
    }

    override suspend fun silentToken(email: String): String? {
        val result = authorize(email)
        return if (result.hasResolution()) null else result.accessToken
    }

    override suspend fun invalidate(token: String) {
        runCatching { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }

    override suspend fun signOut(email: String) {
        runCatching {
            client.revokeAccess(RevokeAccessRequest.builder().setAccount(Account(email, ACCOUNT_TYPE)).setScopes(scopes).build()).await()
        }
    }

    private suspend fun authorize(email: String?): AuthorizationResult {
        val request = AuthorizationRequest.builder().setRequestedScopes(scopes).apply {
            if (!email.isNullOrBlank()) setAccount(Account(email, ACCOUNT_TYPE))
        }.build()
        return try {
            client.authorize(request).await()
        } catch (e: ApiException) {
            throw GoogleSignInException(messageFor(e.statusCode), e)
        }
    }

    private fun AuthorizationResult.token(): String =
        accessToken ?: throw GoogleSignInException("Google didn't give Watch-Watcher access to Google Drive. Try again.")

    private fun checkPlayServices() {
        val status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        if (status != ConnectionResult.SUCCESS) {
            throw GoogleSignInException("Signing in with Google needs Google Play services, which isn't available on this device.")
        }
    }

    companion object {
        private const val ACCOUNT_TYPE = "com.google"

        fun messageFor(status: Int): String? = when (status) {
            CommonStatusCodes.CANCELED, 12501 -> null // the user closed the Google screen
            CommonStatusCodes.DEVELOPER_ERROR ->
                "Google sign-in isn't set up for this copy of Watch-Watcher yet. The app has to be registered with Google first: see \"Back up with Google\" in the README."
            // Google's catch-all. An app Google doesn't recognise is a common cause, so say where to look.
            CommonStatusCodes.INTERNAL_ERROR ->
                "Google couldn't sign you in (error 8). If Watch-Watcher isn't registered with Google yet, do that first: " +
                    "see \"Back up with Google\" in the README. If it is, check that the registration matches this copy of the app, " +
                    "update Google Play services, and try again."
            CommonStatusCodes.NETWORK_ERROR -> "Couldn't reach Google. Check your connection and try again."
            CommonStatusCodes.SIGN_IN_REQUIRED -> GoogleBackup.SIGN_IN_AGAIN
            else -> "Google sign-in didn't work (error $status). Try again."
        }
    }
}
