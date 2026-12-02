package com.example.data

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.UserSession
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

object AuthRepository {

    const val ADMIN_EMAIL = "kevinanugrah1092@gmail.com"
    const val ADMIN_NAME = "ADMIN KP PROJECT"
    private const val TAG = "Auth"
    private val RESERVED_ADMIN_NAME_REGEX = Regex("admin[\\s_\\-]*kp[\\s_\\-]*project", RegexOption.IGNORE_CASE)

    fun isReservedAdminName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return RESERVED_ADMIN_NAME_REGEX.containsMatchIn(name.trim())
    }

    fun isVerifiedAdmin(user: FirebaseUser?): Boolean {
        return user != null &&
                user.isEmailVerified &&
                user.email?.trim().equals(ADMIN_EMAIL, ignoreCase = true)
    }

    fun buildSessionFromFirebaseUser(
        user: FirebaseUser?,
        serverRole: UserRole? = null,
        customName: String? = null,
        customPhotoUrl: String? = null,
        joinedAt: String? = null,
        loginCount: Int = 1
    ): UserSession {
        if (user == null) return UserSession(isLoggedIn = false)
        val email = (user.email ?: "").trim()
        val adminVerified = isVerifiedAdmin(user)
        val resolvedRole = if (adminVerified && (serverRole == null || serverRole == UserRole.ADMIN)) {
            UserRole.ADMIN
        } else if (adminVerified) {
            UserRole.ADMIN
        } else {
            UserRole.USER
        }
        val fallbackName = email.substringBefore("@").replaceFirstChar { it.uppercase() }.ifBlank { "Penonton" }
        val displayName = if (resolvedRole == UserRole.ADMIN) {
            ADMIN_NAME
        } else {
            customName?.takeIf { it.isNotBlank() }
                ?: user.displayName?.takeIf { it.isNotBlank() }
                ?: fallbackName
        }
        val resolvedPhoto = customPhotoUrl?.takeIf { it.isNotBlank() }
            ?: user.photoUrl?.toString()?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: ""

        return UserSession(
            isLoggedIn = true,
            uid = user.uid,
            email = email,
            name = displayName,
            photoUrl = resolvedPhoto,
            role = resolvedRole,
            isVerified = user.isEmailVerified,
            joinedAt = joinedAt?.takeIf { it.isNotBlank() }
                ?: if (resolvedRole == UserRole.ADMIN) "Administrator Utama" else "2025",
            loginCount = loginCount.coerceAtLeast(1)
        )
    }

    /**
     * Synchronizes authenticated user profile and server-enforced RBAC role with Cloud Firestore.
     * Preserves user-edited displayName and photoUrl across devices and sessions.
     */
    suspend fun syncAuthenticatedUserProfile(
        db: FirebaseFirestore,
        user: FirebaseUser
    ): Result<UserSession> {
        val uid = user.uid
        val userDocPath = "users/$uid"
        return try {
            val userDocRef = db.collection("users").document(uid)
            val snapshot = userDocRef.get().await()
            val email = (user.email ?: "${uid}@users.kpprojectmovie.app").trim().take(150)
            val adminVerified = isVerifiedAdmin(user)
            val targetRole = if (adminVerified) UserRole.ADMIN.name else UserRole.USER.name
            val googlePhoto = user.photoUrl?.toString()
                ?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?.take(1000)
                ?: ""

            val existingName = snapshot.getString("displayName")
                ?.takeIf { it.isNotBlank() && (adminVerified || !isReservedAdminName(it)) }
            val existingPhoto = snapshot.getString("photoUrl")?.takeIf { it.startsWith("http", ignoreCase = true) }
            val fallbackViewerName = user.displayName
                ?.takeIf { it.isNotBlank() && !isReservedAdminName(it) }
                ?: email.substringBefore("@").ifBlank { "Penonton" }
            val resolvedName = if (adminVerified) {
                ADMIN_NAME
            } else {
                (existingName ?: fallbackViewerName).take(80)
            }
            val resolvedPhoto = (existingPhoto ?: googlePhoto).take(1000)
            val joinedLabel = snapshot.getString("joinedAt")?.takeIf { it.isNotBlank() }
                ?: if (adminVerified) {
                    "Administrator Utama"
                } else {
                    SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).format(Date()).take(40)
                }

            if (!snapshot.exists()) {
                val createMap = mapOf(
                    "userId" to uid,
                    "email" to email,
                    "displayName" to resolvedName,
                    "photoUrl" to resolvedPhoto,
                    "role" to targetRole,
                    "joinedAt" to joinedLabel,
                    "loginCount" to 1,
                    "lastActiveAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDocRef.set(createMap).await()
            } else {
                val updateMap = mapOf(
                    "email" to email,
                    "displayName" to resolvedName,
                    "photoUrl" to resolvedPhoto,
                    "role" to targetRole,
                    "joinedAt" to joinedLabel,
                    "loginCount" to FieldValue.increment(1L),
                    "lastActiveAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDocRef.update(updateMap).await()
            }

            if (adminVerified) {
                val adminRef = db.collection("admins").document(uid)
                val adminSnap = adminRef.get().await()
                if (!adminSnap.exists()) {
                    adminRef.set(
                        mapOf(
                            "uid" to uid,
                            "email" to ADMIN_EMAIL,
                            "name" to ADMIN_NAME,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    adminRef.update(
                        mapOf(
                            "email" to ADMIN_EMAIL,
                            "name" to ADMIN_NAME,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            val updatedSnap = userDocRef.get().await()
            val profile = updatedSnap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val roleFromServer = UserRole.fromRaw(profile?.role)
            Result.success(
                buildSessionFromFirebaseUser(
                    user = user,
                    serverRole = roleFromServer,
                    customName = profile?.displayName,
                    customPhotoUrl = profile?.photoUrl,
                    joinedAt = profile?.joinedAt,
                    loginCount = profile?.loginCount ?: 1
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userDocPath)
            Result.failure(e)
        }
    }

    /**
     * Updates authenticated user's own profile name and photo URL in Cloud Firestore.
     * Rules strictly disallow modifying role, userId, or createdAt.
     */
    suspend fun updateOwnProfile(
        db: FirebaseFirestore,
        uid: String,
        newName: String,
        newPhotoUrl: String?
    ): Result<Unit> {
        val path = "users/$uid"
        return try {
            val cleanName = newName.trim().take(80)
            require(cleanName.isNotBlank()) { "Nama profil tidak boleh kosong." }
            val currentUser = Firebase.auth.currentUser
            val isAdmin = isVerifiedAdmin(currentUser)
            if (!isAdmin && isReservedAdminName(cleanName)) {
                return Result.failure(IllegalArgumentException("Nama 'ADMIN KP PROJECT' hanya dapat digunakan oleh administrator resmi."))
            }
            val safeName = if (isAdmin) ADMIN_NAME else cleanName
            val safePhoto = newPhotoUrl?.trim()?.take(1000)
                ?.takeIf { it.isEmpty() || it.startsWith("http", ignoreCase = true) }

            val updates = mutableMapOf<String, Any>(
                "displayName" to safeName,
                "lastActiveAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safePhoto != null) {
                updates["photoUrl"] = safePhoto
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private val firebaseAdminAuthClient: AdminAuthClient = object : AdminAuthClient {
        private fun toSnapshot(user: FirebaseUser?): AdminAuthSnapshot? {
            if (user == null) return null
            return AdminAuthSnapshot(
                uid = user.uid,
                email = (user.email ?: "").trim(),
                isEmailVerified = user.isEmailVerified,
                providerIds = user.providerData.mapNotNull { it.providerId }.toSet()
            )
        }

        override fun currentSnapshot(): AdminAuthSnapshot? = toSnapshot(Firebase.auth.currentUser)

        override suspend fun reloadAndSnapshot(): Result<AdminAuthSnapshot?> {
            val user = Firebase.auth.currentUser ?: return Result.success(null)
            return try {
                user.reload().await()
                Result.success(toSnapshot(Firebase.auth.currentUser))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(mapFirebasePasswordError(e))
            }
        }

        override suspend fun reauthenticateWithGoogle(activity: Activity?, expectedEmail: String): Result<Unit> {
            val user = Firebase.auth.currentUser
                ?: return Result.failure(
                    AdminPasswordException(
                        AdminAuthFailureReason.UNAUTHORIZED,
                        "Sesi login Admin tidak ditemukan."
                    )
                )
            if (activity == null) {
                return Result.failure(
                    AdminPasswordException(
                        AdminAuthFailureReason.NETWORK_OR_UNKNOWN,
                        "Konteks layar tidak tersedia untuk verifikasi ulang Google."
                    )
                )
            }
            val clientId = try {
                activity.getString(R.string.default_web_client_id)
            } catch (_: Exception) {
                return Result.failure(
                    AdminPasswordException(
                        AdminAuthFailureReason.NETWORK_OR_UNKNOWN,
                        "Konfigurasi Google Sign-In belum tersedia."
                    )
                )
            }
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            return try {
                val credentialManager = CredentialManager.create(activity)
                val cred = credentialManager.getCredential(activity, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleIdCred = GoogleIdTokenCredential.createFrom(cred.data)
                    if (!googleIdCred.id.trim().equals(expectedEmail.trim(), ignoreCase = true)) {
                        return Result.failure(
                            AdminPasswordException(
                                AdminAuthFailureReason.GOOGLE_ACCOUNT_MISMATCH,
                                "Akun Google yang dipilih tidak cocok dengan identitas resmi ADMIN KP PROJECT."
                            )
                        )
                    }
                    val googleAuthCred = GoogleAuthProvider.getCredential(googleIdCred.idToken, null)
                    user.reauthenticate(googleAuthCred).await()
                    user.reload().await()
                    Result.success(Unit)
                } else {
                    Result.failure(
                        AdminPasswordException(
                            AdminAuthFailureReason.GOOGLE_ACCOUNT_MISMATCH,
                            "Kredensial Google tidak valid untuk verifikasi admin."
                        )
                    )
                }
            } catch (_: GetCredentialCancellationException) {
                Result.failure(
                    AdminPasswordException(
                        AdminAuthFailureReason.GOOGLE_CANCELLED,
                        "Verifikasi ulang Google dibatalkan. Perubahan password tidak diproses."
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(mapFirebasePasswordError(e))
            }
        }

        override suspend fun linkEmailPassword(email: String, newPassword: String): Result<Unit> {
            val user = Firebase.auth.currentUser
                ?: return Result.failure(
                    AdminPasswordException(AdminAuthFailureReason.UNAUTHORIZED, "Sesi login Admin tidak ditemukan.")
                )
            return try {
                val credential = EmailAuthProvider.getCredential(email, newPassword)
                user.linkWithCredential(credential).await()
                user.reload().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(mapFirebasePasswordError(e))
            }
        }

        override suspend fun reauthenticateWithEmailPassword(email: String, currentPassword: String): Result<Unit> {
            val user = Firebase.auth.currentUser
                ?: return Result.failure(
                    AdminPasswordException(AdminAuthFailureReason.UNAUTHORIZED, "Sesi login Admin tidak ditemukan.")
                )
            return try {
                val credential = EmailAuthProvider.getCredential(email, currentPassword)
                user.reauthenticate(credential).await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(mapFirebasePasswordError(e))
            }
        }

        override suspend fun updatePassword(newPassword: String): Result<Unit> {
            val user = Firebase.auth.currentUser
                ?: return Result.failure(
                    AdminPasswordException(AdminAuthFailureReason.UNAUTHORIZED, "Sesi login Admin tidak ditemukan.")
                )
            return try {
                user.updatePassword(newPassword).await()
                user.reload().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(mapFirebasePasswordError(e))
            }
        }
    }

    private val adminPasswordService = AdminPasswordService(firebaseAdminAuthClient)

    private fun mapFirebasePasswordError(e: Exception): AdminPasswordException {
        return when (e) {
            is AdminPasswordException -> e
            is FirebaseAuthWeakPasswordException -> AdminPasswordException(
                AdminAuthFailureReason.WEAK_PASSWORD,
                "Password baru terlalu lemah. Gunakan minimal 8 karakter dengan kombinasi huruf dan angka."
            )
            is FirebaseAuthRecentLoginRequiredException -> AdminPasswordException(
                AdminAuthFailureReason.REQUIRES_RECENT_LOGIN,
                "Diperlukan verifikasi ulang Google terbaru sebelum mengubah kredensial Admin."
            )
            is FirebaseAuthInvalidCredentialsException -> AdminPasswordException(
                AdminAuthFailureReason.WRONG_CURRENT_PASSWORD,
                "Password saat ini salah atau kredensial tidak valid."
            )
            is FirebaseAuthUserCollisionException -> when (e.errorCode) {
                "ERROR_PROVIDER_ALREADY_LINKED" -> AdminPasswordException(
                    AdminAuthFailureReason.PROVIDER_ALREADY_LINKED,
                    "Metode Email/Password sudah tertaut ke akun Admin."
                )
                else -> AdminPasswordException(
                    AdminAuthFailureReason.EMAIL_ALREADY_IN_USE,
                    "Email Admin sudah terhubung pada kredensial lain di Firebase Authentication."
                )
            }
            is FirebaseAuthException -> when (e.errorCode) {
                "ERROR_PROVIDER_ALREADY_LINKED" -> AdminPasswordException(
                    AdminAuthFailureReason.PROVIDER_ALREADY_LINKED,
                    "Metode Email/Password sudah tertaut ke akun Admin."
                )
                "ERROR_CREDENTIAL_ALREADY_IN_USE", "ERROR_EMAIL_ALREADY_IN_USE" -> AdminPasswordException(
                    AdminAuthFailureReason.EMAIL_ALREADY_IN_USE,
                    "Email Admin sudah digunakan oleh metode autentikasi lain."
                )
                "ERROR_USER_MISMATCH" -> AdminPasswordException(
                    AdminAuthFailureReason.GOOGLE_ACCOUNT_MISMATCH,
                    "Akun Google yang digunakan untuk verifikasi tidak cocok dengan akun Admin yang aktif."
                )
                "ERROR_OPERATION_NOT_ALLOWED" -> AdminPasswordException(
                    AdminAuthFailureReason.OPERATION_NOT_ALLOWED,
                    "Penyedia Email/Password belum diaktifkan di Firebase Authentication Console."
                )
                "ERROR_REQUIRES_RECENT_LOGIN" -> AdminPasswordException(
                    AdminAuthFailureReason.REQUIRES_RECENT_LOGIN,
                    "Sesi keamanan memerlukan verifikasi ulang Google sebelum memproses password."
                )
                "ERROR_TOO_MANY_REQUESTS" -> AdminPasswordException(
                    AdminAuthFailureReason.TOO_MANY_REQUESTS,
                    "Terlalu banyak percobaan. Silakan tunggu beberapa menit sebelum mencoba lagi."
                )
                else -> AdminPasswordException(
                    AdminAuthFailureReason.NETWORK_OR_UNKNOWN,
                    "Gagal memproses autentikasi password Admin (${e.errorCode})."
                )
            }
            else -> AdminPasswordException(
                AdminAuthFailureReason.NETWORK_OR_UNKNOWN,
                "Terjadi kesalahan koneksi saat memproses kredensial Admin."
            )
        }
    }

    suspend fun inspectAdminCredentialStatus(): Result<AdminCredentialStatus> =
        adminPasswordService.inspectCredentialStatus()

    /**
     * Admin-only first-time Firebase password setup via Google reauthentication + EmailAuthProvider linking.
     */
    suspend fun createInitialAdminPassword(
        activity: Activity?,
        newPassword: String,
        confirmPassword: String
    ): Result<AdminCredentialStatus> =
        adminPasswordService.createInitialPassword(activity, newPassword, confirmPassword)

    /**
     * Admin-only password change using current password or Google reauthentication.
     * Never logs, prints, or stores any password in Firestore or local storage.
     */
    suspend fun changeAdminPassword(
        activity: Activity?,
        verificationMethod: PasswordVerificationMethod,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ): Result<AdminCredentialStatus> =
        adminPasswordService.changePassword(
            activity = activity,
            verificationMethod = verificationMethod,
            currentPassword = currentPassword,
            newPassword = newPassword,
            confirmPassword = confirmPassword
        )

    /**
     * Silent auto sign-in on startup via Jetpack Credential Manager (GetGoogleIdOption).
     */
    fun attemptAutoSignIn(
        context: Context,
        credentialManager: CredentialManager,
        onAuthSuccess: () -> Unit,
        onUnauthenticated: () -> Unit,
        scope: CoroutineScope
    ) {
        if (Firebase.auth.currentUser != null) {
            onAuthSuccess()
            return
        }
        val clientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            onUnauthenticated()
            return
        }
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        scope.launch {
            try {
                val cred = credentialManager.getCredential(context, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    onAuthSuccess()
                } else {
                    onUnauthenticated()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onUnauthenticated()
            }
        }
    }

    /**
     * Interactive Google Sign-In via Jetpack Credential Manager (GetSignInWithGoogleOption).
     */
    fun onGoogleSignInClicked(
        context: Context,
        credentialManager: CredentialManager,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit,
        scope: CoroutineScope,
        onAuthCancelled: () -> Unit = {}
    ) {
        val clientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            onAuthError("Konfigurasi Google Sign-In belum tersedia.")
            return
        }
        val activity = context as? Activity
        if (activity == null) {
            onAuthError("Konteks aktivitas tidak tersedia untuk autentikasi.")
            return
        }

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        scope.launch {
            try {
                val cred = credentialManager.getCredential(activity, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    onAuthSuccess()
                } else {
                    onAuthError("Tipe kredensial tidak dikenali.")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                onAuthCancelled()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Google Sign-In failed", e)
                onAuthError(e.localizedMessage ?: "Gagal masuk dengan akun Google.")
            }
        }
    }

    /**
     * Safe sign-out clearing Credential Manager state inside NonCancellable before FirebaseAuth.signOut().
     */
    fun signOut(
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        onCleanupBeforeSignOut: suspend () -> Unit = {},
        onSignOutComplete: () -> Unit = {}
    ) {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    onCleanupBeforeSignOut()
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    Firebase.auth.signOut()
                    onSignOutComplete()
                }
            }
        }
    }
}
