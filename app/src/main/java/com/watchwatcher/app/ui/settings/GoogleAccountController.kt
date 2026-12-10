package com.watchwatcher.app.ui.settings

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.watchwatcher.app.data.backup.BackupOutcome
import com.watchwatcher.app.data.backup.Connected
import com.watchwatcher.app.data.backup.GoogleBackup
import com.watchwatcher.app.data.backup.GoogleSignInException
import com.watchwatcher.app.data.backup.SignInStep
import com.watchwatcher.app.di.AppContainer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Signing in with Google and backing up, shared by the Profile and Settings screens.
 * Lives in a view model's [scope]; [message] shows a line to the user.
 */
class GoogleAccountController(
    private val c: AppContainer,
    private val scope: CoroutineScope,
    private val message: suspend (String) -> Unit,
) : GoogleAccountActions {

    /** True while signing in, backing up or restoring. */
    val busy = MutableStateFlow(false)
    /** Set after signing in when both the backup and this device have data: the user picks one. */
    val choice = MutableStateFlow<Connected.Choose?>(null)
    /** Google screens (account picker, consent) the UI has to show. */
    val signInRequests = MutableSharedFlow<PendingIntent>(extraBufferCapacity = 1)

    private fun google(block: suspend () -> Unit) = scope.launch {
        busy.value = true
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message(GoogleBackup.describe(e))
        } finally {
            busy.value = false
        }
    }

    override fun signIn() { google {
        val email = c.settings.current().googleEmail
        when (val step = c.googleAuth.begin(email.ifBlank { null })) {
            is SignInStep.Granted -> connect(step.token)
            is SignInStep.NeedsUser -> signInRequests.emit(step.intent)
        }
    } }

    fun onSignInResult(resultCode: Int, data: Intent?) = google {
        if (resultCode != Activity.RESULT_OK && data == null) return@google // the user closed the Google screen
        val token = try {
            c.googleAuth.finish(data)
        } catch (e: GoogleSignInException) {
            e.message?.let { message(it) }
            return@google
        }
        connect(token)
    }

    private suspend fun connect(token: String) {
        when (val result = c.googleBackup.connect(token)) {
            is Connected.BackedUp -> message("Signed in. Backed up ${result.counts.describe()}.")
            is Connected.Restored -> message("Restored ${result.counts.describe()} from your Google backup.")
            Connected.UpToDate -> message("Signed in. Your backup is up to date.")
            is Connected.Choose -> choice.value = result
        }
    }

    override fun backUpNow() { google {
        message(
            when (val outcome = c.googleBackup.backUp(force = true)) {
                BackupOutcome.Uploaded, BackupOutcome.Unchanged -> "Backed up to Google Drive"
                BackupOutcome.Conflict -> "Pick which copy to keep first"
                BackupOutcome.NotSignedIn -> "Sign in with Google first"
                is BackupOutcome.Failed -> outcome.message
            },
        )
    } }

    override fun restore() = keepBackup()

    override fun keepBackup() { google {
        choice.value = null
        val counts = c.googleBackup.keepBackup()
        message("Restored ${counts.describe()} from your Google backup.")
    } }

    override fun keepDevice() { google {
        choice.value = null
        val counts = c.googleBackup.keepDevice()
        message("Backed up ${counts.describe()}. Your Google backup now matches this device.")
    } }

    override fun signOut() { google {
        c.googleBackup.signOut()
        message("Signed out. Your backup stays in your Google account.")
    } }

    override fun dismissChoice() {
        choice.value = null
    }
}

/** Shows the Google screens [controller] asks for, and hands their result back to it. */
@Composable
fun GoogleSignInHost(controller: GoogleAccountController, onUnavailable: suspend () -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        controller.onSignInResult(r.resultCode, r.data)
    }
    LaunchedEffect(controller) {
        controller.signInRequests.collect { intent ->
            runCatching { launcher.launch(IntentSenderRequest.Builder(intent).build()) }.onFailure { onUnavailable() }
        }
    }
}
