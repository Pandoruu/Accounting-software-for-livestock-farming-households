package com.khangthuy.application.data.model

import com.google.firebase.firestore.DocumentSnapshot

enum class AnimalType(val firestoreValue: String, val displayName: String, val unitLabel: String) {
    CHICKEN_LAYER("CHICKEN_LAYER", "Gà đẻ trứng", "con"),
    PIG_MEAT("PIG_MEAT", "Lợn thịt", "con"),
    OTHER("OTHER", "Vật nuôi khác", "con");

    companion object {
        fun fromFirestore(value: String?): AnimalType =
            entries.firstOrNull { it.firestoreValue == value } ?: OTHER
    }
}

enum class FlockStatus(val firestoreValue: String, val displayName: String) {
    ACTIVE("ACTIVE", "Đang nuôi"),
    COMPLETED("COMPLETED", "Đã xuất chuồng");

    companion object {
        fun fromFirestore(value: String?): FlockStatus =
            entries.firstOrNull { it.firestoreValue == value } ?: ACTIVE
    }
}

data class Flock(
    val id: String = "",
    val name: String = "",
    val animalType: AnimalType = AnimalType.CHICKEN_LAYER,
    val seedPricePerHead: Long = 0L,
    val initialQuantity: Int = 1,
    val currentQuantity: Int = 1,
    val startDate: Long = System.currentTimeMillis(),
    val status: FlockStatus = FlockStatus.ACTIVE,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val hasPendingWrites: Boolean = false
) {
    val totalSeedCost: Long
        get() = seedPricePerHead * initialQuantity.toLong()

    val survivalRatePercent: Int
        get() = if (initialQuantity <= 0) 0 else ((currentQuantity * 100.0) / initialQuantity).toInt().coerceIn(0, 100)

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(100),
        "animalType" to animalType.firestoreValue,
        "seedPricePerHead" to seedPricePerHead.coerceIn(0L, 1_000_000_000L),
        "initialQuantity" to initialQuantity.coerceIn(1, 1_000_000),
        "currentQuantity" to currentQuantity.coerceIn(0, 1_000_000),
        "startDate" to startDate.coerceAtLeast(1L),
        "status" to status.firestoreValue,
        "note" to note.trim().take(500),
        "createdAt" to createdAt.coerceAtLeast(1L),
        "updatedAt" to updatedAt.coerceAtLeast(1L)
    )

    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): Flock {
            return Flock(
                id = doc.id,
                name = doc.getString("name").orEmpty(),
                animalType = AnimalType.fromFirestore(doc.getString("animalType")),
                seedPricePerHead = (doc.get("seedPricePerHead") as? Number)?.toLong() ?: 0L,
                initialQuantity = (doc.get("initialQuantity") as? Number)?.toInt() ?: 1,
                currentQuantity = (doc.get("currentQuantity") as? Number)?.toInt() ?: 0,
                startDate = doc.getLong("startDate") ?: System.currentTimeMillis(),
                status = FlockStatus.fromFirestore(doc.getString("status")),
                note = doc.getString("note").orEmpty(),
                createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis(),
                hasPendingWrites = doc.metadata.hasPendingWrites()
            )
        }
    }
}
