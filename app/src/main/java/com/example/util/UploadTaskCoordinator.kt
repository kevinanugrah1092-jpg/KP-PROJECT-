package com.example.util

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.R
import com.example.data.AuthRepository
import com.example.data.MovieRepository
import com.example.model.MovieOrientation
import com.example.model.UploadJobState
import com.example.model.UploadJobStatus
import com.example.model.VideoQualityOption
import com.example.service.MovieUploadForegroundService
import com.example.service.MovieUploadWorker
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.UploadTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object UploadTaskCoordinator {

    private const val WORK_UNIQUE_NAME = "kp_movie_resumable_upload"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val executeMutex = Mutex()

    private val _jobState = MutableStateFlow(UploadJobState())
    val jobState: StateFlow<UploadJobState> = _jobState.asStateFlow()

    @Volatile
    private var activeFirebaseTask: UploadTask? = null

    private val userPausedFlag = AtomicBoolean(false)
    private val userCancelledFlag = AtomicBoolean(false)

    @Volatile
    private var progressListener: ((UploadJobState) -> Unit)? = null

    fun restorePersistedStateIfNeeded(context: Context) {
        if (_jobState.value.jobId.isBlank()) {
            UploadSessionStore.loadJob(context)?.let { loaded ->
                val adjusted = if (loaded.status.isActiveTransfer) {
                    loaded.copy(status = UploadJobStatus.WAITING_NETWORK)
                } else {
                    loaded
                }
                _jobState.value = adjusted
            }
        }
    }

    fun setForegroundProgressObserver(observer: ((UploadJobState) -> Unit)?) {
        progressListener = observer
    }

    fun isNetworkConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Enqueues a new movie upload or deduplicates & resumes an existing matching job.
     * Launches ForegroundService immediately AND registers a WorkManager backup job constrained to NetworkType.CONNECTED.
     */
    fun startNewUpload(
        context: Context,
        title: String,
        description: String,
        category: String,
        year: Int,
        director: String,
        orientation: String,
        videoUri: Uri,
        videoFileName: String,
        videoFileSizeBytes: Long,
        posterUri: Uri?,
        trailerUri: Uri?,
        qualityOption: VideoQualityOption
    ): UploadJobState {
        restorePersistedStateIfNeeded(context)
        val fingerprint = UploadStateCalculator.buildFingerprint(
            fileName = videoFileName,
            fileSizeBytes = videoFileSizeBytes,
            title = title,
            quality = qualityOption
        )
        val current = _jobState.value
        if (UploadStateCalculator.shouldReuseExistingJob(current, fingerprint)) {
            if (!current.status.isActiveTransfer) {
                resumeUpload(context)
            }
            return _jobState.value
        }

        // Copy poster & trailer URIs synchronously-fast via temp or store content URIs + copy inside worker
        val jobId = "job_${UUID.randomUUID().toString().take(8)}"
        val queueDir = File(context.filesDir, "upload_queue/$jobId").apply { mkdirs() }

        // Take persistable read permission if available; also fallback-copy URI immediately to app-private queue so background execution never loses SAF access!
        val copiedSourceVideo = copyUriIntoQueueSync(context, videoUri, File(queueDir, "input_source.bin"))
        val copiedPoster = posterUri?.let { copyUriIntoQueueSync(context, it, File(queueDir, "poster_source.jpg")) }
        val copiedTrailer = trailerUri?.let { copyUriIntoQueueSync(context, it, File(queueDir, "trailer_source.mp4")) }

        userPausedFlag.set(false)
        userCancelledFlag.set(false)

        val preparedState = UploadJobState(
            jobId = jobId,
            title = title.trim(),
            description = description.trim().ifBlank { "Film resmi diunggah oleh ADMIN KP PROJECT." },
            category = category,
            year = year,
            director = director.trim().ifBlank { AuthRepository.ADMIN_NAME },
            orientation = orientation,
            localVideoPath = copiedSourceVideo?.absolutePath.orEmpty(),
            sourceContentUri = videoUri.toString(),
            posterLocalPath = copiedPoster?.absolutePath.orEmpty(),
            trailerLocalPath = copiedTrailer?.absolutePath.orEmpty(),
            qualityOption = qualityOption,
            fileName = videoFileName,
            contentFingerprint = fingerprint,
            status = UploadJobStatus.PREPARING,
            progressPercent = 0,
            bytesTransferred = 0L,
            totalBytes = copiedSourceVideo?.length() ?: videoFileSizeBytes,
            fileSizeBytes = copiedSourceVideo?.length() ?: videoFileSizeBytes,
            storagePath = CloudStorageUploader.buildStoragePath("videos", videoFileName),
            updatedAtMillis = System.currentTimeMillis()
        )
        publishState(context, preparedState)
        dispatchServiceAndWorker(context)
        return preparedState
    }

    fun pauseUpload(context: Context) {
        userPausedFlag.set(true)
        activeFirebaseTask?.pause()
        val cur = _jobState.value
        if (cur.jobId.isNotBlank() && (cur.status.isActiveTransfer || cur.status == UploadJobStatus.WAITING_NETWORK)) {
            publishState(
                context,
                cur.copy(
                    status = UploadJobStatus.PAUSED,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_UNIQUE_NAME)
    }

    fun resumeUpload(context: Context) {
        restorePersistedStateIfNeeded(context)
        val cur = _jobState.value
        if (cur.jobId.isBlank() || cur.status == UploadJobStatus.COMPLETED || cur.status == UploadJobStatus.CANCELLED) {
            return
        }
        userPausedFlag.set(false)
        userCancelledFlag.set(false)
        publishState(
            context,
            cur.copy(
                status = UploadJobStatus.PREPARING,
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
        activeFirebaseTask?.resume()
        dispatchServiceAndWorker(context)
    }

    fun cancelUpload(context: Context) {
        userCancelledFlag.set(true)
        userPausedFlag.set(false)
        activeFirebaseTask?.cancel()
        activeFirebaseTask = null
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_UNIQUE_NAME)

        val cur = _jobState.value
        val jobDir = File(context.filesDir, "upload_queue/${cur.jobId}")
        runCatching { jobDir.deleteRecursively() }

        publishState(
            context,
            cur.copy(
                status = UploadJobStatus.CANCELLED,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = "Upload dibatalkan oleh ADMIN KP PROJECT.",
                updatedAtMillis = System.currentTimeMillis()
            )
        )
        UploadSessionStore.clearJob(context)
    }

    fun clearFinishedJob(context: Context) {
        val cur = _jobState.value
        if (!cur.status.isActiveTransfer) {
            _jobState.value = UploadJobState()
            UploadSessionStore.clearJob(context)
        }
    }

    private fun dispatchServiceAndWorker(context: Context) {
        val appCtx = context.applicationContext
        val serviceIntent = Intent(appCtx, MovieUploadForegroundService::class.java).apply {
            action = MovieUploadForegroundService.ACTION_START_OR_RESUME
        }
        ContextCompat.startForegroundService(appCtx, serviceIntent)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = OneTimeWorkRequestBuilder<MovieUploadWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            WORK_UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            workRequest
        )
    }

    /**
     * Executes the pending upload pipeline cleanly inside a Mutex lock so ForegroundService & WorkManager
     * never upload duplicate copies of the same movie.
     */
    suspend fun executePendingJob(context: Context): Boolean = executeMutex.withLock {
        val appCtx = context.applicationContext
        restorePersistedStateIfNeeded(appCtx)
        var job = _jobState.value
        if (job.jobId.isBlank() ||
            job.status == UploadJobStatus.COMPLETED ||
            job.status == UploadJobStatus.CANCELLED ||
            job.status == UploadJobStatus.PAUSED
        ) {
            return true
        }

        if (!AuthRepository.isVerifiedAdmin(Firebase.auth.currentUser)) {
            publishState(
                appCtx,
                job.copy(
                    status = UploadJobStatus.FAILED,
                    errorMessage = "Sesi Admin KP PROJECT tidak aktif. Masuk kembali sebagai Admin untuk melanjutkan upload."
                )
            )
            return false
        }

        if (!isNetworkConnected(appCtx)) {
            publishState(
                appCtx,
                job.copy(
                    status = UploadJobStatus.WAITING_NETWORK,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    errorMessage = "Menunggu koneksi internet aktif untuk melanjutkan upload."
                )
            )
            return false
        }

        val queueDir = File(appCtx.filesDir, "upload_queue/${job.jobId}").apply { mkdirs() }
        val finalMp4File = File(queueDir, "prepared_stream_h264.mp4")

        try {
            // STEP 1: Inspect & ensure MP4 (H.264 + AAC) streaming-compatible file (skip if already prepared)
            if (!finalMp4File.exists() || finalMp4File.length() <= 0L) {
                val srcFile = File(job.localVideoPath)
                val srcUri = if (srcFile.exists() && srcFile.length() > 0L) {
                    Uri.fromFile(srcFile)
                } else if (job.sourceContentUri.isNotBlank()) {
                    Uri.parse(job.sourceContentUri)
                } else {
                    publishState(
                        appCtx,
                        job.copy(
                            status = UploadJobStatus.FAILED,
                            errorMessage = "File sumber video sudah tidak tersedia di perangkat."
                        )
                    )
                    return false
                }

                val inspected = VideoMediaInspector.inspectVideo(appCtx, srcUri)
                val needsTransform = !inspected.isStreamingCompatible || job.qualityOption != VideoQualityOption.ORIGINAL

                job = job.copy(
                    status = if (needsTransform) UploadJobStatus.CONVERTING else UploadJobStatus.PREPARING,
                    orientation = job.orientation.ifBlank { inspected.detectedOrientation },
                    videoMimeType = inspected.mimeType,
                    videoCodec = inspected.videoCodec,
                    audioCodec = inspected.audioCodec,
                    videoWidth = inspected.width,
                    videoHeight = inspected.height,
                    durationMs = inspected.durationMs,
                    durationLabel = inspected.formattedDuration.ifBlank {
                        if (job.orientation == MovieOrientation.PORTRAIT) "12m" else "1j 50m"
                    },
                    updatedAtMillis = System.currentTimeMillis()
                )
                publishState(appCtx, job)

                val prepResult = VideoMediaInspector.prepareStreamingSafeVideo(
                    context = appCtx,
                    sourceUri = srcUri,
                    outputFile = finalMp4File,
                    qualityOption = job.qualityOption,
                    inspection = inspected,
                    onTranscodeProgress = { pct ->
                        if (!userPausedFlag.get() && !userCancelledFlag.get()) {
                            job = _jobState.value.copy(
                                status = if (needsTransform) UploadJobStatus.CONVERTING else UploadJobStatus.PREPARING,
                                progressPercent = (pct * 0.15f).toInt().coerceIn(0, 15),
                                updatedAtMillis = System.currentTimeMillis()
                            )
                            publishState(appCtx, job)
                        }
                    }
                )

                if (prepResult.isFailure) {
                    val err = prepResult.exceptionOrNull()
                    publishState(
                        appCtx,
                        job.copy(
                            status = UploadJobStatus.FAILED,
                            errorMessage = err?.localizedMessage ?: "Format video gagal dikonversi ke MP4 (H.264/AAC)."
                        )
                    )
                    return false
                }

                val readyInfo = prepResult.getOrThrow()
                job = job.copy(
                    videoMimeType = "video/mp4",
                    videoCodec = readyInfo.videoCodec.ifBlank { "H.264" },
                    audioCodec = readyInfo.audioCodec.ifBlank { "AAC" },
                    videoWidth = readyInfo.width,
                    videoHeight = readyInfo.height,
                    durationMs = readyInfo.durationMs,
                    durationLabel = readyInfo.formattedDuration.ifBlank { job.durationLabel },
                    fileSizeBytes = finalMp4File.length(),
                    totalBytes = finalMp4File.length(),
                    updatedAtMillis = System.currentTimeMillis()
                )
                publishState(appCtx, job)
            }

            if (checkPausedOrCancelled(appCtx)) return false

            // STEP 2: Upload poster if present and not yet uploaded (resume skips already-uploaded poster!)
            if (job.posterUrl.isBlank() && job.posterLocalPath.isNotBlank()) {
                val posterFile = File(job.posterLocalPath)
                if (posterFile.exists() && posterFile.length() > 0L) {
                    val posterRes = CloudStorageUploader.uploadImageWithPath(
                        context = appCtx,
                        imageUri = Uri.fromFile(posterFile),
                        folder = "posters"
                    )
                    if (posterRes.isFailure) {
                        val err = posterRes.exceptionOrNull()
                        return handleTransferError(appCtx, job, err)
                    }
                    val (pUrl, pPath) = posterRes.getOrThrow()
                    job = job.copy(posterUrl = pUrl, posterStoragePath = pPath, updatedAtMillis = System.currentTimeMillis())
                    publishState(appCtx, job)
                }
            }

            if (checkPausedOrCancelled(appCtx)) return false

            // STEP 3: Upload trailer if present and not yet uploaded
            if (job.trailerUrl.isBlank() && job.trailerLocalPath.isNotBlank()) {
                val trailerFile = File(job.trailerLocalPath)
                if (trailerFile.exists() && trailerFile.length() > 0L) {
                    val trailerStoragePath = CloudStorageUploader.buildStoragePath("trailers", "trailer_${job.fileName}")
                    val trailerRes = CloudStorageUploader.uploadResumableVideoFile(
                        localFile = trailerFile,
                        storagePath = trailerStoragePath,
                        mimeType = "video/mp4",
                        onTaskCreated = { activeFirebaseTask = it },
                        onProgress = { pct, _, _ ->
                            val cur = _jobState.value
                            if (cur.status != UploadJobStatus.PAUSED && cur.status != UploadJobStatus.CANCELLED) {
                                publishState(appCtx, cur.copy(progressPercent = (15 + (pct * 0.05f)).toInt().coerceIn(15, 20)))
                            }
                        }
                    )
                    activeFirebaseTask = null
                    if (trailerRes.isFailure) {
                        return handleTransferError(appCtx, job, trailerRes.exceptionOrNull())
                    }
                    val tr = trailerRes.getOrThrow()
                    job = job.copy(
                        trailerUrl = tr.publicCloudUrl,
                        trailerStoragePath = tr.storagePath,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    publishState(appCtx, job)
                }
            }

            if (checkPausedOrCancelled(appCtx)) return false

            // STEP 4: Resumable main video upload to Firebase Storage (skipped if downloadUrl already acquired!)
            if (job.downloadUrl.isBlank()) {
                var lastSampleTime = System.currentTimeMillis()
                var lastSampleBytes = job.bytesTransferred
                var smoothedSpeed = 0L

                val videoPath = job.storagePath.ifBlank {
                    CloudStorageUploader.buildStoragePath("videos", job.fileName)
                }
                job = job.copy(
                    status = UploadJobStatus.UPLOADING,
                    storagePath = videoPath,
                    totalBytes = finalMp4File.length(),
                    fileSizeBytes = finalMp4File.length(),
                    updatedAtMillis = System.currentTimeMillis()
                )
                publishState(appCtx, job)

                val uploadResult = CloudStorageUploader.uploadResumableVideoFile(
                    localFile = finalMp4File,
                    storagePath = videoPath,
                    mimeType = "video/mp4",
                    resumeSessionUri = job.uploadSessionUri.ifBlank { null },
                    onTaskCreated = { activeFirebaseTask = it },
                    onSessionUri = { sessionUri ->
                        job = _jobState.value.copy(uploadSessionUri = sessionUri)
                        publishState(appCtx, job)
                    },
                    onProgress = { pct, bytesWritten, total ->
                        if (userPausedFlag.get() || userCancelledFlag.get()) return@uploadResumableVideoFile
                        val now = System.currentTimeMillis()
                        val elapsed = now - lastSampleTime
                        if (elapsed >= 650L || pct >= 99) {
                            val delta = (bytesWritten - lastSampleBytes).coerceAtLeast(0L)
                            smoothedSpeed = UploadStateCalculator.smoothSpeedBytesPerSec(smoothedSpeed, delta, elapsed)
                            lastSampleTime = now
                            lastSampleBytes = bytesWritten

                            val eta = com.example.model.TransferFormatters.calculateEtaSeconds(
                                bytesTransferred = bytesWritten,
                                totalBytes = total,
                                speedBytesPerSec = smoothedSpeed
                            )
                            job = _jobState.value.copy(
                                status = UploadJobStatus.UPLOADING,
                                progressPercent = pct.coerceIn(0, 99),
                                bytesTransferred = bytesWritten,
                                totalBytes = total,
                                speedBytesPerSec = smoothedSpeed,
                                etaSeconds = eta,
                                updatedAtMillis = now
                            )
                            publishState(appCtx, job)
                        }
                    }
                )
                activeFirebaseTask = null

                if (checkPausedOrCancelled(appCtx)) return false

                if (uploadResult.isFailure) {
                    return handleTransferError(appCtx, job, uploadResult.exceptionOrNull())
                }

                val uploaded = uploadResult.getOrThrow()
                job = job.copy(
                    downloadUrl = uploaded.publicCloudUrl,
                    storagePath = uploaded.storagePath,
                    bytesTransferred = uploaded.fileSizeBytes,
                    totalBytes = uploaded.fileSizeBytes,
                    progressPercent = 99,
                    updatedAtMillis = System.currentTimeMillis()
                )
                publishState(appCtx, job)
            }

            // STEP 5: Publish to Cloud Firestore ONLY once (`publishedMovieId` guard prevents duplicate docs)
            if (job.publishedMovieId.isBlank()) {
                job = job.copy(status = UploadJobStatus.PUBLISHING, progressPercent = 99)
                publishState(appCtx, job)

                val db = FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
                val repo = MovieRepository(db, Firebase.auth)
                val publishResult = repo.addMovie(
                    title = job.title,
                    description = job.description,
                    category = job.category,
                    posterUrl = job.posterUrl,
                    videoUrl = job.downloadUrl,
                    localFilePath = "",
                    trailerUrl = job.trailerUrl,
                    year = job.year,
                    director = job.director,
                    orientation = job.orientation,
                    storageProvider = "firebase_storage",
                    storagePath = job.storagePath,
                    posterStoragePath = job.posterStoragePath,
                    trailerStoragePath = job.trailerStoragePath,
                    videoMimeType = "video/mp4",
                    videoCodec = job.videoCodec,
                    audioCodec = job.audioCodec,
                    videoWidth = job.videoWidth,
                    videoHeight = job.videoHeight,
                    durationMs = job.durationMs,
                    durationLabel = job.durationLabel,
                    fileSizeBytes = job.fileSizeBytes,
                    publishImmediately = true
                )

                if (publishResult.isFailure) {
                    val err = publishResult.exceptionOrNull()
                    publishState(
                        appCtx,
                        job.copy(
                            status = UploadJobStatus.FAILED,
                            errorMessage = err?.localizedMessage ?: "Gagal menyimpan metadata film ke Firestore."
                        )
                    )
                    return false
                }

                val savedMovie = publishResult.getOrThrow()
                job = job.copy(publishedMovieId = savedMovie.id)
            }

            // STEP 6: Clean up temporary files & mark COMPLETED
            runCatching { queueDir.deleteRecursively() }
            job = job.copy(
                status = UploadJobStatus.COMPLETED,
                progressPercent = 100,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis()
            )
            publishState(appCtx, job)
            WorkManager.getInstance(appCtx).cancelUniqueWork(WORK_UNIQUE_NAME)
            true
        } catch (e: CancellationException) {
            if (userPausedFlag.get()) {
                val cur = _jobState.value
                publishState(appCtx, cur.copy(status = UploadJobStatus.PAUSED, speedBytesPerSec = 0L))
                false
            } else if (userCancelledFlag.get()) {
                false
            } else {
                handleTransferError(appCtx, _jobState.value, e)
            }
        } catch (e: Exception) {
            handleTransferError(appCtx, _jobState.value, e)
        }
    }

    private fun checkPausedOrCancelled(context: Context): Boolean {
        if (userCancelledFlag.get()) {
            val cur = _jobState.value
            publishState(context, cur.copy(status = UploadJobStatus.CANCELLED, speedBytesPerSec = 0L))
            return true
        }
        if (userPausedFlag.get()) {
            val cur = _jobState.value
            publishState(context, cur.copy(status = UploadJobStatus.PAUSED, speedBytesPerSec = 0L))
            return true
        }
        return false
    }

    private fun handleTransferError(context: Context, currentJob: UploadJobState, error: Throwable?): Boolean {
        if (userPausedFlag.get()) {
            publishState(context, currentJob.copy(status = UploadJobStatus.PAUSED, speedBytesPerSec = 0L))
            return false
        }
        if (userCancelledFlag.get()) {
            publishState(context, currentJob.copy(status = UploadJobStatus.CANCELLED, speedBytesPerSec = 0L))
            return false
        }
        val retryable = CloudStorageUploader.isRetryableNetworkFailure(error) || !isNetworkConnected(context)
        val newStatus = if (retryable) UploadJobStatus.WAITING_NETWORK else UploadJobStatus.FAILED
        val message = if (retryable) {
            "Koneksi terputus (${currentJob.progressPercent}%). Upload otomatis dilanjutkan dari titik terakhir saat internet kembali aktif."
        } else {
            error?.localizedMessage ?: "Gagal mengunggah film ke Firebase Cloud Storage."
        }
        publishState(
            context,
            currentJob.copy(
                status = newStatus,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = message,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
        return false
    }

    private fun publishState(context: Context, state: UploadJobState) {
        _jobState.value = state
        UploadSessionStore.saveJob(context, state)
        progressListener?.invoke(state)
    }

    private fun copyUriIntoQueueSync(context: Context, uri: Uri, destFile: File): File? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 65536)
                    output.flush()
                }
            }
            if (destFile.exists() && destFile.length() > 0L) destFile else null
        } catch (_: Exception) {
            null
        }
    }
}
