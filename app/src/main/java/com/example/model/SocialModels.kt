package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class MovieRating(
    @DocumentId val id: String = "",
    val movieId: String = "",
    val userId: String = "",
    val stars: Int = 0, // Scale 1..10
    val raterRole: String = UserRole.USER.name,
    val countAsViewerRating: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class MovieRatingSummary(
    val average: Double = 0.0,
    val count: Int = 0
) {
    val hasRatings: Boolean get() = count > 0
}

object RatingFormatter {
    fun calculateSummary(ratings: List<MovieRating>): MovieRatingSummary {
        val valid = ratings.filter { it.stars in 1..10 && it.countAsViewerRating }
        if (valid.isEmpty()) return MovieRatingSummary(average = 0.0, count = 0)
        return MovieRatingSummary(
            average = valid.map { it.stars }.average(),
            count = valid.size
        )
    }

    fun formatOutOfTen(average: Double, count: Int = 1): String {
        if (count <= 0 || average <= 0.0) return "-/10"
        val roundedTenths = kotlin.math.round(average * 10.0).toInt()
        return if (roundedTenths % 10 == 0) {
            "${roundedTenths / 10}/10"
        } else {
            val whole = roundedTenths / 10
            val frac = roundedTenths % 10
            "$whole,$frac/10"
        }
    }

    fun formatScoreNumber(average: Double, count: Int = 1): String {
        if (count <= 0 || average <= 0.0) return "-"
        val roundedTenths = kotlin.math.round(average * 10.0).toInt()
        return if (roundedTenths % 10 == 0) {
            "${roundedTenths / 10}"
        } else {
            val whole = roundedTenths / 10
            val frac = roundedTenths % 10
            "$whole,$frac"
        }
    }

    fun formatCountLabel(count: Int): String {
        return if (count <= 0) "Belum ada penilaian" else "$count penilaian"
    }
}

@Keep
@IgnoreExtraProperties
data class MovieComment(
    @DocumentId val id: String = "",
    val movieId: String = "",
    val userId: String = "",
    val authorName: String = "",
    val authorPhotoUrl: String = "",
    val authorRole: String = UserRole.USER.name,
    val text: String = "",
    val parentCommentId: String = "",
    val adminReply: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isFromAdmin: Boolean
        get() = authorRole.equals(UserRole.ADMIN.name, ignoreCase = true) || adminReply
}

@Keep
@IgnoreExtraProperties
data class SupportThread(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userPhotoUrl: String = "",
    val lastMessage: String = "",
    val lastSenderRole: String = UserRole.USER.name,
    val unreadByAdmin: Int = 0,
    val unreadByUser: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SupportMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderPhotoUrl: String = "",
    val senderRole: String = UserRole.USER.name,
    val text: String = "",
    val screenshotUrl: String = "",
    val readByRecipient: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isFromAdmin: Boolean
        get() = senderRole.equals(UserRole.ADMIN.name, ignoreCase = true)
}

object NotificationType {
    const val NEW_MOVIE = "NEW_MOVIE"
    const val COMMENT_REPLY = "COMMENT_REPLY"
    const val CHAT_MESSAGE = "CHAT_MESSAGE"
}

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val recipientId: String = "ALL",
    val type: String = NotificationType.NEW_MOVIE,
    val title: String = "",
    val message: String = "",
    val movieId: String = "",
    val posterUrl: String = "",
    val chatUserId: String = "",
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class OfflineDownloadItem(
    val movieId: String,
    val userId: String,
    val title: String,
    val category: String,
    val posterUrl: String,
    val orientation: String,
    val localVideoPath: String,
    val fileSizeBytes: Long,
    val downloadedAtMillis: Long
)
