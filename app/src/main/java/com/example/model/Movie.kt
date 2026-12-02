package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object MovieOrientation {
    const val LANDSCAPE = "landscape" // 16:9 Format Layar Lebar ala Netflix
    const val PORTRAIT = "portrait"   // 9:16 Format Vertikal ala TikTok / Reels
}

object MovieStatus {
    const val UPLOADING = "UPLOADING"
    const val PUBLISHED = "PUBLISHED"
}

@Keep
@IgnoreExtraProperties
data class Movie(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = MovieCategories.ACTION,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val videoUrl: String = "",
    val localFilePath: String = "",
    val trailerUrl: String = "",
    val year: Int = 2025,
    val rating: Double = 0.0,
    val duration: String = "1j 55m",
    val director: String = "KP PROJECT",
    val views: Long = 1L,
    val featured: Boolean = false,
    val popular: Boolean = false,
    val newRelease: Boolean = false,
    val addedByAdmin: Boolean = false,
    val orientation: String = MovieOrientation.LANDSCAPE,
    val status: String = MovieStatus.PUBLISHED,
    val createdByUid: String = "",
    val storageProvider: String = "firebase_storage",
    val storagePath: String = "",
    val posterStoragePath: String = "",
    val trailerStoragePath: String = "",
    val videoMimeType: String = "video/mp4",
    val videoCodec: String = "H.264",
    val audioCodec: String = "AAC",
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val backupVideoUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isPortrait: Boolean get() = orientation.equals(MovieOrientation.PORTRAIT, ignoreCase = true)
    val isLandscape: Boolean get() = !isPortrait

    /**
     * Produces a strict Firestore create map matching firestore.rules (excludes @DocumentId `id`,
     * omits null values, and guarantees HTTPS videoUrl).
     */
    fun toCreateMap(creatorUid: String): Map<String, Any> {
        val safeOrientation = if (isPortrait) MovieOrientation.PORTRAIT else MovieOrientation.LANDSCAPE
        val safeStatus = if (status == MovieStatus.UPLOADING) MovieStatus.UPLOADING else MovieStatus.PUBLISHED
        val safeVideoUrl = videoUrl.trim().take(1500)
        val map = mutableMapOf<String, Any?>(
            "title" to title.trim().take(150).ifBlank { "Film Tanpa Judul" },
            "description" to description.trim().take(2000),
            "category" to category.trim().take(60).ifBlank { MovieCategories.ACTION },
            "posterUrl" to posterUrl.trim().take(1000),
            "backdropUrl" to backdropUrl.trim().take(1000),
            "videoUrl" to safeVideoUrl,
            "localFilePath" to localFilePath.trim().take(1000),
            "trailerUrl" to trailerUrl.trim().take(1500),
            "backupVideoUrl" to backupVideoUrl.trim().take(1500),
            "storageProvider" to storageProvider.trim().take(40).ifBlank { "firebase_storage" },
            "storagePath" to storagePath.trim().take(500),
            "posterStoragePath" to posterStoragePath.trim().take(500),
            "trailerStoragePath" to trailerStoragePath.trim().take(500),
            "videoMimeType" to videoMimeType.trim().take(80).ifBlank { "video/mp4" },
            "videoCodec" to videoCodec.trim().take(60).ifBlank { "H.264" },
            "audioCodec" to audioCodec.trim().take(60).ifBlank { "AAC" },
            "videoWidth" to videoWidth.coerceIn(0, 16384),
            "videoHeight" to videoHeight.coerceIn(0, 16384),
            "durationMs" to durationMs.coerceAtLeast(0L),
            "fileSizeBytes" to fileSizeBytes.coerceAtLeast(0L),
            "year" to year.coerceIn(1900, 2100),
            "rating" to rating.coerceIn(0.0, 10.0),
            "duration" to duration.trim().take(40),
            "director" to director.trim().take(100).ifBlank { "KP PROJECT" },
            "views" to views.coerceAtLeast(0L),
            "featured" to featured,
            "popular" to popular,
            "newRelease" to newRelease,
            "addedByAdmin" to addedByAdmin,
            "orientation" to safeOrientation,
            "status" to safeStatus,
            "createdByUid" to creatorUid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return map.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class WatchlistItem(
    @DocumentId val id: String = "",
    val movieId: String = "",
    val userId: String = "",
    val title: String = "",
    val posterUrl: String = "",
    val category: String = "",
    val orientation: String = MovieOrientation.LANDSCAPE,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WatchHistoryItem(
    @DocumentId val id: String = "",
    val movieId: String = "",
    val userId: String = "",
    val title: String = "",
    val posterUrl: String = "",
    val orientation: String = MovieOrientation.LANDSCAPE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object MovieCategories {
    const val ALL = "Semua"
    const val HOROR = "Film Horor"
    const val KOMEDI = "Film Komedi"
    const val ACTION = "Film Action"
    const val DRAMA = "Film Drama"
    const val INDONESIA = "Film Indonesia"
    const val TERBARU = "Film Terbaru"
    const val PILIHAN = "Film Pilihan"

    val list = listOf(
        ALL,
        TERBARU,
        PILIHAN,
        ACTION,
        HOROR,
        KOMEDI,
        DRAMA,
        INDONESIA
    )
}
