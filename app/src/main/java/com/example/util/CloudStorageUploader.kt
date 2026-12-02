package com.example.util

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.MovieOrientation
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.UploadTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Handles permanent, resumable uploads to Firebase Cloud Storage (`gen-lang-client-0423450063.firebasestorage.app`).
 * Uses UploadTask session URIs for pause/resume and chunk recovery without any temporary 3P file host fallbacks.
 */
object CloudStorageUploader {

    data class LocalCopyResult(
        val localFilePath: String,
        val fileName: String,
        val fileSizeBytes: Long
    )

    data class UploadResult(
        val publicCloudUrl: String,
        val storagePath: String,
        val localFilePath: String,
        val fileName: String,
        val fileSizeBytes: Long,
        val storageProvider: String = "firebase_storage"
    )

    fun getFileNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = "media_${System.currentTimeMillis()}.mp4"
        var size = 0L
        try {
            if (uri.scheme == "file" && uri.path != null) {
                val f = File(uri.path!!)
                return Pair(f.name, f.length())
            }
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) name = cursor.getString(nameIndex) ?: name
                    if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
                }
            }
        } catch (_: Exception) { }
        return Pair(name, size)
    }

    suspend fun copyUriToPrivateTempFile(
        context: Context,
        uri: Uri,
        subFolder: String,
        defaultExt: String
    ): Result<LocalCopyResult> = withContext(Dispatchers.IO) {
        try {
            val (fileName, fileLength) = getFileNameAndSize(context, uri)
            val extension = fileName.substringAfterLast(".", defaultExt)
                .lowercase()
                .replace(Regex("[^a-z0-9]"), "")
                .ifBlank { defaultExt }

            val targetDir = File(context.filesDir, subFolder)
            if (!targetDir.exists()) targetDir.mkdirs()
            val localFile = File(
                targetDir,
                "kp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$extension"
            )

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(localFile).use { output ->
                    input.copyTo(output, bufferSize = 65536)
                    output.flush()
                }
            } ?: return@withContext Result.failure(
                IllegalStateException("Tidak dapat membaca file dari penyimpanan perangkat.")
            )

            val actualLength = if (localFile.length() > 0L) localFile.length() else fileLength
            Result.success(
                LocalCopyResult(
                    localFilePath = localFile.absolutePath,
                    fileName = fileName,
                    fileSizeBytes = actualLength
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Resumable Firebase Cloud Storage upload for MP4 video / trailer files.
     * Supports pause, resume from session URI, and automatic chunk recovery.
     */
    suspend fun uploadResumableVideoFile(
        localFile: File,
        storagePath: String,
        mimeType: String = "video/mp4",
        resumeSessionUri: String? = null,
        onTaskCreated: (UploadTask) -> Unit = {},
        onSessionUri: (String) -> Unit = {},
        onProgress: (percent: Int, bytesWritten: Long, totalBytes: Long) -> Unit
    ): Result<UploadResult> = withContext(Dispatchers.IO) {
        if (!localFile.exists() || localFile.length() <= 0L) {
            return@withContext Result.failure(
                IllegalStateException("File video lokal tidak ditemukan atau kosong.")
            )
        }
        try {
            val storage = FirebaseStorage.getInstance()
            storage.maxUploadRetryTimeMillis = 120_000L
            storage.maxOperationRetryTimeMillis = 60_000L

            val ref = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType(mimeType.ifBlank { "video/mp4" })
                .setCacheControl("public,max-age=31536000")
                .build()

            val sessionUriObj = resumeSessionUri?.takeIf { it.startsWith("http") }?.let { Uri.parse(it) }
            val task = if (sessionUriObj != null) {
                ref.putFile(Uri.fromFile(localFile), metadata, sessionUriObj)
            } else {
                ref.putFile(Uri.fromFile(localFile), metadata)
            }
            onTaskCreated(task)

            var lastEmittedSession = resumeSessionUri.orEmpty()
            task.addOnProgressListener { snap ->
                val sessionStr = snap.uploadSessionUri?.toString().orEmpty()
                if (sessionStr.isNotBlank() && sessionStr != lastEmittedSession) {
                    lastEmittedSession = sessionStr
                    onSessionUri(sessionStr)
                }
                val total = snap.totalByteCount.coerceAtLeast(localFile.length()).coerceAtLeast(1L)
                val transferred = snap.bytesTransferred.coerceAtLeast(0L)
                val pct = ((transferred * 100L) / total).toInt().coerceIn(0, 99)
                onProgress(pct, transferred, total)
            }

            task.addOnPausedListener { snap ->
                val sessionStr = snap.uploadSessionUri?.toString().orEmpty()
                if (sessionStr.isNotBlank()) {
                    lastEmittedSession = sessionStr
                    onSessionUri(sessionStr)
                }
            }

            task.await()
            val downloadUrl = ref.downloadUrl.await().toString()
            if (!downloadUrl.startsWith("https://", ignoreCase = true)) {
                return@withContext Result.failure(
                    IllegalStateException("Firebase Storage tidak mengembalikan URL HTTPS yang valid.")
                )
            }
            val total = localFile.length()
            onProgress(100, total, total)
            Result.success(
                UploadResult(
                    publicCloudUrl = downloadUrl,
                    storagePath = storagePath,
                    localFilePath = localFile.absolutePath,
                    fileName = localFile.name,
                    fileSizeBytes = total,
                    storageProvider = "firebase_storage"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(diagnoseStorageError(e), e))
        }
    }

    /**
     * Uploads an image (poster, user avatar, or support screenshot) to Firebase Cloud Storage.
     * User-private folders (`avatars`, `support_screenshots`) are automatically scoped by UID.
     */
    suspend fun uploadImageWithPath(
        context: Context,
        imageUri: Uri,
        folder: String = "posters"
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val localCopy = copyUriToPrivateTempFile(context, imageUri, "upload_tmp/$folder", "jpg").getOrThrow()
            tempFile = File(localCopy.localFilePath)

            val uid = Firebase.auth.currentUser?.uid
            val resolvedFolder = when {
                folder.contains("/") -> folder.trim('/')
                (folder == "avatars" || folder == "support_screenshots") && !uid.isNullOrBlank() ->
                    "$folder/$uid"
                else -> folder
            }
            val cleanName = localCopy.fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            val storagePath = "$resolvedFolder/${System.currentTimeMillis()}_$cleanName"

            val storage = FirebaseStorage.getInstance()
            val ref = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .setCacheControl("public,max-age=31536000")
                .build()

            ref.putFile(Uri.fromFile(tempFile), metadata).await()
            val url = ref.downloadUrl.await().toString()
            Result.success(Pair(url, storagePath))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(diagnoseStorageError(e), e))
        } finally {
            runCatching { tempFile?.delete() }
        }
    }

    suspend fun uploadImage(
        context: Context,
        imageUri: Uri,
        folder: String = "posters"
    ): Result<String> = uploadImageWithPath(context, imageUri, folder).map { it.first }

    fun buildStoragePath(folder: String, fileName: String): String {
        val cleanName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            .ifBlank { "movie.mp4" }
        val base = cleanName.substringBeforeLast(".")
        return "$folder/${System.currentTimeMillis()}_${base}.mp4"
    }

    fun isRetryableNetworkFailure(throwable: Throwable?): Boolean {
        val root = generateSequence(throwable) { it.cause }.lastOrNull() ?: throwable
        if (root is StorageException) {
            return when (root.errorCode) {
                StorageException.ERROR_RETRY_LIMIT_EXCEEDED,
                StorageException.ERROR_UNKNOWN -> true
                else -> false
            }
        }
        val msg = throwable?.message?.lowercase().orEmpty()
        return msg.contains("network") ||
                msg.contains("timeout") ||
                msg.contains("unable to resolve host") ||
                msg.contains("connection") ||
                msg.contains("retry limit")
    }

    fun diagnoseStorageError(error: Throwable): String {
        val se = generateSequence(error) { it.cause }.filterIsInstance<StorageException>().firstOrNull()
        return when (se?.errorCode) {
            StorageException.ERROR_NOT_AUTHORIZED,
            StorageException.ERROR_NOT_AUTHENTICATED ->
                "Izin Firebase Storage ditolak. Pastikan login sebagai ADMIN KP PROJECT yang terverifikasi dan rules Firebase Storage sudah aktif."
            StorageException.ERROR_BUCKET_NOT_FOUND,
            StorageException.ERROR_PROJECT_NOT_FOUND ->
                "Bucket Firebase Storage belum diaktifkan di Firebase Console untuk proyek ini."
            StorageException.ERROR_QUOTA_EXCEEDED ->
                "Kuota penyimpanan Firebase Storage telah penuh."
            StorageException.ERROR_CANCELED ->
                "Upload dibatalkan atau dijeda."
            StorageException.ERROR_RETRY_LIMIT_EXCEEDED ->
                "Koneksi internet terputus cukup lama. Upload akan dilanjutkan otomatis saat koneksi kembali stabil."
            else ->
                error.localizedMessage ?: "Gagal mengunggah ke Firebase Cloud Storage. Periksa koneksi internet."
        }
    }

    fun detectVideoOrientation(context: Context, videoUri: Uri): String {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, videoUri)
            val widthStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val heightStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rotationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            val width = widthStr?.toIntOrNull() ?: 1920
            val height = heightStr?.toIntOrNull() ?: 1080
            val rotation = rotationStr?.toIntOrNull() ?: 0

            val isVertical = if (rotation == 90 || rotation == 270) {
                width > height
            } else {
                height > width
            }
            if (isVertical) MovieOrientation.PORTRAIT else MovieOrientation.LANDSCAPE
        } catch (_: Exception) {
            MovieOrientation.LANDSCAPE
        } finally {
            runCatching { retriever.release() }
        }
    }
}
