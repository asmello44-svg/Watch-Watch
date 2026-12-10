package com.watchwatcher.app.data.backup

import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.net.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** A Drive request that failed; [reason] is Drive's own code, such as `accessNotConfigured`. */
class DriveException(val code: Int, val reason: String?, message: String) : IOException(message)

/**
 * Keeps one backup file in the app's own hidden folder in the user's Google Drive ("appDataFolder").
 * Only Watch-Watcher can see that folder; it doesn't show among the user's files and counts toward their storage.
 */
class DriveBackupStore(private val http: Http) {

    data class RemoteBackup(val id: String, val modifiedTime: String, val size: Long?)

    data class DriveUser(val email: String, val name: String)

    suspend fun user(token: String): DriveUser {
        val about = Http.json.decodeFromString(About.serializer(), call(token, Request.Builder().url("$API/about?fields=user(displayName,emailAddress)")))
        val email = about.user?.emailAddress ?: throw DriveException(200, null, "Google didn't say which account this is")
        return DriveUser(email, about.user.displayName.orEmpty())
    }

    suspend fun find(token: String): RemoteBackup? {
        val url = "$API/files".toHttpUrl().newBuilder()
            .addQueryParameter("spaces", "appDataFolder")
            .addQueryParameter("q", "name = '$FILE_NAME' and trashed = false")
            .addQueryParameter("orderBy", "modifiedTime desc")
            .addQueryParameter("fields", "files(id,modifiedTime,size)")
            .build()
        val list = Http.json.decodeFromString(FileList.serializer(), call(token, Request.Builder().url(url)))
        return list.files.firstOrNull()?.toRemote()
    }

    suspend fun download(token: String, id: String): String =
        call(token, Request.Builder().url("$API/files/$id?alt=media"), maxBytes = MAX_BACKUP_BYTES)

    /** Writes [content] to the backup file, creating it the first time. */
    suspend fun upload(token: String, content: String, existingId: String?): RemoteBackup {
        val body = content.toRequestBody(JSON)
        val request = if (existingId == null) {
            val metadata = """{"name":"$FILE_NAME","parents":["appDataFolder"],"mimeType":"application/json"}"""
            val multipart = MultipartBody.Builder().setType("multipart/related".toMediaType())
                .addPart(metadata.toRequestBody(JSON))
                .addPart(body)
                .build()
            Request.Builder().url("$UPLOAD/files?uploadType=multipart&fields=$FIELDS").post(multipart)
        } else {
            Request.Builder().url("$UPLOAD/files/$existingId?uploadType=media&fields=$FIELDS").patch(body)
        }
        return Http.json.decodeFromString(DriveFile.serializer(), call(token, request)).toRemote()
    }

    private suspend fun call(token: String, builder: Request.Builder, maxBytes: Long = 1L shl 20): String = withContext(Dispatchers.IO) {
        val request = builder.header("Authorization", "Bearer $token").header("User-Agent", Http.APP_UA).build()
        http.client.newCall(request).await().use { response ->
            val text = response.body.source().let { it.request(maxBytes); it.buffer.readUtf8(minOf(it.buffer.size, maxBytes)) }
            if (!response.isSuccessful) {
                val error = runCatching { Http.json.decodeFromString(ErrorBody.serializer(), text).error }.getOrNull()
                throw DriveException(response.code, error?.errors?.firstOrNull()?.reason, error?.message ?: "Google Drive answered HTTP ${response.code}")
            }
            text
        }
    }

    @Serializable private data class About(val user: User? = null)
    @Serializable private data class User(val displayName: String? = null, val emailAddress: String? = null)
    @Serializable private data class FileList(val files: List<DriveFile> = emptyList())
    @Serializable private data class DriveFile(val id: String, val modifiedTime: String = "", val size: String? = null) {
        fun toRemote() = RemoteBackup(id, modifiedTime, size?.toLongOrNull())
    }
    @Serializable private data class ErrorBody(val error: ErrorDetail? = null)
    @Serializable private data class ErrorDetail(val code: Int = 0, val message: String? = null, val errors: List<ErrorReason> = emptyList())
    @Serializable private data class ErrorReason(val reason: String? = null)

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        const val FILE_NAME = "watch-watcher-backup.json"
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        private const val FIELDS = "id,modifiedTime,size"
        private const val MAX_BACKUP_BYTES = 50L shl 20
        private val JSON = "application/json; charset=UTF-8".toMediaType()
    }
}
