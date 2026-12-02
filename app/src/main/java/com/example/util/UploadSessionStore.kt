package com.example.util

import android.content.Context
import com.example.model.MovieCategories
import com.example.model.MovieOrientation
import com.example.model.UploadJobState
import com.example.model.UploadJobStatus
import com.example.model.VideoQualityOption
import org.json.JSONObject

/**
 * Pure JVM helpers for deduplicating upload jobs and smoothing upload speed / ETA calculations.
 */
object UploadStateCalculator {

    fun buildFingerprint(fileName: String, fileSizeBytes: Long, title: String, quality: VideoQualityOption): String {
        val cleanName = fileName.trim().lowercase()
        val cleanTitle = title.trim().lowercase()
        return "${cleanName}|${fileSizeBytes}|${cleanTitle}|${quality.name}"
    }

    fun shouldReuseExistingJob(existing: UploadJobState?, newFingerprint: String): Boolean {
        if (existing == null || existing.jobId.isBlank()) return false
        if (existing.contentFingerprint != newFingerprint) return false
        return existing.status == UploadJobStatus.PAUSED ||
                existing.status == UploadJobStatus.WAITING_NETWORK ||
                existing.status == UploadJobStatus.FAILED ||
                existing.status.isActiveTransfer
    }

    fun smoothSpeedBytesPerSec(
        previousSpeed: Long,
        deltaBytes: Long,
        deltaMillis: Long
    ): Long {
        if (deltaBytes <= 0L || deltaMillis <= 0L) return previousSpeed
        val instant = (deltaBytes * 1000L) / deltaMillis.coerceAtLeast(1L)
        return if (previousSpeed <= 0L) {
            instant
        } else {
            ((previousSpeed * 7L) + (instant * 3L)) / 10L
        }
    }
}

/**
 * Persists active/paused/interrupted upload job state across app backgrounding and process restarts.
 */
object UploadSessionStore {

    private const val PREFS_NAME = "kp_upload_session_store"
    private const val KEY_ACTIVE_JOB_JSON = "active_upload_job_json"

    fun saveJob(context: Context, state: UploadJobState) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = JSONObject().apply {
            put("jobId", state.jobId)
            put("title", state.title)
            put("description", state.description)
            put("category", state.category)
            put("year", state.year)
            put("director", state.director)
            put("orientation", state.orientation)
            put("localVideoPath", state.localVideoPath)
            put("sourceContentUri", state.sourceContentUri)
            put("posterLocalPath", state.posterLocalPath)
            put("trailerLocalPath", state.trailerLocalPath)
            put("qualityOption", state.qualityOption.name)
            put("fileName", state.fileName)
            put("contentFingerprint", state.contentFingerprint)
            put("status", state.status.name)
            put("progressPercent", state.progressPercent)
            put("bytesTransferred", state.bytesTransferred)
            put("totalBytes", state.totalBytes)
            put("speedBytesPerSec", state.speedBytesPerSec)
            put("etaSeconds", state.etaSeconds)
            put("storagePath", state.storagePath)
            put("posterStoragePath", state.posterStoragePath)
            put("trailerStoragePath", state.trailerStoragePath)
            put("uploadSessionUri", state.uploadSessionUri)
            put("downloadUrl", state.downloadUrl)
            put("posterUrl", state.posterUrl)
            put("trailerUrl", state.trailerUrl)
            put("videoMimeType", state.videoMimeType)
            put("videoCodec", state.videoCodec)
            put("audioCodec", state.audioCodec)
            put("videoWidth", state.videoWidth)
            put("videoHeight", state.videoHeight)
            put("durationMs", state.durationMs)
            put("durationLabel", state.durationLabel)
            put("fileSizeBytes", state.fileSizeBytes)
            put("publishedMovieId", state.publishedMovieId)
            put("errorMessage", state.errorMessage ?: "")
            put("updatedAtMillis", state.updatedAtMillis)
        }
        prefs.edit().putString(KEY_ACTIVE_JOB_JSON, json.toString()).apply()
    }

    fun loadJob(context: Context): UploadJobState? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ACTIVE_JOB_JSON, null) ?: return null
        return try {
            val json = JSONObject(raw)
            val statusStr = json.optString("status", UploadJobStatus.IDLE.name)
            val status = runCatching { UploadJobStatus.valueOf(statusStr) }.getOrDefault(UploadJobStatus.IDLE)
            val qualityStr = json.optString("qualityOption", VideoQualityOption.ORIGINAL.name)
            val quality = runCatching { VideoQualityOption.valueOf(qualityStr) }.getOrDefault(VideoQualityOption.ORIGINAL)

            UploadJobState(
                jobId = json.optString("jobId", ""),
                title = json.optString("title", ""),
                description = json.optString("description", ""),
                category = json.optString("category", MovieCategories.ACTION),
                year = json.optInt("year", 2025),
                director = json.optString("director", "KP PROJECT"),
                orientation = json.optString("orientation", MovieOrientation.LANDSCAPE),
                localVideoPath = json.optString("localVideoPath", ""),
                sourceContentUri = json.optString("sourceContentUri", ""),
                posterLocalPath = json.optString("posterLocalPath", ""),
                trailerLocalPath = json.optString("trailerLocalPath", ""),
                qualityOption = quality,
                fileName = json.optString("fileName", ""),
                contentFingerprint = json.optString("contentFingerprint", ""),
                status = status,
                progressPercent = json.optInt("progressPercent", 0),
                bytesTransferred = json.optLong("bytesTransferred", 0L),
                totalBytes = json.optLong("totalBytes", 0L),
                speedBytesPerSec = json.optLong("speedBytesPerSec", 0L),
                etaSeconds = json.optLong("etaSeconds", -1L),
                storagePath = json.optString("storagePath", ""),
                posterStoragePath = json.optString("posterStoragePath", ""),
                trailerStoragePath = json.optString("trailerStoragePath", ""),
                uploadSessionUri = json.optString("uploadSessionUri", ""),
                downloadUrl = json.optString("downloadUrl", ""),
                posterUrl = json.optString("posterUrl", ""),
                trailerUrl = json.optString("trailerUrl", ""),
                videoMimeType = json.optString("videoMimeType", "video/mp4"),
                videoCodec = json.optString("videoCodec", "H.264"),
                audioCodec = json.optString("audioCodec", "AAC"),
                videoWidth = json.optInt("videoWidth", 0),
                videoHeight = json.optInt("videoHeight", 0),
                durationMs = json.optLong("durationMs", 0L),
                durationLabel = json.optString("durationLabel", ""),
                fileSizeBytes = json.optLong("fileSizeBytes", 0L),
                publishedMovieId = json.optString("publishedMovieId", ""),
                errorMessage = json.optString("errorMessage", "").ifBlank { null },
                updatedAtMillis = json.optLong("updatedAtMillis", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clearJob(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_ACTIVE_JOB_JSON).apply()
    }
}
