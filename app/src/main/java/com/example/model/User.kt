package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole {
    ADMIN,
    USER;

    companion object {
        fun fromRaw(raw: String?): UserRole {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: USER
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val role: String = UserRole.USER.name,
    val joinedAt: String = "2025",
    val loginCount: Int = 1,
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class UserSession(
    val isLoggedIn: Boolean = false,
    val uid: String = "",
    val email: String = "",
    val name: String = "",
    val photoUrl: String = "",
    val role: UserRole = UserRole.USER,
    val isVerified: Boolean = false,
    val joinedAt: String = "2025",
    val loginCount: Int = 1
) {
    /**
     * Strict RBAC check:
     * Only verified kevinanugrah1092@gmail.com with ADMIN role from Firebase/Firestore has admin rights.
     */
    val isAdmin: Boolean
        get() = isLoggedIn &&
                isVerified &&
                uid.isNotBlank() &&
                role == UserRole.ADMIN &&
                email.trim().equals("kevinanugrah1092@gmail.com", ignoreCase = true)

    val isUser: Boolean
        get() = isLoggedIn && !isAdmin

    val displayName: String
        get() = if (isAdmin) "ADMIN KP PROJECT" else if (name.isNotBlank()) name else email.substringBefore("@").ifBlank { "Penonton" }
}
