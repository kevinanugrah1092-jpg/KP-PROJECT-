package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

data class AdminCredentialStatus(
    val isAdminVerified: Boolean = false,
    val hasGoogleProvider: Boolean = false,
    val hasPasswordProvider: Boolean = false,
    val isChecking: Boolean = false
) {
    val requiresFirstTimeSetup: Boolean
        get() = isAdminVerified && !hasPasswordProvider
}

enum class PasswordVerificationMethod {
    CURRENT_PASSWORD,
    GOOGLE_REAUTH
}

enum class AdminAuthFailureReason {
    UNAUTHORIZED,
    INVALID_INPUT,
    WRONG_CURRENT_PASSWORD,
    WEAK_PASSWORD,
    REQUIRES_RECENT_LOGIN,
    PROVIDER_ALREADY_LINKED,
    EMAIL_ALREADY_IN_USE,
    GOOGLE_ACCOUNT_MISMATCH,
    GOOGLE_CANCELLED,
    OPERATION_NOT_ALLOWED,
    TOO_MANY_REQUESTS,
    NETWORK_OR_UNKNOWN
}

class AdminPasswordException(
    val reason: AdminAuthFailureReason,
    override val message: String
) : Exception(message)

data class AdminAuthSnapshot(
    val uid: String,
    val email: String,
    val isEmailVerified: Boolean,
    val providerIds: Set<String>
) {
    val hasGoogleProvider: Boolean get() = providerIds.contains("google.com")
    val hasPasswordProvider: Boolean get() = providerIds.contains("password")
}

interface AdminAuthClient {
    fun currentSnapshot(): AdminAuthSnapshot?
    suspend fun reloadAndSnapshot(): Result<AdminAuthSnapshot?>
    suspend fun reauthenticateWithGoogle(activity: Activity?, expectedEmail: String): Result<Unit>
    suspend fun linkEmailPassword(email: String, newPassword: String): Result<Unit>
    suspend fun reauthenticateWithEmailPassword(email: String, currentPassword: String): Result<Unit>
    suspend fun updatePassword(newPassword: String): Result<Unit>
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class AdminPasswordService(
    private val client: AdminAuthClient
) {
    companion object {
        const val MIN_PASSWORD_LENGTH = 8
    }

    fun isSnapshotVerifiedAdmin(snapshot: AdminAuthSnapshot?): Boolean {
        return snapshot != null &&
            snapshot.isEmailVerified &&
            snapshot.email.trim().equals(AuthRepository.ADMIN_EMAIL, ignoreCase = true)
    }

    fun validateNewPassword(newPassword: String, confirmPassword: String): String? {
        if (newPassword.length < MIN_PASSWORD_LENGTH) {
            return "Password baru minimal $MIN_PASSWORD_LENGTH karakter."
        }
        if (newPassword.any { it.isWhitespace() }) {
            return "Password baru tidak boleh mengandung spasi."
        }
        if (!newPassword.any { it.isLetter() } || !newPassword.any { it.isDigit() }) {
            return "Password baru wajib mengombinasikan huruf dan angka."
        }
        if (newPassword != confirmPassword) {
            return "Konfirmasi password baru tidak cocok."
        }
        return null
    }

    suspend fun inspectCredentialStatus(): Result<AdminCredentialStatus> {
        val current = client.currentSnapshot()
        if (!isSnapshotVerifiedAdmin(current)) {
            return Result.failure(
                AdminPasswordException(
                    AdminAuthFailureReason.UNAUTHORIZED,
                    "Akses ditolak: Hanya akun ADMIN KP PROJECT yang terverifikasi."
                )
            )
        }
        val reloadedResult = client.reloadAndSnapshot()
        val snapshot = reloadedResult.getOrElse { current }
        if (!isSnapshotVerifiedAdmin(snapshot) || snapshot == null) {
            return Result.failure(
                AdminPasswordException(
                    AdminAuthFailureReason.UNAUTHORIZED,
                    "Identitas ADMIN KP PROJECT tidak dapat diverifikasi."
                )
            )
        }
        return Result.success(
            AdminCredentialStatus(
                isAdminVerified = true,
                hasGoogleProvider = snapshot.hasGoogleProvider,
                hasPasswordProvider = snapshot.hasPasswordProvider,
                isChecking = false
            )
        )
    }

    /**
     * Links an Email/Password credential to an existing Google-signed-in Admin account
     * after verifying admin identity via Google reauthentication.
     * Preserves the existing Google provider, UID, and ADMIN role.
     */
    suspend fun createInitialPassword(
        activity: Activity?,
        newPassword: String,
        confirmPassword: String
    ): Result<AdminCredentialStatus> {
        val initial = client.currentSnapshot()
        if (!isSnapshotVerifiedAdmin(initial)) {
            return Result.failure(
                AdminPasswordException(
                    AdminAuthFailureReason.UNAUTHORIZED,
                    "Akses ditolak: Hanya akun ADMIN KP PROJECT yang diizinkan membuat password."
                )
            )
        }

        val validationError = validateNewPassword(newPassword, confirmPassword)
        if (validationError != null) {
            return Result.failure(AdminPasswordException(AdminAuthFailureReason.INVALID_INPUT, validationError))
        }

        val preStatus = inspectCredentialStatus().getOrElse { err ->
            return Result.failure(err)
        }
        if (preStatus.hasPasswordProvider) {
            return Result.failure(
                AdminPasswordException(
                    AdminAuthFailureReason.PROVIDER_ALREADY_LINKED,
                    "Password Firebase sudah pernah dibuat untuk akun Admin. Silakan gunakan menu Ganti Password."
                )
            )
        }

        // Verify admin identity with Google reauthentication before linking Email/Password
        val reauthResult = client.reauthenticateWithGoogle(activity, AuthRepository.ADMIN_EMAIL)
        if (reauthResult.isFailure) {
            return Result.failure(reauthResult.exceptionOrNull() ?: AdminPasswordException(
                AdminAuthFailureReason.REQUIRES_RECENT_LOGIN,
                "Verifikasi ulang akun Google Admin diperlukan sebelum membuat password."
            ))
        }

        val linkResult = client.linkEmailPassword(AuthRepository.ADMIN_EMAIL, newPassword)
        if (linkResult.isFailure) {
            val err = linkResult.exceptionOrNull()
            if (err is AdminPasswordException && err.reason == AdminAuthFailureReason.PROVIDER_ALREADY_LINKED) {
                inspectCredentialStatus()
            }
            return Result.failure(err ?: AdminPasswordException(
                AdminAuthFailureReason.NETWORK_OR_UNKNOWN,
                "Gagal menautkan password ke akun Admin."
            ))
        }

        return verifyAdminPreservedAfterMutation()
    }

    /**
     * Changes an already-linked Admin Firebase password.
     * Supports verification by current password (with automatic Google reauth fallback on recent-login error)
     * or direct Google reauthentication.
     */
    suspend fun changePassword(
        activity: Activity?,
        verificationMethod: PasswordVerificationMethod,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ): Result<AdminCredentialStatus> {
        val initial = client.currentSnapshot()
        if (!isSnapshotVerifiedAdmin(initial)) {
            return Result.failure(
                AdminPasswordException(
                    AdminAuthFailureReason.UNAUTHORIZED,
                    "Akses ditolak: Hanya akun ADMIN KP PROJECT yang diizinkan mengganti password."
                )
            )
        }

        val preStatus = inspectCredentialStatus().getOrElse { err ->
            return Result.failure(err)
        }
        if (!preStatus.hasPasswordProvider) {
            return Result.failure(
                AdminPasswordException(
                    AdminAuthFailureReason.INVALID_INPUT,
                    "Akun Admin belum memiliki password Firebase. Silakan buat password pertama terlebih dahulu."
                )
            )
        }

        if (verificationMethod == PasswordVerificationMethod.CURRENT_PASSWORD) {
            if (currentPassword.isEmpty()) {
                return Result.failure(
                    AdminPasswordException(AdminAuthFailureReason.INVALID_INPUT, "Password saat ini wajib diisi.")
                )
            }
            if (newPassword == currentPassword) {
                return Result.failure(
                    AdminPasswordException(
                        AdminAuthFailureReason.INVALID_INPUT,
                        "Password baru harus berbeda dari password saat ini."
                    )
                )
            }
        }

        val validationError = validateNewPassword(newPassword, confirmPassword)
        if (validationError != null) {
            return Result.failure(AdminPasswordException(AdminAuthFailureReason.INVALID_INPUT, validationError))
        }

        var verifiedWithGoogle = false
        when (verificationMethod) {
            PasswordVerificationMethod.CURRENT_PASSWORD -> {
                val reauthRes = client.reauthenticateWithEmailPassword(AuthRepository.ADMIN_EMAIL, currentPassword)
                if (reauthRes.isFailure) {
                    val err = reauthRes.exceptionOrNull()
                    if (err is AdminPasswordException && err.reason == AdminAuthFailureReason.REQUIRES_RECENT_LOGIN) {
                        val googleFallback = client.reauthenticateWithGoogle(activity, AuthRepository.ADMIN_EMAIL)
                        if (googleFallback.isFailure) {
                            return Result.failure(googleFallback.exceptionOrNull() ?: err)
                        }
                        verifiedWithGoogle = true
                    } else {
                        return Result.failure(err ?: AdminPasswordException(
                            AdminAuthFailureReason.WRONG_CURRENT_PASSWORD,
                            "Verifikasi password saat ini gagal."
                        ))
                    }
                }
            }

            PasswordVerificationMethod.GOOGLE_REAUTH -> {
                val googleRes = client.reauthenticateWithGoogle(activity, AuthRepository.ADMIN_EMAIL)
                if (googleRes.isFailure) {
                    return Result.failure(googleRes.exceptionOrNull() ?: AdminPasswordException(
                        AdminAuthFailureReason.REQUIRES_RECENT_LOGIN,
                        "Autentikasi ulang Google diperlukan sebelum mengganti password."
                    ))
                }
                verifiedWithGoogle = true
            }
        }

        var updateRes = client.updatePassword(newPassword)
        if (updateRes.isFailure) {
            val err = updateRes.exceptionOrNull()
            if (!verifiedWithGoogle &&
                err is AdminPasswordException &&
                err.reason == AdminAuthFailureReason.REQUIRES_RECENT_LOGIN
            ) {
                val googleFallback = client.reauthenticateWithGoogle(activity, AuthRepository.ADMIN_EMAIL)
                if (googleFallback.isFailure) {
                    return Result.failure(googleFallback.exceptionOrNull() ?: err)
                }
                updateRes = client.updatePassword(newPassword)
            }
        }

        if (updateRes.isFailure) {
            return Result.failure(updateRes.exceptionOrNull() ?: AdminPasswordException(
                AdminAuthFailureReason.NETWORK_OR_UNKNOWN,
                "Gagal memperbarui password akun Admin."
            ))
        }

        return verifyAdminPreservedAfterMutation()
    }

    private suspend fun verifyAdminPreservedAfterMutation(): Result<AdminCredentialStatus> {
        val after = client.reloadAndSnapshot().getOrElse { client.currentSnapshot() }
        if (!isSnapshotVerifiedAdmin(after) || after == null) {
            return Result.failure(
                AdminPasswordException(
                    AdminAuthFailureReason.UNAUTHORIZED,
                    "Status verifikasi akun Admin berubah tidak terduga. Silakan login ulang dengan Google."
                )
            )
        }
        return Result.success(
            AdminCredentialStatus(
                isAdminVerified = true,
                hasGoogleProvider = after.hasGoogleProvider,
                hasPasswordProvider = after.hasPasswordProvider,
                isChecking = false
            )
        )
    }
}
