package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.model.TransferFormatters
import com.example.model.UploadJobState
import com.example.model.UploadJobStatus
import com.example.util.UploadTaskCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service (dataSync) keeping Admin film upload active while switching apps or locking the screen,
 * showing persistent live progress and tap-to-return action into the Admin Dashboard.
 */
class MovieUploadForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "kp_project_upload_channel"
        const val NOTIFICATION_ID = 4092
        const val ACTION_START_OR_RESUME = "com.example.action.START_OR_RESUME_UPLOAD"
        const val EXTRA_OPEN_ADMIN_UPLOAD = "extra_open_admin_upload"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeRunnerJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        registerConnectivityWatcher()
        UploadTaskCoordinator.setForegroundProgressObserver { state ->
            updateNotificationForState(state)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val initial = UploadTaskCoordinator.jobState.value
        val notification = buildNotification(initial)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (activeRunnerJob == null || activeRunnerJob?.isActive != true) {
            activeRunnerJob = serviceScope.launch {
                UploadTaskCoordinator.executePendingJob(applicationContext)
                val finalState = UploadTaskCoordinator.jobState.value
                if (!finalState.status.isActiveTransfer && finalState.status != UploadJobStatus.WAITING_NETWORK) {
                    updateNotificationForState(finalState)
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        UploadTaskCoordinator.setForegroundProgressObserver(null)
        unregisterConnectivityWatcher()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun registerConnectivityWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val cur = UploadTaskCoordinator.jobState.value
                if (cur.status == UploadJobStatus.WAITING_NETWORK) {
                    UploadTaskCoordinator.resumeUpload(applicationContext)
                }
            }
        }
        networkCallback = callback
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(req, callback) }
    }

    private fun unregisterConnectivityWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        networkCallback?.let { cb -> runCatching { cm.unregisterNetworkCallback(cb) } }
        networkCallback = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "KP PROJECT Upload Film",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progres unggahan film Admin ke Firebase Cloud Storage"
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun updateNotificationForState(state: UploadJobState) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(state))
    }

    private fun buildNotification(state: UploadJobState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ADMIN_UPLOAD, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val movieLabel = state.title.ifBlank { "Film KP PROJECT" }
        val pct = state.progressPercent.coerceIn(0, 100)
        val contentTitle = when (state.status) {
            UploadJobStatus.COMPLETED -> "KP PROJECT MOVIE — Upload Selesai"
            UploadJobStatus.FAILED -> "KP PROJECT MOVIE — Upload Gagal"
            UploadJobStatus.PAUSED -> "KP PROJECT MOVIE — Upload Dijeda ($pct%)"
            UploadJobStatus.WAITING_NETWORK -> "KP PROJECT MOVIE — Menunggu Internet ($pct%)"
            UploadJobStatus.CANCELLED -> "KP PROJECT MOVIE — Upload Dibatalkan"
            else -> "KP PROJECT MOVIE — Sedang mengunggah film..."
        }
        val speedSuffix = if (state.speedBytesPerSec > 0L) " • ${TransferFormatters.formatSpeed(state.speedBytesPerSec)}" else ""
        val contentText = when (state.status) {
            UploadJobStatus.COMPLETED -> "'$movieLabel' sudah tayang di katalog pengguna."
            UploadJobStatus.FAILED -> state.errorMessage ?: "Gagal mengunggah '$movieLabel'."
            else -> "$movieLabel • Progres upload: $pct%$speedSuffix"
        }

        val ongoing = state.status.isActiveTransfer || state.status == UploadJobStatus.WAITING_NETWORK
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .apply {
                if (state.status.isActiveTransfer) {
                    setProgress(100, pct, state.status == UploadJobStatus.PREPARING)
                } else {
                    setProgress(0, 0, false)
                }
            }
            .build()
    }
}
