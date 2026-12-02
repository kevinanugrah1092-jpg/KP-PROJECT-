package com.example.data

import com.example.model.AppNotification
import com.example.model.MovieComment
import com.example.model.MovieRating
import com.example.model.MovieRatingSummary
import com.example.model.NotificationType
import com.example.model.RatingFormatter
import com.example.model.SupportMessage
import com.example.model.SupportThread
import com.example.model.UserProfile
import com.example.model.UserRole
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SocialRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus masuk terlebih dahulu.")
    }

    // --- MOVIE RATINGS (1-10 scale per user per movie) ---

    fun observeMovieRatings(movieId: String): Flow<List<MovieRating>> {
        val path = "movies/$movieId/ratings"
        return db.collection("movies").document(movieId).collection("ratings")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(MovieRating::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (firestoreError != null) handleFirestoreError(firestoreError, OperationType.LIST, path)
                throw error
            }
    }

    fun observeAllRatingSummaries(): Flow<Map<String, MovieRatingSummary>> {
        return db.collectionGroup("ratings")
            .snapshots()
            .map { snap ->
                snap.toObjects(MovieRating::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.movieId.isNotBlank() }
                    .groupBy { it.movieId }
                    .mapValues { (_, list) -> RatingFormatter.calculateSummary(list) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptyMap())
            }
    }

    suspend fun submitMovieRating(
        movieId: String,
        userId: String,
        stars: Int,
        isAdmin: Boolean = false,
        countAsViewerRating: Boolean = true
    ): Result<Unit> {
        val path = "movies/$movieId/ratings/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(stars in 1..10) { "Nilai rating harus antara 1 sampai 10." }
            val actualAdmin = isAdmin && AuthRepository.isVerifiedAdmin(auth.currentUser)
            val raterRole = if (actualAdmin) UserRole.ADMIN.name else UserRole.USER.name
            val countInAverage = if (actualAdmin) countAsViewerRating else true

            val docRef = db.collection("movies").document(movieId)
                .collection("ratings").document(userId)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "stars" to stars,
                        "raterRole" to raterRole,
                        "countAsViewerRating" to countInAverage,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "movieId" to movieId,
                        "userId" to userId,
                        "stars" to stars,
                        "raterRole" to raterRole,
                        "countAsViewerRating" to countInAverage,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeAllRatingsForAdmin(): Flow<List<MovieRating>> {
        return db.collectionGroup("ratings")
            .snapshots()
            .map { snap ->
                snap.toObjects(MovieRating::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }

    // --- MOVIE COMMENTS & ADMIN REPLIES ---

    fun observeMovieComments(movieId: String): Flow<List<MovieComment>> {
        val path = "movies/$movieId/comments"
        return db.collection("movies").document(movieId).collection("comments")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(MovieComment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (firestoreError != null) handleFirestoreError(firestoreError, OperationType.LIST, path)
                throw error
            }
    }

    fun observeAllCommentsForAdmin(): Flow<List<MovieComment>> {
        return db.collectionGroup("comments")
            .snapshots()
            .map { snap ->
                snap.toObjects(MovieComment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }

    suspend fun postComment(
        movieId: String,
        movieTitle: String,
        authorName: String,
        authorPhotoUrl: String,
        isAdmin: Boolean,
        text: String,
        parentCommentId: String = "",
        parentCommentOwnerUid: String = ""
    ): Result<Unit> {
        val path = "movies/$movieId/comments"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(1000)
            require(cleanText.isNotBlank()) { "Komentar tidak boleh kosong." }
            val safeRole = if (isAdmin && AuthRepository.isVerifiedAdmin(auth.currentUser)) {
                UserRole.ADMIN.name
            } else {
                UserRole.USER.name
            }
            val safeName = if (safeRole == UserRole.ADMIN.name) {
                AuthRepository.ADMIN_NAME
            } else {
                val trimmed = authorName.trim().take(80)
                if (trimmed.isBlank() || AuthRepository.isReservedAdminName(trimmed)) "Penonton" else trimmed
            }
            val safePhoto = authorPhotoUrl.trim()
                .takeIf { it.startsWith("http", true) }
                ?.take(1000)
                ?: ""
            val isReply = safeRole == UserRole.ADMIN.name && parentCommentId.isNotBlank()

            val docRef = db.collection("movies").document(movieId).collection("comments").document()
            docRef.set(
                mapOf(
                    "movieId" to movieId,
                    "userId" to uid,
                    "authorName" to safeName,
                    "authorPhotoUrl" to safePhoto,
                    "authorRole" to safeRole,
                    "text" to cleanText,
                    "parentCommentId" to if (isReply) parentCommentId.take(128) else "",
                    "adminReply" to isReply,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Notify comment owner when Admin KP PROJECT replies
            if (isReply && parentCommentOwnerUid.isNotBlank() && parentCommentOwnerUid != uid) {
                db.collection("notifications").document().set(
                    mapOf(
                        "recipientId" to parentCommentOwnerUid,
                        "type" to NotificationType.COMMENT_REPLY,
                        "title" to "Balasan ADMIN KP PROJECT",
                        "message" to "ADMIN KP PROJECT membalas komentar Anda di film $movieTitle: $cleanText",
                        "movieId" to movieId,
                        "posterUrl" to "",
                        "chatUserId" to "",
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateComment(movieId: String, commentId: String, newText: String, authorName: String, authorPhotoUrl: String): Result<Unit> {
        val path = "movies/$movieId/comments/$commentId"
        return try {
            requireUserId()
            val cleanText = newText.trim().take(1000)
            require(cleanText.isNotBlank()) { "Komentar tidak boleh kosong." }
            val isAdmin = AuthRepository.isVerifiedAdmin(auth.currentUser)
            val safeAuthorName = if (isAdmin) {
                AuthRepository.ADMIN_NAME
            } else {
                val trimmed = authorName.trim().take(80)
                if (trimmed.isBlank() || AuthRepository.isReservedAdminName(trimmed)) "Penonton" else trimmed
            }
            val safePhoto = authorPhotoUrl.trim().takeIf { it.startsWith("http", true) }?.take(1000) ?: ""
            db.collection("movies").document(movieId).collection("comments").document(commentId)
                .update(
                    mapOf(
                        "text" to cleanText,
                        "authorName" to safeAuthorName,
                        "authorPhotoUrl" to safePhoto,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteComment(movieId: String, commentId: String): Result<Unit> {
        val path = "movies/$movieId/comments/$commentId"
        return try {
            requireUserId()
            db.collection("movies").document(movieId).collection("comments").document(commentId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- SUPPORT CHAT (USER <-> ADMIN KP PROJECT) ---

    fun observeOwnSupportThread(userId: String): Flow<SupportThread?> {
        val path = "supportChats/$userId"
        return db.collection("supportChats").document(userId)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(SupportThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (firestoreError != null) handleFirestoreError(firestoreError, OperationType.GET, path)
                emit(null)
            }
    }

    fun observeAllSupportThreadsForAdmin(): Flow<List<SupportThread>> {
        val path = "supportChats"
        return db.collection(path)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(SupportThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (firestoreError != null) handleFirestoreError(firestoreError, OperationType.LIST, path)
                emit(emptyList())
            }
    }

    fun observeChatMessages(threadUserId: String): Flow<List<SupportMessage>> {
        val path = "supportChats/$threadUserId/messages"
        return db.collection("supportChats").document(threadUserId).collection("messages")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(SupportMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (firestoreError != null) handleFirestoreError(firestoreError, OperationType.LIST, path)
                throw error
            }
    }

    suspend fun sendSupportMessage(
        threadUserId: String,
        threadUserName: String,
        threadUserPhotoUrl: String,
        senderName: String,
        senderPhotoUrl: String,
        isAdminSender: Boolean,
        text: String,
        screenshotUrl: String = ""
    ): Result<Unit> {
        val threadPath = "supportChats/$threadUserId"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(2000)
            val cleanShot = screenshotUrl.trim().takeIf { it.startsWith("http", true) }?.take(1000) ?: ""
            require(cleanText.isNotBlank() || cleanShot.isNotBlank()) {
                "Isi pesan atau lampirkan screenshot terlebih dahulu."
            }

            val actualAdmin = isAdminSender && AuthRepository.isVerifiedAdmin(auth.currentUser)
            val roleStr = if (actualAdmin) UserRole.ADMIN.name else UserRole.USER.name
            val safeSenderName = if (actualAdmin) {
                AuthRepository.ADMIN_NAME
            } else {
                val trimmed = senderName.trim().take(80)
                if (trimmed.isBlank() || AuthRepository.isReservedAdminName(trimmed)) "Penonton" else trimmed
            }
            val safeSenderPhoto = senderPhotoUrl.trim().takeIf { it.startsWith("http", true) }?.take(1000) ?: ""
            val safeThreadName = threadUserName.trim().take(80).let {
                if (it.isBlank() || (!actualAdmin && AuthRepository.isReservedAdminName(it))) "Penonton" else it
            }
            val safeThreadPhoto = threadUserPhotoUrl.trim().takeIf { it.startsWith("http", true) }?.take(1000) ?: ""
            val summaryText = if (cleanText.isNotBlank()) cleanText.take(500) else "📷 Mengirim screenshot masalah"

            val threadRef = db.collection("supportChats").document(threadUserId)
            val threadSnap = threadRef.get().await()
            if (!threadSnap.exists()) {
                threadRef.set(
                    mapOf(
                        "userId" to threadUserId,
                        "userName" to safeThreadName,
                        "userPhotoUrl" to safeThreadPhoto,
                        "lastMessage" to summaryText,
                        "lastSenderRole" to roleStr,
                        "unreadByAdmin" to if (actualAdmin) 0 else 1,
                        "unreadByUser" to if (actualAdmin) 1 else 0,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "lastMessage" to summaryText,
                    "lastSenderRole" to roleStr,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!actualAdmin) {
                    updates["userName"] = safeThreadName
                    updates["userPhotoUrl"] = safeThreadPhoto
                    updates["unreadByAdmin"] = FieldValue.increment(1L)
                } else {
                    updates["unreadByUser"] = FieldValue.increment(1L)
                }
                threadRef.update(updates).await()
            }

            threadRef.collection("messages").document().set(
                mapOf(
                    "userId" to threadUserId,
                    "senderId" to uid,
                    "senderName" to safeSenderName,
                    "senderPhotoUrl" to safeSenderPhoto,
                    "senderRole" to roleStr,
                    "text" to cleanText,
                    "screenshotUrl" to cleanShot,
                    "readByRecipient" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Dispatch real-time chat notification
            db.collection("notifications").document().set(
                mapOf(
                    "recipientId" to if (actualAdmin) threadUserId else "ADMIN",
                    "type" to NotificationType.CHAT_MESSAGE,
                    "title" to if (actualAdmin) "Balasan ADMIN KP PROJECT" else "Pesan Baru dari $safeSenderName",
                    "message" to summaryText,
                    "movieId" to "",
                    "posterUrl" to "",
                    "chatUserId" to threadUserId,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, threadPath)
            Result.failure(e)
        }
    }

    suspend fun markThreadRead(threadUserId: String, readerIsAdmin: Boolean) {
        try {
            val threadRef = db.collection("supportChats").document(threadUserId)
            val snap = threadRef.get().await()
            if (snap.exists()) {
                val field = if (readerIsAdmin) "unreadByAdmin" else "unreadByUser"
                threadRef.update(
                    mapOf(
                        field to 0,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val msgSnap = threadRef.collection("messages").get().await()
            val batch = db.batch()
            var count = 0
            msgSnap.documents.forEach { doc ->
                val senderRole = doc.getString("senderRole") ?: UserRole.USER.name
                val read = doc.getBoolean("readByRecipient") ?: false
                val shouldMark = if (readerIsAdmin) {
                    senderRole == UserRole.USER.name && !read
                } else {
                    senderRole == UserRole.ADMIN.name && !read
                }
                if (shouldMark) {
                    batch.update(
                        doc.reference,
                        mapOf(
                            "readByRecipient" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    count++
                }
            }
            if (count > 0) batch.commit().await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    // --- REGISTERED USERS & NOTIFICATIONS ---

    fun observeRegisteredUsersForAdmin(): Flow<List<UserProfile>> {
        val path = "users"
        return db.collection(path)
            .snapshots()
            .map { snap ->
                snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { !it.role.equals(UserRole.ADMIN.name, ignoreCase = true) }
                    .sortedByDescending { it.lastActiveAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }

    fun observeNotifications(userId: String, isAdmin: Boolean): Flow<List<AppNotification>> {
        val allBroadcastFlow = db.collection("notifications")
            .whereEqualTo("recipientId", "ALL")
            .snapshots()
            .map { it.toObjects(AppNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

        val personalFlow = db.collection("notifications")
            .whereEqualTo("recipientId", if (isAdmin) "ADMIN" else userId)
            .snapshots()
            .map { it.toObjects(AppNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

        return combine(allBroadcastFlow, personalFlow) { broadcast, personal ->
            (broadcast + personal)
                .distinctBy { it.id }
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
    }
}
