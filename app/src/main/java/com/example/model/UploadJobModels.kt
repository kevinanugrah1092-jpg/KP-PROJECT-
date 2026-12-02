package com.example.model

import androidx.annotation.Keep
import java.util.Locale

enum class UploadJobStatus {
    IDLE,
    PREPARING,
    CONVERTING,
    UPLOADING,
    PAUSED,
    WAITING_NETWORK,
    PUBLISHING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isActiveTransfer: Boolean
        get() = this == PREPARING ||
                this == CONVERTING ||
                this == UPLOADING ||
                this == WAITING_NETWORK ||
                this == PUBLISHING

    val isResumable: Boolean
        get() = this == PAUSED || this == WAITING_NETWORK || this == FAILED

    fun toDisplayLabel(): String = when (this) {
        IDLE -> "Siap Mengunggah"
        PREPARING -> "Menyiapkan File Video..."
        CONVERTING -> "Mengoptimalkan ke MP4 (H.264/AAC)..."
        UPLOADING -> "Mengunggah ke Firebase Storage..."
        PAUSED -> "Upload Dijeda"
        WAITING_NETWORK -> "Menunggu Koneksi Internet..."
        PUBLISHING -> "Menerbitkan Film ke Katalog..."
        COMPLETED -> "Selesai & Diterbitkan"
        FAILED -> "Upload Gagal"
        CANCELLED -> "Upload Dibatalkan"
    }
}

enum class VideoQualityOption(
    val label: String,
    val maxShortSide: Int,
    val description: String
) {
    ORIGINAL("Asli (Tanpa Kompresi)", Int.MAX_VALUE, "Kualitas penuh asli tanpa penurunan mutu"),
    HD_1080("Full HD 1080p", 1080, "Seimbang untuk film utama (MP4 H.264/AAC)"),
    HD_720("HD 720p (Cepat)", 720, "Ukuran lebih ringan & upload jauh lebih cepat"),
    SD_480("Hemat 480p", 480, "Ukuran terkecil untuk koneksi lambat")
}

data class VideoInspectionResult(
    val fileName: String = "",
    val mimeType: String = "video/mp4",
    val videoCodec: String = "UNKNOWN",
    val audioCodec: String = "NONE",
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val detectedOrientation: String = MovieOrientation.LANDSCAPE,
    val isMp4Container: Boolean = false,
    val isH264Video: Boolean = false,
    val isAacAudio: Boolean = false,
    val hasAudioTrack: Boolean = false
) {
    val isStreamingCompatible: Boolean
        get() = isMp4Container && isH264Video && (!hasAudioTrack || isAacAudio)

    val compatibilitySummary: String
        get() = if (isStreamingCompatible) {
            "Kompatibel: MP4 ($videoCodec / ${if (hasAudioTrack) audioCodec else "Tanpa Audio"})"
        } else {
            val issues = mutableListOf<String>()
            if (!isMp4Container) issues.add("Container bukan MP4 ($mimeType)")
            if (!isH264Video) issues.add("Video bukan H.264 ($videoCodec)")
            if (hasAudioTrack && !isAacAudio) issues.add("Audio bukan AAC ($audioCodec)")
            "Perlu konversi otomatis ke MP4 H.264/AAC (${issues.joinToString(", ")})"
        }

    val sizeRecommendation: String?
        get() = TransferFormatters.computeSizeRecommendation(fileSizeBytes)

    val formattedDuration: String
        get() = TransferFormatters.formatDurationClock(durationMs)
}

data class UploadJobState(
    val jobId: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = MovieCategories.ACTION,
    val year: Int = 2025,
    val director: String = "KP PROJECT",
    val orientation: String = MovieOrientation.LANDSCAPE,
    val localVideoPath: String = "",
    val sourceContentUri: String = "",
    val posterLocalPath: String = "",
    val trailerLocalPath: String = "",
    val qualityOption: VideoQualityOption = VideoQualityOption.ORIGINAL,
    val fileName: String = "",
    val contentFingerprint: String = "",
    val status: UploadJobStatus = UploadJobStatus.IDLE,
    val progressPercent: Int = 0,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val storagePath: String = "",
    val posterStoragePath: String = "",
    val trailerStoragePath: String = "",
    val uploadSessionUri: String = "",
    val downloadUrl: String = "",
    val posterUrl: String = "",
    val trailerUrl: String = "",
    val videoMimeType: String = "video/mp4",
    val videoCodec: String = "H.264",
    val audioCodec: String = "AAC",
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val durationMs: Long = 0L,
    val durationLabel: String = "",
    val fileSizeBytes: Long = 0L,
    val publishedMovieId: String = "",
    val errorMessage: String? = null,
    val updatedAtMillis: Long = 0L
)

enum class DownloadStatus {
    IDLE,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class DownloadProgressState(
    val movieId: String,
    val percent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: DownloadStatus = DownloadStatus.DOWNLOADING,
    val errorMessage: String? = null
)

@Keep
data class NotificationPreferences(
    val enableNewMovie: Boolean = true,
    val enableCommentReply: Boolean = true,
    val enableChatMessage: Boolean = true,
    val enableTransferStatus: Boolean = true
)

@Keep
data class AdminApkDistributionInfo(
    val releaseId: String = "latest",
    val versionName: String = "1.0",
    val versionCode: Int = 1,
    val apkFileName: String = "",
    val fileSizeBytes: Long = 0L,
    val storagePath: String = "",
    val downloadUrl: String = "",
    val sha256: String = "",
    val generatedByName: String = "ADMIN KP PROJECT",
    val updatedAtMillis: Long = 0L
)

object TransferFormatters {

    const val SIZE_RECOMMENDATION_THRESHOLD_BYTES: Long = 200L * 1024L * 1024L // 200 MB
    const val SIZE_HIGH_THRESHOLD_BYTES: Long = 500L * 1024L * 1024L // 500 MB

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, 3)
        return String.format(Locale.US, "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "-"
        return "${formatBytes(bytesPerSec)}/detik"
    }

    fun calculateEtaSeconds(bytesTransferred: Long, totalBytes: Long, speedBytesPerSec: Long): Long {
        if (totalBytes <= 0L || bytesTransferred >= totalBytes || speedBytesPerSec <= 0L) return -1L
        val remaining = (totalBytes - bytesTransferred).coerceAtLeast(0L)
        return (remaining / speedBytesPerSec).coerceAtLeast(1L)
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "Menghitung..."
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hrs > 0 -> "${hrs}j ${mins}m"
            mins > 0 -> "${mins}m ${secs}d"
            else -> "${secs} detik"
        }
    }

    fun formatDurationClock(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalMin = (durationMs / 60_000L).toInt()
        val hrs = totalMin / 60
        val mins = totalMin % 60
        return when {
            hrs > 0 -> "${hrs}j ${mins}m"
            totalMin > 0 -> "${totalMin}m"
            else -> "${(durationMs / 1000L).coerceAtLeast(1L)}d"
        }
    }

    fun computeSizeRecommendation(fileSizeBytes: Long): String? {
        return when {
            fileSizeBytes >= SIZE_HIGH_THRESHOLD_BYTES ->
                "File sangat besar (${formatBytes(fileSizeBytes)}). Disarankan memilih kualitas 720p atau 1080p agar upload jauh lebih cepat & streaming lancar di HP pengguna."
            fileSizeBytes >= SIZE_RECOMMENDATION_THRESHOLD_BYTES ->
                "Ukuran file cukup besar (${formatBytes(fileSizeBytes)}). Anda dapat memilih 720p untuk mempercepat upload, atau biarkan Asli jika ingin kualitas penuh."
            else -> null
        }
    }
}
