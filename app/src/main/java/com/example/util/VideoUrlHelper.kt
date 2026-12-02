package com.example.util

import android.net.Uri
import androidx.media3.common.MimeTypes
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object VideoUrlHelper {

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun isYouTubeUrl(url: String): Boolean {
        val lower = url.lowercase().trim()
        return lower.contains("youtube.com/watch") ||
                lower.contains("youtu.be/") ||
                lower.contains("youtube.com/embed/") ||
                lower.contains("youtube.com/shorts/")
    }

    fun extractYouTubeVideoId(url: String): String? {
        val trimmed = url.trim()
        return try {
            if (trimmed.contains("youtu.be/")) {
                val after = trimmed.substringAfter("youtu.be/")
                after.substringBefore("?").substringBefore("&")
            } else if (trimmed.contains("youtube.com/watch")) {
                val uri = Uri.parse(trimmed)
                uri.getQueryParameter("v")
            } else if (trimmed.contains("youtube.com/embed/")) {
                val after = trimmed.substringAfter("youtube.com/embed/")
                after.substringBefore("?").substringBefore("&")
            } else if (trimmed.contains("youtube.com/shorts/")) {
                val after = trimmed.substringAfter("youtube.com/shorts/")
                after.substringBefore("?").substringBefore("&")
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun getYouTubeEmbedUrl(url: String): String {
        val videoId = extractYouTubeVideoId(url)
        return if (videoId != null) {
            "https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&modestbranding=1&rel=0"
        } else {
            url
        }
    }

    fun normalizeUrl(rawUrl: String): String {
        val url = rawUrl.trim()
        if (url.isEmpty()) return ""

        if (url.contains("drive.google.com/file/d/")) {
            val fileId = url.substringAfter("drive.google.com/file/d/").substringBefore("/")
            if (fileId.isNotEmpty()) {
                return "https://drive.google.com/uc?export=download&id=$fileId"
            }
        }

        if (url.startsWith("/")) {
            return "file://$url"
        }

        return url
    }

    fun inferStreamingMimeType(url: String, fallbackMime: String = "video/mp4"): String? {
        val lower = url.lowercase()
        return when {
            lower.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            lower.contains(".mpd") -> MimeTypes.APPLICATION_MPD
            lower.contains(".webm") -> MimeTypes.VIDEO_WEBM
            lower.contains(".mkv") -> MimeTypes.VIDEO_MATROSKA
            lower.contains(".mp4") || lower.contains("firebasestorage.googleapis.com") || fallbackMime == "video/mp4" ->
                MimeTypes.VIDEO_MP4
            else -> null
        }
    }

    /**
     * Resolves a fresh, valid HTTPS download URL from Firebase Storage if `storagePath`
     * or a Firebase Storage URL is available. Falls back gracefully to the normalized `rawUrl`.
     */
    suspend fun resolvePlayableStreamUrl(
        rawUrl: String,
        storagePath: String
    ): String = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawUrl)
        if (normalized.startsWith("file://") || normalized.startsWith("content://")) {
            return@withContext normalized
        }

        if (storagePath.isNotBlank()) {
            try {
                val freshUrl = FirebaseStorage.getInstance().reference
                    .child(storagePath.trim('/'))
                    .downloadUrl
                    .await()
                    .toString()
                if (freshUrl.startsWith("https://", ignoreCase = true)) {
                    return@withContext freshUrl
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        if (normalized.contains("firebasestorage.googleapis.com")) {
            try {
                val freshUrl = FirebaseStorage.getInstance()
                    .getReferenceFromUrl(normalized)
                    .downloadUrl
                    .await()
                    .toString()
                if (freshUrl.startsWith("https://", ignoreCase = true)) {
                    return@withContext freshUrl
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        normalized
    }

    /**
     * Validates a backup stream URL before switching the player to it.
     * Rejects blank URLs, HTML error responses, and HTTP 404/403 endpoints.
     */
    suspend fun verifyBackupStreamUrl(rawBackupUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawBackupUrl)
        if (!normalized.startsWith("https://", ignoreCase = true) && !normalized.startsWith("http://", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalStateException("Stream cadangan belum tersedia atau URL tidak valid.")
            )
        }
        try {
            val headRequest = Request.Builder()
                .url(normalized)
                .head()
                .header("User-Agent", "KP-Project-Movie/1.0")
                .build()

            probeClient.newCall(headRequest).execute().use { resp ->
                if (resp.isSuccessful) {
                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    if (contentType.contains("text/html")) {
                        return@withContext Result.failure(
                            IllegalStateException("Stream cadangan mengembalikan halaman HTML, bukan file video.")
                        )
                    }
                    return@withContext Result.success(normalized)
                }
            }

            val rangeReq = Request.Builder()
                .url(normalized)
                .get()
                .header("Range", "bytes=0-1023")
                .header("User-Agent", "KP-Project-Movie/1.0")
                .build()
            probeClient.newCall(rangeReq).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) {
                    return@withContext Result.failure(
                        IllegalStateException("Stream cadangan tidak dapat diakses (HTTP ${resp.code}).")
                    )
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("text/html")) {
                    return@withContext Result.failure(
                        IllegalStateException("Stream cadangan bukan file video MP4 yang valid.")
                    )
                }
                Result.success(normalized)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Stream cadangan gagal dihubungi: ${e.localizedMessage ?: "Timeout"}")
            )
        }
    }

    fun isValidVideoHttpResponse(httpCode: Int, contentType: String?): Boolean {
        if (httpCode !in 200..299) return false
        val ct = contentType?.trim()?.lowercase().orEmpty()
        if (ct.contains("text/html") || ct.contains("application/json")) return false
        return true
    }

    fun diagnosePlaybackError(url: String, exceptionMessage: String?, errorCodeName: String? = null): String {
        val lowerUrl = url.lowercase()
        val lowerMsg = exceptionMessage?.lowercase() ?: ""
        val lowerCode = errorCodeName?.lowercase() ?: ""

        return when {
            lowerUrl.contains("youtube.com") || lowerUrl.contains("youtu.be") -> {
                "Link YouTube tidak dapat diputar langsung lewat ExoPlayer. Gunakan format stream MP4 (H.264/AAC) dari Firebase Storage."
            }
            lowerMsg.contains("404") || lowerMsg.contains("not found") || lowerUrl.contains("tmpfiles.org") -> {
                "File video tidak ditemukan atau link telah kedaluwarsa (HTTP 404). Admin perlu mengunggah ulang video ke Firebase Cloud Storage permanen."
            }
            lowerMsg.contains("403") || lowerMsg.contains("forbidden") -> {
                "Akses ke server video ditolak (HTTP 403 Forbidden). Periksa aturan keamanan Firebase Storage atau token akses."
            }
            lowerCode.contains("parsing_container_unsupported") ||
                    lowerMsg.contains("unrecognizedinputformatexception") ||
                    lowerMsg.contains("parsing_container_unsupported") -> {
                "Format video tidak didukung atau URL tidak mengarah ke file MP4 (H.264 + AAC) yang valid ($errorCodeName)."
            }
            lowerMsg.contains("connection") || lowerMsg.contains("timeout") || lowerMsg.contains("network") -> {
                "Koneksi jaringan terputus atau server video lambat merespons. Periksa koneksi internet Anda lalu coba ulang."
            }
            lowerUrl.contains("drive.google.com") -> {
                "Link Google Drive membatasi streaming langsung. Gunakan Firebase Cloud Storage."
            }
            else -> {
                "Gagal memuat video ($errorCodeName): pastikan koneksi aktif dan format video berupa MP4 (H.264 + AAC)."
            }
        }
    }
}
