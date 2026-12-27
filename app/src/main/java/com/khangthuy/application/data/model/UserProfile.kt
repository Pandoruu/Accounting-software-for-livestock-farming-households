package com.khangthuy.application.data.model

import com.google.firebase.firestore.DocumentSnapshot
import com.khangthuy.application.data.local.CachedSession

data class UserProfile(
    val uid: String = "",
    val farmName: String = CachedSession.DEFAULT_FARM_NAME,
    val ownerName: String = "",
    val email: String = "",
    val hasSeededDefaultCategories: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "farmName" to farmName.trim().ifBlank { CachedSession.DEFAULT_FARM_NAME }.take(100),
        "ownerName" to ownerName.trim().take(100),
        "email" to email.trim().take(254),
        "hasSeededDefaultCategories" to hasSeededDefaultCategories,
        "createdAt" to createdAt.coerceAtLeast(1L),
        "updatedAt" to updatedAt.coerceAtLeast(1L)
    )

    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): UserProfile? {
            if (!doc.exists()) return null
            return UserProfile(
                uid = doc.id,
                farmName = doc.getString("farmName")?.takeIf { it.isNotBlank() }
                    ?: CachedSession.DEFAULT_FARM_NAME,
                ownerName = doc.getString("ownerName").orEmpty(),
                email = doc.getString("email").orEmpty(),
                hasSeededDefaultCategories = doc.getBoolean("hasSeededDefaultCategories") ?: false,
                createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
            )
        }
    }
}
