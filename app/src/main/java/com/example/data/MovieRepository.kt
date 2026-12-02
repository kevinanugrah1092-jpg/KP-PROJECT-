package com.example.data

import android.content.Context
import com.example.R
import com.example.model.Movie
import com.example.model.MovieCategories
import com.example.model.MovieOrientation
import com.example.model.MovieStatus
import com.example.model.NotificationType
import com.example.model.WatchHistoryItem
import com.example.model.WatchlistItem
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MovieRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus masuk sebelum mengakses Cloud Firestore.")
    }

    /**
     * Real-time Firestore catalog stream aligned 1:1 with firestore.rules:
     * - Admin KP PROJECT reads all movies (including UPLOADING drafts)
     * - Regular viewers query strictly `.whereEqualTo("status", "PUBLISHED")`
     */
    fun observeMovies(isAdmin: Boolean): Flow<List<Movie>> {
        val uid = auth.currentUser?.uid
        val path = "movies"
        val query = if (isAdmin) {
            db.collection(path)
        } else {
            db.collection(path).whereEqualTo("status", MovieStatus.PUBLISHED)
        }

        return query.snapshots()
            .map { snapshot ->
                snapshot.toObjects(Movie::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(
                        compareByDescending<Movie> { it.addedByAdmin }
                            .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                            .thenBy { it.title }
                    )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    /**
     * Explicit server-first catalog refresh for the Refresh Catalog button.
     */
    suspend fun refreshCatalogFromServer(isAdmin: Boolean): Result<List<Movie>> {
        val path = "movies"
        return try {
            requireUserId()
            val query = if (isAdmin) {
                db.collection(path)
            } else {
                db.collection(path).whereEqualTo("status", MovieStatus.PUBLISHED)
            }
            val snapshot = query.get(Source.SERVER).await()
            val movies = snapshot.toObjects(Movie::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedWith(
                    compareByDescending<Movie> { it.addedByAdmin }
                        .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                        .thenBy { it.title }
                )
            Result.success(movies)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    /**
     * Seeds initial catalog movies into Firestore when Admin KP PROJECT logs in on a fresh database.
     */
    suspend fun seedInitialCatalogIfEmpty(creatorUid: String): Result<Unit> {
        val path = "movies"
        return try {
            val current = auth.currentUser
            if (!AuthRepository.isVerifiedAdmin(current)) {
                return Result.success(Unit)
            }
            val existingSnap = db.collection(path).limit(1).get().await()
            if (existingSnap.isEmpty) {
                val batch = db.batch()
                InitialMovies.sampleList.forEach { movie ->
                    val docRef = db.collection(path).document(movie.id)
                    val map = movie.copy(
                        addedByAdmin = false,
                        status = MovieStatus.PUBLISHED,
                        createdByUid = creatorUid,
                        director = AuthRepository.ADMIN_NAME
                    ).toCreateMap(creatorUid)
                    batch.set(docRef, map)
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeWatchlistIds(userId: String): Flow<Set<String>> {
        val path = "users/$userId/watchlist"
        return db.collection("users").document(userId).collection("watchlist")
            .snapshots()
            .map { snapshot -> snapshot.documents.map { it.id }.toSet() }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    fun observeWatchHistory(userId: String): Flow<List<WatchHistoryItem>> {
        val path = "users/$userId/history"
        return db.collection("users").document(userId).collection("history")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(WatchHistoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    suspend fun toggleWatchlist(userId: String, movie: Movie, currentlyInList: Boolean): Result<Unit> {
        val path = "users/$userId/watchlist/${movie.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Sesi pengguna berubah; operasi daftar tontonan dibatalkan." }
            require(movie.id.isNotBlank()) { "ID film tidak valid." }

            val docRef = db.collection("users").document(userId)
                .collection("watchlist").document(movie.id)

            if (currentlyInList) {
                docRef.delete().await()
            } else {
                val safeOrientation = if (movie.isPortrait) MovieOrientation.PORTRAIT else MovieOrientation.LANDSCAPE
                val payload = mapOf(
                    "movieId" to movie.id,
                    "userId" to userId,
                    "title" to movie.title.trim().take(200).ifBlank { "Film" },
                    "posterUrl" to movie.posterUrl.trim().take(1000),
                    "category" to movie.category.trim().take(60).ifBlank { MovieCategories.ACTION },
                    "orientation" to safeOrientation,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun recordWatchProgress(
        userId: String,
        movie: Movie,
        positionMs: Long,
        durationMs: Long
    ): Result<Unit> {
        val path = "users/$userId/history/${movie.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Sesi pengguna berubah; penyimpanan riwayat dibatalkan." }
            if (movie.id.isBlank()) return Result.success(Unit)

            val docRef = db.collection("users").document(userId)
                .collection("history").document(movie.id)
            val snap = docRef.get().await()
            val safeOrientation = if (movie.isPortrait) MovieOrientation.PORTRAIT else MovieOrientation.LANDSCAPE
            val safeTitle = movie.title.trim().take(200).ifBlank { "Film" }
            val safePoster = movie.posterUrl.trim().take(1000)
            val safePos = positionMs.coerceAtLeast(0L)
            val safeDur = durationMs.coerceAtLeast(0L)
            val isCompleted = safeDur > 0L && safePos >= (safeDur * 0.92).toLong()

            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "title" to safeTitle,
                        "posterUrl" to safePoster,
                        "orientation" to safeOrientation,
                        "positionMs" to safePos,
                        "durationMs" to safeDur,
                        "completed" to isCompleted,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "movieId" to movie.id,
                        "userId" to userId,
                        "title" to safeTitle,
                        "posterUrl" to safePoster,
                        "orientation" to safeOrientation,
                        "positionMs" to safePos,
                        "durationMs" to safeDur,
                        "completed" to isCompleted,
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

    suspend fun removeWatchHistory(userId: String, movieId: String): Result<Unit> {
        val path = "users/$userId/history/$movieId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(userId).collection("history").document(movieId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Publishes a new movie directly to Cloud Firestore and dispatches a real-time NEW_MOVIE notification
     * ONLY after cloud storage upload & Firestore movie document creation succeed.
     */
    suspend fun addMovie(
        title: String,
        description: String,
        category: String,
        posterUrl: String,
        videoUrl: String,
        localFilePath: String = "",
        trailerUrl: String = "",
        year: Int = 2025,
        director: String = AuthRepository.ADMIN_NAME,
        orientation: String = MovieOrientation.LANDSCAPE,
        storageProvider: String = "firebase_storage",
        storagePath: String = "",
        posterStoragePath: String = "",
        trailerStoragePath: String = "",
        videoMimeType: String = "video/mp4",
        videoCodec: String = "H.264",
        audioCodec: String = "AAC",
        videoWidth: Int = 0,
        videoHeight: Int = 0,
        durationMs: Long = 0L,
        durationLabel: String = "",
        fileSizeBytes: Long = 0L,
        publishImmediately: Boolean = true
    ): Result<Movie> {
        var docPath = "movies"
        return try {
            val uid = requireUserId()
            val cleanVideoUrl = videoUrl.trim()
            require(title.trim().isNotBlank()) { "Judul film wajib diisi." }
            require(cleanVideoUrl.startsWith("http://", true) || cleanVideoUrl.startsWith("https://", true)) {
                "Video wajib tersimpan di Firebase Cloud Storage (URL HTTPS) sebelum diterbitkan ke pengguna lain."
            }

            val docRef = db.collection("movies").document()
            docPath = docRef.path

            val safeOrientation = if (orientation.equals(MovieOrientation.PORTRAIT, ignoreCase = true)) {
                MovieOrientation.PORTRAIT
            } else {
                MovieOrientation.LANDSCAPE
            }
            val safePoster = posterUrl.trim().takeIf { it.startsWith("http", true) }
                ?: "https://images.unsplash.com/photo-1536440136628-849c177e76a1?auto=format&fit=crop&w=600&q=80"
            val safeBackdrop = safePoster
            val safeTrailer = trailerUrl.trim().takeIf { it.startsWith("http", true) } ?: ""
            val status = if (publishImmediately) MovieStatus.PUBLISHED else MovieStatus.UPLOADING
            val resolvedDuration = durationLabel.trim().ifBlank {
                if (safeOrientation == MovieOrientation.PORTRAIT) "12m" else "1j 50m"
            }

            val movie = Movie(
                id = docRef.id,
                title = title.trim().take(150),
                description = description.trim().take(2000),
                category = category.trim().take(60).ifBlank { MovieCategories.ACTION },
                posterUrl = safePoster.take(1000),
                backdropUrl = safeBackdrop.take(1000),
                videoUrl = cleanVideoUrl.take(1500),
                localFilePath = localFilePath.trim().take(1000),
                trailerUrl = safeTrailer.take(1500),
                year = year.coerceIn(1900, 2100),
                rating = 0.0,
                duration = resolvedDuration.take(40),
                director = director.trim().take(100).ifBlank { AuthRepository.ADMIN_NAME },
                views = 1L,
                featured = false,
                popular = true,
                newRelease = true,
                addedByAdmin = true,
                orientation = safeOrientation,
                status = status,
                createdByUid = uid,
                storageProvider = storageProvider,
                storagePath = storagePath,
                posterStoragePath = posterStoragePath,
                trailerStoragePath = trailerStoragePath,
                videoMimeType = videoMimeType,
                videoCodec = videoCodec,
                audioCodec = audioCodec,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
                durationMs = durationMs,
                fileSizeBytes = fileSizeBytes,
                backupVideoUrl = ""
            )

            docRef.set(movie.toCreateMap(uid)).await()

            if (publishImmediately) {
                val notifId = "new_movie_${docRef.id}"
                db.collection("notifications").document(notifId).set(
                    mapOf(
                        "recipientId" to "ALL",
                        "type" to NotificationType.NEW_MOVIE,
                        "title" to AuthRepository.ADMIN_NAME,
                        "message" to "Film baru telah tersedia di KP PROJECT MOVIE: ${movie.title}",
                        "movieId" to docRef.id,
                        "posterUrl" to movie.posterUrl,
                        "chatUserId" to "",
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(movie)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMovie(movie: Movie): Result<Unit> {
        val docPath = "movies/${movie.id}"
        return try {
            requireUserId()
            require(movie.id.isNotBlank()) { "ID film wajib diisi untuk pembaruan." }
            require(movie.title.trim().isNotBlank()) { "Judul film tidak boleh kosong." }

            val safeOrientation = if (movie.isPortrait) MovieOrientation.PORTRAIT else MovieOrientation.LANDSCAPE
            val updateMap = mapOf(
                "title" to movie.title.trim().take(150),
                "description" to movie.description.trim().take(2000),
                "category" to movie.category.trim().take(60).ifBlank { MovieCategories.ACTION },
                "posterUrl" to movie.posterUrl.trim().take(1000),
                "backdropUrl" to movie.backdropUrl.trim().take(1000),
                "year" to movie.year.coerceIn(1900, 2100),
                "rating" to movie.rating.coerceIn(0.0, 10.0),
                "duration" to movie.duration.trim().take(40),
                "director" to movie.director.trim().take(100).ifBlank { AuthRepository.ADMIN_NAME },
                "featured" to movie.featured,
                "popular" to movie.popular,
                "newRelease" to movie.newRelease,
                "orientation" to safeOrientation,
                "status" to (if (movie.status == MovieStatus.UPLOADING) MovieStatus.UPLOADING else MovieStatus.PUBLISHED),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("movies").document(movie.id).update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMovie(movieId: String): Result<Unit> {
        val docPath = "movies/$movieId"
        return try {
            requireUserId()
            require(movieId.isNotBlank()) { "ID film wajib diisi untuk penghapusan." }
            db.collection("movies").document(movieId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementViews(movieId: String): Result<Unit> {
        val docPath = "movies/$movieId"
        return try {
            requireUserId()
            if (movieId.isBlank()) return Result.success(Unit)
            db.collection("movies").document(movieId).update(
                mapOf(
                    "views" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }
}
