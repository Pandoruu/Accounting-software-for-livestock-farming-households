package com.khangthuy.application.data.repository

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.khangthuy.application.data.local.CachedSession
import com.khangthuy.application.data.local.SessionPreferences
import com.khangthuy.application.data.model.AnimalScope
import com.khangthuy.application.data.model.Category
import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.DefaultCategories
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.FlockStatus
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.data.model.UserProfile
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class FarmRepository(
    private val firestoreProvider: () -> FirebaseFirestore?,
    private val sessionPreferences: SessionPreferences
) {

    private fun userDoc(uid: String) =
        firestoreProvider()?.collection("users")?.document(uid)

    private fun flocksCollection(uid: String) =
        userDoc(uid)?.collection("flocks")

    private fun categoriesCollection(uid: String) =
        userDoc(uid)?.collection("categories")

    private fun transactionsCollection(uid: String) =
        userDoc(uid)?.collection("transactions")

    fun observeUserProfile(uid: String): Flow<UserProfile?> {
        val docRef = userDoc(uid) ?: return flowOf(null)
        return callbackFlow {
            val reg = docRef.addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
                if (snap != null && snap.exists()) {
                    trySend(UserProfile.fromSnapshot(snap))
                }
            }
            awaitClose { reg.remove() }
        }
    }

    fun observeFlocks(uid: String): Flow<List<Flock>> {
        val col = flocksCollection(uid) ?: return flowOf(emptyList())
        return callbackFlow {
            val reg = col.addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
                if (snap != null) {
                    val list = snap.documents
                        .map { Flock.fromSnapshot(it) }
                        .sortedWith(
                            compareBy<Flock> { it.status.ordinal }
                                .thenByDescending { it.startDate }
                                .thenByDescending { it.createdAt }
                        )
                    trySend(list)
                }
            }
            awaitClose { reg.remove() }
        }
    }

    fun observeCategories(uid: String): Flow<List<Category>> {
        val col = categoriesCollection(uid) ?: return flowOf(DefaultCategories.build())
        return callbackFlow {
            val reg = col.addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
                if (snap != null) {
                    val list = snap.documents
                        .map { Category.fromSnapshot(it) }
                        .sortedWith(compareBy<Category> { it.sortOrder }.thenBy { it.name.lowercase() })
                    trySend(list)
                }
            }
            awaitClose { reg.remove() }
        }
    }

    fun observeTransactions(uid: String): Flow<List<FarmTransaction>> {
        val col = transactionsCollection(uid) ?: return flowOf(emptyList())
        return callbackFlow {
            val reg = col.addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
                if (snap != null) {
                    val list = snap.documents
                        .map { FarmTransaction.fromSnapshot(it) }
                        .sortedWith(
                            compareByDescending<FarmTransaction> { it.date }
                                .thenByDescending { it.createdAt }
                        )
                    trySend(list)
                }
            }
            awaitClose { reg.remove() }
        }
    }

    fun seedDefaultCategoriesIfMissing(uid: String, existingCategoryIds: Set<String>) {
        val db = firestoreProvider() ?: return
        val col = categoriesCollection(uid) ?: return
        val now = System.currentTimeMillis()
        val missing = DefaultCategories.build(now).filter { it.id !in existingCategoryIds }
        if (missing.isEmpty()) return

        val batch = db.batch()
        missing.forEach { category ->
            batch.set(col.document(category.id), category.toFirestoreMap())
        }
        batch.commit()
    }

    suspend fun updateFarmProfile(uid: String, email: String, farmName: String, ownerName: String) {
        val cleanFarm = farmName.trim().ifBlank { CachedSession.DEFAULT_FARM_NAME }.take(100)
        val cleanOwner = ownerName.trim().take(100)
        sessionPreferences.updateProfile(cleanFarm, cleanOwner)

        val docRef = userDoc(uid) ?: return
        val now = System.currentTimeMillis()
        val existing = runCatching { docRef.get().await() }.getOrNull()
        if (existing != null && existing.exists()) {
            docRef.update(
                mapOf(
                    "farmName" to cleanFarm,
                    "ownerName" to cleanOwner,
                    "updatedAt" to now
                )
            )
        } else {
            val profile = UserProfile(
                uid = uid,
                farmName = cleanFarm,
                ownerName = cleanOwner,
                email = email.trim(),
                hasSeededDefaultCategories = true,
                createdAt = now,
                updatedAt = now
            )
            docRef.set(profile.toFirestoreMap())
        }
    }

    fun addFlock(
        uid: String,
        flock: Flock,
        autoCreateSeedExpense: Boolean
    ): String {
        val db = firestoreProvider() ?: return ""
        val flocksCol = flocksCollection(uid) ?: return ""
        val txCol = transactionsCollection(uid) ?: return ""

        val now = System.currentTimeMillis()
        val flockRef = flocksCol.document()
        val finalFlock = flock.copy(
            id = flockRef.id,
            createdAt = now,
            updatedAt = now
        )

        val batch = db.batch()
        batch.set(flockRef, finalFlock.toFirestoreMap())

        if (autoCreateSeedExpense && finalFlock.totalSeedCost > 0L) {
            val txRef = txCol.document()
            val seedTx = FarmTransaction(
                id = txRef.id,
                type = TransactionType.EXPENSE,
                categoryId = DefaultCategories.ID_SEED_PURCHASE,
                categoryName = "Nhập con giống",
                costGroup = CostGroup.SEED,
                flockId = finalFlock.id,
                flockName = finalFlock.name,
                quantity = finalFlock.initialQuantity.toDouble(),
                unit = finalFlock.animalType.unitLabel,
                unitPrice = finalFlock.seedPricePerHead,
                amount = finalFlock.totalSeedCost,
                headCountDelta = 0,
                lossSnapshot = null,
                date = finalFlock.startDate,
                note = "Nhập đàn ${finalFlock.name}",
                createdAt = now,
                updatedAt = now
            )
            batch.set(txRef, seedTx.toFirestoreMap())
        }

        batch.commit()
        return flockRef.id
    }

    /**
     * Updates flock metadata, optionally cascades renamed `flockName` to linked transactions
     * and optionally updates the linked auto-created SEED expense transaction (A3).
     */
    fun updateFlock(
        uid: String,
        oldFlock: Flock,
        updatedFlock: Flock,
        linkedTransactions: List<FarmTransaction> = emptyList(),
        syncSeedExpense: Boolean = false
    ) {
        val db = firestoreProvider() ?: return
        val col = flocksCollection(uid) ?: return
        val txCol = transactionsCollection(uid) ?: return
        if (updatedFlock.id.isBlank()) return

        val now = System.currentTimeMillis()
        val cleanName = updatedFlock.name.trim().take(100)
        val effectiveQty = if (updatedFlock.status == FlockStatus.COMPLETED) {
            0
        } else {
            updatedFlock.currentQuantity.coerceIn(0, updatedFlock.initialQuantity.coerceIn(1, 1_000_000))
        }
        val finalStatus = if (effectiveQty == 0) FlockStatus.COMPLETED else updatedFlock.status

        val batch = db.batch()
        batch.update(
            col.document(updatedFlock.id),
            mapOf(
                "name" to cleanName,
                "animalType" to updatedFlock.animalType.firestoreValue,
                "seedPricePerHead" to updatedFlock.seedPricePerHead.coerceIn(0L, 1_000_000_000L),
                "initialQuantity" to updatedFlock.initialQuantity.coerceIn(1, 1_000_000),
                "currentQuantity" to effectiveQty,
                "startDate" to updatedFlock.startDate.coerceAtLeast(1L),
                "status" to finalStatus.firestoreValue,
                "note" to updatedFlock.note.trim().take(500),
                "updatedAt" to now
            )
        )

        val seedTxToSync = if (syncSeedExpense) {
            linkedTransactions.firstOrNull {
                it.flockId == updatedFlock.id &&
                    it.type == TransactionType.EXPENSE &&
                    it.costGroup == CostGroup.SEED
            }
        } else {
            null
        }

        val nameChanged = oldFlock.name.trim() != cleanName
        // Firestore batch supports up to 500 ops; cap cascade safely to 450
        val txsForFlock = linkedTransactions.filter { it.flockId == updatedFlock.id }.take(450)
        txsForFlock.forEach { tx ->
            val txUpdates = mutableMapOf<String, Any>()
            if (nameChanged) {
                txUpdates["flockName"] = cleanName
            }
            if (seedTxToSync != null && tx.id == seedTxToSync.id) {
                txUpdates["quantity"] = updatedFlock.initialQuantity.toDouble()
                txUpdates["unitPrice"] = updatedFlock.seedPricePerHead
                txUpdates["amount"] = updatedFlock.totalSeedCost.coerceIn(0L, 100_000_000_000L)
                txUpdates["date"] = updatedFlock.startDate.coerceAtLeast(1L)
                txUpdates["note"] = "Nhập đàn $cleanName"
            }
            if (txUpdates.isNotEmpty()) {
                txUpdates["updatedAt"] = now
                batch.update(txCol.document(tx.id), txUpdates)
            }
        }

        batch.commit()
    }

    fun markFlockExported(uid: String, flock: Flock) {
        val col = flocksCollection(uid) ?: return
        if (flock.id.isBlank()) return
        val now = System.currentTimeMillis()
        col.document(flock.id).update(
            mapOf(
                "currentQuantity" to 0,
                "status" to FlockStatus.COMPLETED.firestoreValue,
                "updatedAt" to now
            )
        )
    }

    fun deleteFlock(uid: String, flockId: String) {
        val col = flocksCollection(uid) ?: return
        if (flockId.isBlank()) return
        col.document(flockId).delete()
    }

    fun addCustomCategory(
        uid: String,
        name: String,
        type: TransactionType,
        costGroup: CostGroup,
        animalScope: AnimalScope,
        defaultUnit: String
    ) {
        val col = categoriesCollection(uid) ?: return
        val now = System.currentTimeMillis()
        val ref = col.document()
        val category = Category(
            id = ref.id,
            name = name.trim().take(80),
            type = type,
            costGroup = costGroup,
            animalScope = animalScope,
            defaultUnit = defaultUnit.trim().ifBlank { "Lần" }.take(30),
            isSystem = false,
            isActive = true,
            sortOrder = 200,
            createdAt = now,
            updatedAt = now
        )
        ref.set(category.toFirestoreMap())
    }

    fun updateCategory(uid: String, category: Category) {
        val col = categoriesCollection(uid) ?: return
        if (category.id.isBlank()) return
        val now = System.currentTimeMillis()
        col.document(category.id).update(
            mapOf(
                "name" to category.name.trim().take(80),
                "type" to category.type.firestoreValue,
                "costGroup" to category.costGroup.firestoreValue,
                "animalScope" to category.animalScope.firestoreValue,
                "defaultUnit" to category.defaultUnit.trim().ifBlank { "Lần" }.take(30),
                "isActive" to category.isActive,
                "sortOrder" to category.sortOrder.coerceIn(0, 10_000),
                "updatedAt" to now
            )
        )
    }

    fun deleteCustomCategory(uid: String, category: Category) {
        if (category.isSystem || category.id.isBlank()) return
        categoriesCollection(uid)?.document(category.id)?.delete()
    }

    fun addTransaction(
        uid: String,
        transaction: FarmTransaction,
        targetFlock: Flock?,
        markFlockCompleted: Boolean = false
    ): String {
        val db = firestoreProvider() ?: return ""
        val txCol = transactionsCollection(uid) ?: return ""
        val flocksCol = flocksCollection(uid) ?: return ""

        val now = System.currentTimeMillis()
        val txRef = txCol.document()
        val clampedDelta = if (targetFlock != null) {
            when {
                markFlockCompleted -> -targetFlock.currentQuantity.coerceAtLeast(0)
                transaction.headCountDelta < 0 ->
                    -minOf(-transaction.headCountDelta, targetFlock.currentQuantity.coerceAtLeast(0))
                else -> transaction.headCountDelta
            }
        } else {
            transaction.headCountDelta
        }

        val finalTx = transaction.copy(
            id = txRef.id,
            headCountDelta = clampedDelta,
            createdAt = now,
            updatedAt = now
        )

        val batch = db.batch()
        batch.set(txRef, finalTx.toFirestoreMap())

        if (targetFlock != null && (clampedDelta != 0 || markFlockCompleted)) {
            val newQty = (targetFlock.currentQuantity + clampedDelta).coerceIn(0, 1_000_000)
            val flockUpdates = mutableMapOf<String, Any>("updatedAt" to now)
            if (clampedDelta != 0) {
                flockUpdates["currentQuantity"] = FieldValue.increment(clampedDelta.toLong())
            }
            if (markFlockCompleted || newQty == 0) {
                flockUpdates["status"] = FlockStatus.COMPLETED.firestoreValue
            }
            batch.update(flocksCol.document(targetFlock.id), flockUpdates)
        }

        batch.commit()
        return txRef.id
    }

    /**
     * Atomically writes multiple allocated expense transactions across flocks in one WriteBatch (A5).
     */
    fun addSplitTransactions(uid: String, transactions: List<FarmTransaction>) {
        val db = firestoreProvider() ?: return
        val txCol = transactionsCollection(uid) ?: return
        if (transactions.isEmpty()) return

        val now = System.currentTimeMillis()
        val batch = db.batch()
        transactions.forEach { tx ->
            val ref = txCol.document()
            val finalTx = tx.copy(id = ref.id, createdAt = now, updatedAt = now)
            batch.set(ref, finalTx.toFirestoreMap())
        }
        batch.commit()
    }

    /**
     * Restores a previously deleted transaction (for Swipe-to-Delete Undo in C1).
     */
    fun restoreTransaction(
        uid: String,
        transaction: FarmTransaction,
        targetFlock: Flock?
    ) {
        val db = firestoreProvider() ?: return
        val txCol = transactionsCollection(uid) ?: return
        val flocksCol = flocksCollection(uid) ?: return
        if (transaction.id.isBlank()) return

        val now = System.currentTimeMillis()
        val batch = db.batch()
        batch.set(txCol.document(transaction.id), transaction.copy(updatedAt = now).toFirestoreMap())

        if (targetFlock != null && transaction.headCountDelta != 0) {
            val safeDelta = if (transaction.headCountDelta < 0) {
                -minOf(-transaction.headCountDelta, targetFlock.currentQuantity.coerceAtLeast(0))
            } else {
                transaction.headCountDelta
            }
            if (safeDelta != 0) {
                val newQty = (targetFlock.currentQuantity + safeDelta).coerceIn(0, 1_000_000)
                val flockUpdates = mutableMapOf<String, Any>(
                    "currentQuantity" to FieldValue.increment(safeDelta.toLong()),
                    "updatedAt" to now
                )
                if (newQty == 0) {
                    flockUpdates["status"] = FlockStatus.COMPLETED.firestoreValue
                }
                batch.update(flocksCol.document(targetFlock.id), flockUpdates)
            }
        }
        batch.commit()
    }

    fun updateTransaction(
        uid: String,
        oldTx: FarmTransaction,
        newTx: FarmTransaction,
        flocksById: Map<String, Flock>,
        markFlockCompleted: Boolean = false
    ) {
        val db = firestoreProvider() ?: return
        val txCol = transactionsCollection(uid) ?: return
        val flocksCol = flocksCollection(uid) ?: return
        if (oldTx.id.isBlank()) return

        val now = System.currentTimeMillis()
        val batch = db.batch()

        val updates = mutableMapOf<String, Any?>(
            "type" to newTx.type.firestoreValue,
            "categoryId" to newTx.categoryId.trim().take(100),
            "categoryName" to newTx.categoryName.trim().take(80),
            "costGroup" to newTx.costGroup.firestoreValue,
            "flockId" to newTx.flockId?.trim()?.takeIf { it.isNotEmpty() }?.take(100),
            "flockName" to newTx.flockName?.trim()?.take(100),
            "quantity" to newTx.quantity.coerceIn(0.0, 10_000_000.0),
            "unit" to newTx.unit.trim().take(30),
            "unitPrice" to newTx.unitPrice.coerceIn(0L, 10_000_000_000L),
            "amount" to newTx.amount.coerceIn(0L, 100_000_000_000L),
            "headCountDelta" to newTx.headCountDelta.coerceIn(-1_000_000, 1_000_000),
            "lossSnapshot" to newTx.lossSnapshot?.toFirestoreMap(),
            "date" to newTx.date.coerceAtLeast(1L),
            "note" to newTx.note.trim().take(500),
            "updatedAt" to now
        )
        batch.update(txCol.document(oldTx.id), updates)

        val netChanges = mutableMapOf<String, Int>()
        if (!oldTx.flockId.isNullOrBlank() && oldTx.headCountDelta != 0) {
            netChanges[oldTx.flockId] = (netChanges[oldTx.flockId] ?: 0) - oldTx.headCountDelta
        }
        if (!newTx.flockId.isNullOrBlank() && newTx.headCountDelta != 0) {
            netChanges[newTx.flockId] = (netChanges[newTx.flockId] ?: 0) + newTx.headCountDelta
        }
        if (markFlockCompleted && !newTx.flockId.isNullOrBlank() && newTx.flockId !in netChanges) {
            netChanges[newTx.flockId] = 0
        }

        netChanges.forEach { (flockId, netDelta) ->
            val flock = flocksById[flockId] ?: return@forEach
            val safeDelta = if (netDelta < 0) {
                -minOf(-netDelta, flock.currentQuantity.coerceAtLeast(0))
            } else {
                netDelta
            }
            val newQty = (flock.currentQuantity + safeDelta).coerceIn(0, 1_000_000)
            val shouldComplete = (markFlockCompleted && flockId == newTx.flockId) || newQty == 0
            val shouldReopen = !shouldComplete && flock.status == FlockStatus.COMPLETED && newQty > 0

            if (safeDelta != 0 || shouldComplete || shouldReopen) {
                val flockUpdates = mutableMapOf<String, Any>("updatedAt" to now)
                if (safeDelta != 0) {
                    flockUpdates["currentQuantity"] = FieldValue.increment(safeDelta.toLong())
                }
                if (shouldComplete) {
                    flockUpdates["status"] = FlockStatus.COMPLETED.firestoreValue
                } else if (shouldReopen) {
                    flockUpdates["status"] = FlockStatus.ACTIVE.firestoreValue
                }
                batch.update(flocksCol.document(flockId), flockUpdates)
            }
        }

        batch.commit()
    }

    fun deleteTransaction(
        uid: String,
        transaction: FarmTransaction,
        targetFlock: Flock?
    ) {
        val db = firestoreProvider() ?: return
        val txCol = transactionsCollection(uid) ?: return
        val flocksCol = flocksCollection(uid) ?: return
        if (transaction.id.isBlank()) return

        val now = System.currentTimeMillis()
        val batch = db.batch()
        batch.delete(txCol.document(transaction.id))

        if (targetFlock != null && transaction.headCountDelta != 0) {
            val restoreDelta = -transaction.headCountDelta
            val flockUpdates = mutableMapOf<String, Any>(
                "currentQuantity" to FieldValue.increment(restoreDelta.toLong()),
                "updatedAt" to now
            )
            if (restoreDelta > 0 && targetFlock.status == FlockStatus.COMPLETED) {
                flockUpdates["status"] = FlockStatus.ACTIVE.firestoreValue
            }
            batch.update(flocksCol.document(targetFlock.id), flockUpdates)
        }

        batch.commit()
    }

    suspend fun syncPendingWrites(timeoutMs: Long = 10_000L): Boolean {
        val db = firestoreProvider() ?: return false
        val completed = withTimeoutOrNull(timeoutMs) {
            runCatching {
                db.waitForPendingWrites().await()
                true
            }.getOrDefault(false)
        } ?: false
        if (completed) {
            sessionPreferences.updateLastSyncTime(System.currentTimeMillis())
        }
        return completed
    }
}
