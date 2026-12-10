package com.watchwatcher.app.data.backup

import com.watchwatcher.app.data.settings.SettingsRepository
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** What happened right after the user signed in. */
sealed interface Connected {
    /** There was no backup yet; this device's data is now backed up. */
    data class BackedUp(val counts: BackupCounts) : Connected

    /** This device had nothing of the user's yet, so the backup was restored. */
    data class Restored(val counts: BackupCounts) : Connected

    /** The backup and this device already hold the same data. */
    data object UpToDate : Connected

    /** Both have data and they differ: the user picks which to keep (see [GoogleBackup.keepBackup], [GoogleBackup.keepDevice]). */
    data class Choose(val backup: BackupCounts, val device: BackupCounts) : Connected
}

sealed interface BackupOutcome {
    data object Uploaded : BackupOutcome
    data object Unchanged : BackupOutcome
    data object NotSignedIn : BackupOutcome
    /** The backup changed on another device; nothing is overwritten until the user picks a copy. */
    data object Conflict : BackupOutcome
    data class Failed(val message: String, val retryable: Boolean) : BackupOutcome
}

/** The user has to sign in with Google again before backups can continue. */
class SignInAgainException : IOException(GoogleBackup.SIGN_IN_AGAIN)

/**
 * Backs up the app's data to the user's Google Drive and brings it back. One file holds everything; the device
 * that last wrote it is remembered, so a backup changed on another device is never silently overwritten.
 */
class GoogleBackup(
    private val snapshots: BackupSnapshots,
    private val store: DriveBackupStore,
    private val auth: GoogleDriveAuth,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Call with the token from signing in. Restores, backs up or asks, depending on what's where. */
    suspend fun connect(token: String): Connected = retryingOnExpiredToken(token) { t ->
        val previous = settings.current()
        val user = store.user(t)
        settings.setGoogleAccount(user.email, user.name)
        settings.setBackupError(null)
        val local = snapshots.export(now())
        val remote = store.find(t)
        if (remote == null) {
            upload(t, local, null)
            return@retryingOnExpiredToken Connected.BackedUp(local.counts)
        }
        val ownBackup = previous.googleEmail == user.email && !previous.backupConflict && remote.modifiedTime == previous.backupRemoteModified
        if (ownBackup) {
            // Signing in again to the same account: this device wrote the backup, so just bring it up to date.
            if (BackupSnapshots.fingerprint(local) == previous.backupHash) return@retryingOnExpiredToken Connected.UpToDate
            upload(t, local, remote.id)
            return@retryingOnExpiredToken Connected.BackedUp(local.counts)
        }
        val backup = BackupSnapshots.decode(store.download(t, remote.id))
        when {
            BackupSnapshots.fingerprint(backup) == BackupSnapshots.fingerprint(local) -> {
                settings.recordBackup(now(), BackupSnapshots.fingerprint(local), remote.modifiedTime)
                Connected.UpToDate
            }
            local.hasNoUserData -> {
                restore(backup, remote)
                Connected.Restored(backup.counts)
            }
            else -> {
                // Hold automatic backups until the user decides, so neither copy is lost.
                settings.setBackupConflict(true)
                Connected.Choose(backup = backup.counts, device = local.counts)
            }
        }
    }

    /** Replaces this device's data with the backup in Google Drive. */
    suspend fun keepBackup(): BackupCounts = withToken { t ->
        val remote = store.find(t) ?: throw IOException("There's no backup in your Google account yet.")
        val backup = BackupSnapshots.decode(store.download(t, remote.id))
        restore(backup, remote)
        backup.counts
    }

    /** Replaces the backup in Google Drive with this device's data. */
    suspend fun keepDevice(): BackupCounts = withToken { t ->
        val local = snapshots.export(now())
        upload(t, local, store.find(t)?.id)
        local.counts
    }

    /** Uploads this device's data if it changed since the last backup, or always when [force] is set. */
    suspend fun backUp(force: Boolean = false): BackupOutcome {
        val s = settings.current()
        if (s.googleEmail.isBlank()) return BackupOutcome.NotSignedIn
        if (s.backupConflict) return BackupOutcome.Conflict
        val local = snapshots.export(now())
        if (!force && BackupSnapshots.fingerprint(local) == s.backupHash) return BackupOutcome.Unchanged
        return try {
            withToken { t ->
                val remote = store.find(t)
                if (remote != null && remote.modifiedTime != s.backupRemoteModified) {
                    settings.setBackupConflict(true)
                    BackupOutcome.Conflict
                } else {
                    upload(t, local, remote?.id)
                    BackupOutcome.Uploaded
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = describe(e)
            settings.setBackupError(message)
            val retryable = e is IOException && e !is DriveException && e !is SignInAgainException && e !is GoogleSignInException
            BackupOutcome.Failed(message, retryable)
        }
    }

    /** Stops backing up on this device. The backup itself stays in the user's Google account. */
    suspend fun signOut() {
        val email = settings.current().googleEmail
        if (email.isNotBlank()) auth.signOut(email)
        settings.signOutGoogle()
    }

    private suspend fun upload(token: String, snapshot: BackupSnapshot, existingId: String?) {
        val saved = store.upload(token, BackupSnapshots.encode(snapshot), existingId)
        settings.recordBackup(now(), BackupSnapshots.fingerprint(snapshot), saved.modifiedTime)
    }

    private suspend fun restore(backup: BackupSnapshot, remote: DriveBackupStore.RemoteBackup) {
        snapshots.restore(backup)
        // Fingerprint what the device holds now: a restore leaves out gallery photo links, for example.
        settings.recordBackup(now(), BackupSnapshots.fingerprint(snapshots.export(now())), remote.modifiedTime)
    }

    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        val email = settings.current().googleEmail
        if (email.isBlank()) throw SignInAgainException()
        val token = auth.silentToken(email) ?: throw SignInAgainException()
        return retryingOnExpiredToken(token, email, block)
    }

    /** Drive refuses a token that expired since it was handed out: get a fresh one and try once more. */
    private suspend fun <T> retryingOnExpiredToken(token: String, email: String? = null, block: suspend (String) -> T): T =
        try {
            block(token)
        } catch (e: DriveException) {
            if (e.code != 401) throw e
            auth.invalidate(token)
            val account = email ?: settings.current().googleEmail
            val fresh = account.takeIf { it.isNotBlank() }?.let { auth.silentToken(it) } ?: throw SignInAgainException()
            block(fresh)
        }

    companion object {
        const val SIGN_IN_AGAIN = "Sign in with Google again to keep backing up."

        fun describe(e: Throwable): String = when {
            e is SignInAgainException -> e.message!!
            e is DriveException && e.reason in setOf("accessNotConfigured", "SERVICE_DISABLED") ->
                "The Google Drive API isn't turned on in Watch-Watcher's Google Cloud project. Turn it on there, then try again."
            e is DriveException && e.reason == "storageQuotaExceeded" -> "Your Google storage is full, so the backup couldn't be saved."
            e is DriveException && (e.code == 401 || e.reason == "insufficientPermissions") -> SIGN_IN_AGAIN
            e is DriveException -> "Google Drive refused the backup: ${e.message}"
            e is GoogleSignInException -> e.message ?: "Google sign-in didn't work."
            else -> "Couldn't reach Google Drive. Your data will be backed up when you're online."
        }
    }
}
