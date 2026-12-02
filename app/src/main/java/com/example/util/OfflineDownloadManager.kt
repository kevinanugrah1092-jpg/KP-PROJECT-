package com.example.util

import android.content.Context
import com.example.model.DownloadProgressState
import com.example.model.DownloadStatus
import com.example.model.Movie
import com.example.model.OfflineDownloadItem
import com.example.model.TransferFormatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Manages per-user app-private offline downloads inside `context.filesDir/offline_vault/{uid}/`.
 * Supports HTTP Range pause/resume, fresh Firebase Storage URL resolution, speed tracking,
 * .nomedia protection, and strict isolation from public Gallery/Downloads folders.
 */
object OfflineDownloadManager {

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val pausedMovieIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledMovieIds = ConcurrentHashMap.newKeySet<String>()

    fun requestPause(movieId: String) {
        pausedMovieIds.add(movieId)
    }

    fun requestCancel(context: Context, userId: String, movieId: String) {
        cancelledMovieIds.add(movieId)
        pausedMovieIds.remove(movieId)
        val safeMovieId = movieId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        runCatching { File(userVaultDir(context, userId), "kp_offline_${safeMovieId}.part").delete() }
    }

    private fun ensureVaultNomedia(context: Context) {
        val rootVault = File(context.filesDir, "offline_vault")
        if (!rootVault.exists()) rootVault.mkdirs()
        val nomedia = File(rootVault, ".nomedia")
        if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
    }

    fun userVaultDir(context: Context, userId: String): File {
        ensureVaultNomedia(context)
        val safeUid = userId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "default" }
        val dir = File(context.filesDir, "offline_vault/$safeUid")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun indexFile(context: Context, userId: String): File =
        File(userVaultDir(context, userId), "downloads_index.json")

    fun loadDownloadsForUser(context: Context, userId: String): List<OfflineDownloadItem> {
        if (userId.isBlank()) return emptyList()
        val idxFile = indexFile(context, userId)
        if (!idxFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(idxFile.readText())
            val list = mutableListOf<OfflineDownloadItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val path = obj.optString("localVideoPath", "")
                val videoFile = File(path)
                if (path.isNotBlank() && videoFile.exists() && videoFile.length() > 0L) {
                    list.add(
                        OfflineDownloadItem(
                            movieId = obj.getString("movieId"),
                            userId = userId,
                            title = obj.getString("title"),
                            category = obj.optString("category", ""),
                            posterUrl = obj.optString("posterUrl", ""),
                            orientation = obj.optString("orientation", "landscape"),
                            localVideoPath = path,
                            fileSizeBytes = videoFile.length(),
                            downloadedAtMillis = obj.optLong("downloadedAtMillis", System.currentTimeMillis())
                        )
                    )
                }
            }
            list.sortedByDescending { it.downloadedAtMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveIndexForUser(context: Context, userId: String, items: List<OfflineDownloadItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("movieId", item.movieId)
                put("userId", item.userId)
                put("title", item.title)
                put("category", item.category)
                put("posterUrl", item.posterUrl)
                put("orientation", item.orientation)
                put("localVideoPath", item.localVideoPath)
                put("fileSizeBytes", item.fileSizeBytes)
                put("downloadedAtMillis", item.downloadedAtMillis)
            })
        }
        indexFile(context, userId).writeText(arr.toString())
    }

    suspend fun downloadMovieForOffline(
        context: Context,
        userId: String,
        movie: Movie,
        onProgress: (DownloadProgressState) -> Unit
    ): Result<OfflineDownloadItem> = withContext(Dispatchers.IO) {
        if (userId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Silakan masuk terlebih dahulu untuk mengunduh film."))
        }

        pausedMovieIds.remove(movie.id)
        cancelledMovieIds.remove(movie.id)

        val resolvedUrl = VideoUrlHelper.resolvePlayableStreamUrl(
            rawUrl = if (movie.videoUrl.isNotBlank()) movie.videoUrl else movie.backupVideoUrl,
            storagePath = movie.storagePath
        )

        if (!resolvedUrl.startsWith("http", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalStateException("URL sumber video tidak valid atau belum tersedia di Cloud Storage.")
            )
        }

        val safeMovieId = movie.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val destFile = File(userVaultDir(context, userId), "kp_offline_${safeMovieId}.dat")
        val tempFile = File(userVaultDir(context, userId), "kp_offline_${safeMovieId}.part")

        try {
            val existingPartialBytes = if (tempFile.exists()) tempFile.length().coerceAtLeast(0L) else 0L
            val requestBuilder = Request.Builder()
                .url(resolvedUrl)
                .header("User-Agent", "KP-Project-Movie/1.0")

            if (existingPartialBytes > 0L) {
                requestBuilder.header("Range", "bytes=$existingPartialBytes-")
            }

            downloadClient.newCall(requestBuilder.build()).execute().use { response ->
                val contentType = response.header("Content-Type")
                if (!VideoUrlHelper.isValidVideoHttpResponse(response.code, contentType)) {
                    val reason = when (response.code) {
                        404 -> "File video tidak ditemukan di server (HTTP 404). Kemungkinan film perlu diunggah ulang oleh Admin."
                        403 -> "Akses video ditolak server (HTTP 403). Periksa autentikasi akun Anda."
                        416 -> {
                            // Partial file might exceed server file size; reset cleanly and prompt retry
                            tempFile.delete()
                            "Ukuran file sementara tidak cocok (HTTP 416). Silakan ketuk Download lagi."
                        }
                        else -> "Server mengembalikan respon tidak valid (HTTP ${response.code})."
                    }
                    return@withContext Result.failure(IllegalStateException(reason))
                }

                val body = response.body ?: return@withContext Result.failure(
                    IllegalStateException("Respon server kosong saat mengunduh video.")
                )

                val isPartialAppend = response.code == 206 && existingPartialBytes > 0L
                if (!isPartialAppend && tempFile.exists()) {
                    tempFile.delete()
                }
                val baseOffset = if (isPartialAppend) existingPartialBytes else 0L
                val bodyLength = body.contentLength()
                val totalLength = when {
                    bodyLength > 0L -> baseOffset + bodyLength
                    movie.fileSizeBytes > 0L -> movie.fileSizeBytes
                    else -> -1L
                }

                var downloadedTotal = baseOffset
                var lastSampleTime = System.currentTimeMillis()
                var lastSampleBytes = downloadedTotal
                var smoothedSpeed = 0L

                onProgress(
                    DownloadProgressState(
                        movieId = movie.id,
                        percent = if (totalLength > 0L) ((downloadedTotal * 100L) / totalLength).toInt().coerceIn(0, 99) else 0,
                        downloadedBytes = downloadedTotal,
                        totalBytes = totalLength.coerceAtLeast(0L),
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.DOWNLOADING
                    )
                )

                body.byteStream().use { input ->
                    FileOutputStream(tempFile, isPartialAppend).use { output ->
                        val buffer = ByteArray(65536)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            if (cancelledMovieIds.remove(movie.id)) {
                                output.flush()
                                tempFile.delete()
                                onProgress(
                                    DownloadProgressState(
                                        movieId = movie.id,
                                        status = DownloadStatus.CANCELLED
                                    )
                                )
                                return@withContext Result.failure(DownloadCancelledException())
                            }
                            if (pausedMovieIds.remove(movie.id)) {
                                output.flush()
                                val pctPaused = if (totalLength > 0L) {
                                    ((downloadedTotal * 100L) / totalLength).toInt().coerceIn(0, 99)
                                } else 0
                                onProgress(
                                    DownloadProgressState(
                                        movieId = movie.id,
                                        percent = pctPaused,
                                        downloadedBytes = downloadedTotal,
                                        totalBytes = totalLength.coerceAtLeast(0L),
                                        speedBytesPerSec = 0L,
                                        status = DownloadStatus.PAUSED
                                    )
                                )
                                return@withContext Result.failure(DownloadPausedException(pctPaused))
                            }

                            output.write(buffer, 0, read)
                            downloadedTotal += read

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastSampleTime
                            if (elapsed >= 500L) {
                                val delta = (downloadedTotal - lastSampleBytes).coerceAtLeast(0L)
                                smoothedSpeed = UploadStateCalculator.smoothSpeedBytesPerSec(smoothedSpeed, delta, elapsed)
                                lastSampleTime = now
                                lastSampleBytes = downloadedTotal

                                val pct = if (totalLength > 0L) {
                                    ((downloadedTotal * 100L) / totalLength).toInt().coerceIn(0, 99)
                                } else 0
                                onProgress(
                                    DownloadProgressState(
                                        movieId = movie.id,
                                        percent = pct,
                                        downloadedBytes = downloadedTotal,
                                        totalBytes = totalLength.coerceAtLeast(0L),
                                        speedBytesPerSec = smoothedSpeed,
                                        status = DownloadStatus.DOWNLOADING
                                    )
                                )
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!tempFile.exists() || tempFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("File unduhan kosong atau rusak."))
            }

            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }

            val finalSize = destFile.length()
            onProgress(
                DownloadProgressState(
                    movieId = movie.id,
                    percent = 100,
                    downloadedBytes = finalSize,
                    totalBytes = finalSize,
                    speedBytesPerSec = 0L,
                    status = DownloadStatus.COMPLETED
                )
            )

            val newItem = OfflineDownloadItem(
                movieId = movie.id,
                userId = userId,
                title = movie.title,
                category = movie.category,
                posterUrl = movie.posterUrl,
                orientation = movie.orientation,
                localVideoPath = destFile.absolutePath,
                fileSizeBytes = finalSize,
                downloadedAtMillis = System.currentTimeMillis()
            )
            val currentList = loadDownloadsForUser(context, userId)
                .filterNot { it.movieId == movie.id }
                .toMutableList()
            currentList.add(0, newItem)
            saveIndexForUser(context, userId, currentList)

            AppNotificationHelper.showTransferNotification(
                context = context,
                title = "Unduhan Offline Selesai",
                message = "'${movie.title}' (${TransferFormatters.formatBytes(finalSize)}) siap ditonton offline.",
                movieId = movie.id
            )
            Result.success(newItem)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppNotificationHelper.showTransferNotification(
                context = context,
                title = "Unduhan Gagal",
                message = "Gagal mengunduh '${movie.title}': ${e.localizedMessage ?: "Periksa koneksi."}",
                movieId = movie.id
            )
            Result.failure(e)
        }
    }

    fun deleteOfflineDownload(context: Context, userId: String, movieId: String): List<OfflineDownloadItem> {
        val current = loadDownloadsForUser(context, userId)
        current.firstOrNull { it.movieId == movieId }?.let { item ->
            runCatching { File(item.localVideoPath).delete() }
        }
        val safeMovieId = movieId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        runCatching { File(userVaultDir(context, userId), "kp_offline_${safeMovieId}.part").delete() }

        val remaining = current.filterNot { it.movieId == movieId }
        saveIndexForUser(context, userId, remaining)
        return remaining
    }

    fun getOfflineFileForMovie(context: Context, userId: String, movieId: String): File? {
        val item = loadDownloadsForUser(context, userId).firstOrNull { it.movieId == movieId } ?: return null
        val file = File(item.localVideoPath)
        return if (file.exists() && file.length() > 0L) file else null
    }
}

class DownloadPausedException(val percent: Int) : Exception("Unduhan dijeda ($percent%).")
class DownloadCancelledException : Exception("Unduhan dibatalkan.")
