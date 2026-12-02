package com.example.util

import android.content.Context
import android.net.Uri
import android.os.Build
import com.example.R
import com.example.data.AuthRepository
import com.example.model.AdminApkDistributionInfo
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Generates and retrieves a secure Firebase Storage + Firestore download link
 * for the current KP PROJECT MOVIE APK build, strictly gated to verified ADMIN KP PROJECT.
 */
object AdminApkDistributionHelper {

    private const val COLLECTION_BUILD_DISTRIBUTION = "buildDistribution"
    private const val LATEST_RELEASE_ID = "latest"

    private fun requireVerifiedAdminUid(): String {
        val currentUser = Firebase.auth.currentUser
        if (!AuthRepository.isVerifiedAdmin(currentUser)) {
            throw SecurityException(
                "Akses ditolak: Hanya akun ADMIN KP PROJECT yang berhak membuat atau melihat link download APK."
            )
        }
        return currentUser!!.uid
    }

    suspend fun fetchLatestDistributionForAdmin(
        context: Context
    ): Result<AdminApkDistributionInfo?> = withContext(Dispatchers.IO) {
        try {
            requireVerifiedAdminUid()
            val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
            val doc = db.collection(COLLECTION_BUILD_DISTRIBUTION)
                .document(LATEST_RELEASE_ID)
                .get(Source.SERVER)
                .await()

            if (!doc.exists()) {
                return@withContext Result.success(null)
            }
            val info = AdminApkDistributionInfo(
                releaseId = doc.getString("releaseId") ?: LATEST_RELEASE_ID,
                versionName = doc.getString("versionName") ?: "1.0",
                versionCode = (doc.getLong("versionCode") ?: 1L).toInt(),
                apkFileName = doc.getString("apkFileName") ?: "",
                fileSizeBytes = doc.getLong("fileSizeBytes") ?: 0L,
                storagePath = doc.getString("storagePath") ?: "",
                downloadUrl = doc.getString("downloadUrl") ?: "",
                sha256 = doc.getString("sha256") ?: "",
                generatedByName = doc.getString("generatedByName") ?: AuthRepository.ADMIN_NAME,
                updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
            )
            Result.success(info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateAndPublishCurrentApkLink(
        context: Context,
        onProgress: (percent: Int) -> Unit
    ): Result<AdminApkDistributionInfo> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            val apkPath = context.applicationInfo?.sourceDir
                ?: return@withContext Result.failure(
                    IllegalStateException("File APK aplikasi saat ini tidak ditemukan di sistem.")
                )
            val apkFile = File(apkPath)
            if (!apkFile.exists() || apkFile.length() <= 0L) {
                return@withContext Result.failure(
                    IllegalStateException("Ukuran file APK tidak valid untuk distribusi.")
                )
            }

            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val versionName = (pkgInfo.versionName ?: "1.0").take(40)
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode.toInt().coerceAtLeast(1)
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.coerceAtLeast(1)
            }
            val safeVersion = versionName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            val fileName = "kp-project-movie-v${safeVersion}-b${versionCode}.apk"
            val storagePath = "admin_builds/${System.currentTimeMillis()}_$fileName"
            val sha256Hex = computeFileSha256(apkFile)

            val storage = FirebaseStorage.getInstance()
            val ref = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType("application/vnd.android.package-archive")
                .build()

            val uploadTask = ref.putFile(Uri.fromFile(apkFile), metadata)
            uploadTask.addOnProgressListener { snap ->
                val total = snap.totalByteCount.coerceAtLeast(1L)
                val pct = ((snap.bytesTransferred * 100L) / total).toInt().coerceIn(0, 99)
                onProgress(pct)
            }
            uploadTask.await()
            val secureDownloadUrl = ref.downloadUrl.await().toString()
            onProgress(100)

            val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
            val payload = mapOf(
                "releaseId" to LATEST_RELEASE_ID,
                "versionName" to versionName,
                "versionCode" to versionCode,
                "apkFileName" to fileName,
                "fileSizeBytes" to apkFile.length(),
                "storagePath" to storagePath,
                "downloadUrl" to secureDownloadUrl,
                "sha256" to sha256Hex,
                "generatedByUid" to adminUid,
                "generatedByName" to AuthRepository.ADMIN_NAME,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection(COLLECTION_BUILD_DISTRIBUTION)
                .document(LATEST_RELEASE_ID)
                .set(payload)
                .await()

            Result.success(
                AdminApkDistributionInfo(
                    releaseId = LATEST_RELEASE_ID,
                    versionName = versionName,
                    versionCode = versionCode,
                    apkFileName = fileName,
                    fileSizeBytes = apkFile.length(),
                    storagePath = storagePath,
                    downloadUrl = secureDownloadUrl,
                    sha256 = sha256Hex,
                    generatedByName = AuthRepository.ADMIN_NAME,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Gagal membuat link download APK aman: ${e.localizedMessage ?: "Periksa koneksi & izin Firebase Storage."}",
                    e
                )
            )
        }
    }

    private fun computeFileSha256(file: File): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(32768)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }
}
