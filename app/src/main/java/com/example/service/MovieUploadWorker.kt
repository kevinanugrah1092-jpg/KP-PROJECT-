package com.example.service

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.R
import com.example.model.UploadJobStatus
import com.example.util.UploadTaskCoordinator

/**
 * WorkManager backup worker constrained to NetworkType.CONNECTED so interrupted uploads
 * automatically resume when connectivity returns or the OS recreates background work.
 */
class MovieUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        runCatching { setForeground(createForegroundInfo()) }
        val completed = UploadTaskCoordinator.executePendingJob(applicationContext)
        val status = UploadTaskCoordinator.jobState.value.status
        return when {
            completed || status == UploadJobStatus.COMPLETED || status == UploadJobStatus.CANCELLED || status == UploadJobStatus.PAUSED ->
                Result.success()
            status == UploadJobStatus.WAITING_NETWORK ->
                Result.retry()
            else ->
                Result.failure()
        }
    }

    private fun createForegroundInfo(): ForegroundInfo {
        val job = UploadTaskCoordinator.jobState.value
        val pct = job.progressPercent.coerceIn(0, 100)
        val notification = NotificationCompat.Builder(applicationContext, MovieUploadForegroundService.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("KP PROJECT MOVIE — Mengunggah film...")
            .setContentText("${job.title.ifBlank { "Film" }} • Progres upload: $pct%")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                MovieUploadForegroundService.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(MovieUploadForegroundService.NOTIFICATION_ID, notification)
        }
    }
}
