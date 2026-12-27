package com.khangthuy.application.data.model

import com.google.firebase.firestore.DocumentSnapshot

data class LossSnapshot(
    val seedPricePerHead: Long = 0L,
    val totalFeedBefore: Long = 0L,
    val totalMedicineBefore: Long = 0L,
    val headCountBefore: Int = 1,
    val unitLoss: Long = 0L
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "seedPricePerHead" to seedPricePerHead.coerceAtLeast(0L),
        "totalFeedBefore" to totalFeedBefore.coerceAtLeast(0L),
        "totalMedicineBefore" to totalMedicineBefore.coerceAtLeast(0L),
        "headCountBefore" to headCountBefore.coerceAtLeast(0),
        "unitLoss" to unitLoss.coerceAtLeast(0L)
    )

    companion object {
        fun fromMap(map: Map<*, *>?): LossSnapshot? {
            if (map == null) return null
            return LossSnapshot(
                seedPricePerHead = (map["seedPricePerHead"] as? Number)?.toLong() ?: 0L,
                totalFeedBefore = (map["totalFeedBefore"] as? Number)?.toLong() ?: 0L,
                totalMedicineBefore = (map["totalMedicineBefore"] as? Number)?.toLong() ?: 0L,
                headCountBefore = (map["headCountBefore"] as? Number)?.toInt() ?: 0,
                unitLoss = (map["unitLoss"] as? Number)?.toLong() ?: 0L
            )
        }
    }
}

data class FarmTransaction(
    val id: String = "",
    val type: TransactionType = TransactionType.EXPENSE,
    val categoryId: String = "",
    val categoryName: String = "",
    val costGroup: CostGroup = CostGroup.OTHER,
    val flockId: String? = null,
    val flockName: String? = null,
    val quantity: Double = 1.0,
    val unit: String = "",
    val unitPrice: Long = 0L,
    val amount: Long = 0L,
    val headCountDelta: Int = 0,
    val lossSnapshot: LossSnapshot? = null,
    val date: Long = System.currentTimeMillis(),
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val hasPendingWrites: Boolean = false
) {
    fun toFirestoreMap(): Map<String, Any?> = mapOf(
        "type" to type.firestoreValue,
        "categoryId" to categoryId.trim().take(100),
        "categoryName" to categoryName.trim().take(80),
        "costGroup" to costGroup.firestoreValue,
        "flockId" to flockId?.trim()?.takeIf { it.isNotEmpty() }?.take(100),
        "flockName" to flockName?.trim()?.take(100),
        "quantity" to quantity.coerceIn(0.0, 10_000_000.0),
        "unit" to unit.trim().take(30),
        "unitPrice" to unitPrice.coerceIn(0L, 10_000_000_000L),
        "amount" to amount.coerceIn(0L, 100_000_000_000L),
        "headCountDelta" to headCountDelta.coerceIn(-1_000_000, 1_000_000),
        "lossSnapshot" to lossSnapshot?.toFirestoreMap(),
        "date" to date.coerceAtLeast(1L),
        "note" to note.trim().take(500),
        "createdAt" to createdAt.coerceAtLeast(1L),
        "updatedAt" to updatedAt.coerceAtLeast(1L)
    )

    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): FarmTransaction {
            val rawLossMap = doc.get("lossSnapshot") as? Map<*, *>
            return FarmTransaction(
                id = doc.id,
                type = TransactionType.fromFirestore(doc.getString("type")),
                categoryId = doc.getString("categoryId").orEmpty(),
                categoryName = doc.getString("categoryName").orEmpty(),
                costGroup = CostGroup.fromFirestore(doc.getString("costGroup")),
                flockId = doc.getString("flockId")?.takeIf { it.isNotBlank() },
                flockName = doc.getString("flockName")?.takeIf { it.isNotBlank() },
                quantity = (doc.get("quantity") as? Number)?.toDouble() ?: 0.0,
                unit = doc.getString("unit").orEmpty(),
                unitPrice = (doc.get("unitPrice") as? Number)?.toLong() ?: 0L,
                amount = (doc.get("amount") as? Number)?.toLong() ?: 0L,
                headCountDelta = (doc.get("headCountDelta") as? Number)?.toInt() ?: 0,
                lossSnapshot = LossSnapshot.fromMap(rawLossMap),
                date = doc.getLong("date") ?: System.currentTimeMillis(),
                note = doc.getString("note").orEmpty(),
                createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis(),
                hasPendingWrites = doc.metadata.hasPendingWrites()
            )
        }
    }
}
