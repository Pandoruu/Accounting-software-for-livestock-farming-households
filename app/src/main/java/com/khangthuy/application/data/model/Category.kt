package com.khangthuy.application.data.model

import com.google.firebase.firestore.DocumentSnapshot

enum class TransactionType(val firestoreValue: String, val displayName: String) {
    INCOME("INCOME", "Thu"),
    EXPENSE("EXPENSE", "Chi"),
    LOSS("LOSS", "Thiệt hại");

    companion object {
        fun fromFirestore(value: String?): TransactionType =
            entries.firstOrNull { it.firestoreValue == value } ?: EXPENSE
    }
}

enum class CostGroup(val firestoreValue: String, val displayName: String) {
    FEED("FEED", "Cám / Thức ăn"),
    MEDICINE("MEDICINE", "Thuốc / Vắc-xin"),
    SEED("SEED", "Con giống"),
    SALE("SALE", "Bán sản phẩm"),
    MORTALITY("MORTALITY", "Chết / Thiệt hại"),
    OTHER("OTHER", "Phát sinh khác");

    companion object {
        fun fromFirestore(value: String?): CostGroup =
            entries.firstOrNull { it.firestoreValue == value } ?: OTHER
    }
}

enum class AnimalScope(val firestoreValue: String, val displayName: String) {
    CHICKEN_LAYER("CHICKEN_LAYER", "Gà đẻ trứng"),
    PIG_MEAT("PIG_MEAT", "Lợn thịt"),
    ALL("ALL", "Chung toàn trại");

    companion object {
        fun fromFirestore(value: String?): AnimalScope =
            entries.firstOrNull { it.firestoreValue == value } ?: ALL
    }
}

data class Category(
    val id: String = "",
    val name: String = "",
    val type: TransactionType = TransactionType.EXPENSE,
    val costGroup: CostGroup = CostGroup.OTHER,
    val animalScope: AnimalScope = AnimalScope.ALL,
    val defaultUnit: String = "Lần",
    val isSystem: Boolean = false,
    val isActive: Boolean = true,
    val sortOrder: Int = 100,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val hasPendingWrites: Boolean = false
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(80),
        "type" to type.firestoreValue,
        "costGroup" to costGroup.firestoreValue,
        "animalScope" to animalScope.firestoreValue,
        "defaultUnit" to defaultUnit.trim().ifBlank { "Lần" }.take(30),
        "isSystem" to isSystem,
        "isActive" to isActive,
        "sortOrder" to sortOrder.coerceIn(0, 10_000),
        "createdAt" to createdAt.coerceAtLeast(1L),
        "updatedAt" to updatedAt.coerceAtLeast(1L)
    )

    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): Category {
            return Category(
                id = doc.id,
                name = doc.getString("name").orEmpty(),
                type = TransactionType.fromFirestore(doc.getString("type")),
                costGroup = CostGroup.fromFirestore(doc.getString("costGroup")),
                animalScope = AnimalScope.fromFirestore(doc.getString("animalScope")),
                defaultUnit = doc.getString("defaultUnit")?.takeIf { it.isNotBlank() } ?: "Lần",
                isSystem = doc.getBoolean("isSystem") ?: false,
                isActive = doc.getBoolean("isActive") ?: true,
                sortOrder = (doc.get("sortOrder") as? Number)?.toInt() ?: 100,
                createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis(),
                hasPendingWrites = doc.metadata.hasPendingWrites()
            )
        }
    }
}
