package com.khangthuy.application.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.khangthuy.application.data.local.CachedSession
import com.khangthuy.application.data.model.AnimalScope
import com.khangthuy.application.data.model.Category
import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.DefaultCategories
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.data.repository.AuthState
import com.khangthuy.application.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class SyncStatus {
    data object Synced : SyncStatus()
    data class Pending(val count: Int) : SyncStatus()
    data class Offline(val pendingCount: Int) : SyncStatus()
    data object LocalOnly : SyncStatus()
}

@OptIn(ExperimentalCoroutinesApi::class)
class FarmAppViewModel(private val container: AppContainer) : ViewModel() {

    private val authRepo = container.authRepository
    private val farmRepo = container.farmRepository
    private val sessionPrefs = container.sessionPreferences
    private val networkMonitor = container.networkMonitor

    private var lastSeededUid: String? = null

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnlineFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), networkMonitor.isCurrentlyOnline())

    val session: StateFlow<CachedSession> = sessionPrefs.sessionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CachedSession())

    val authState: StateFlow<AuthState> = authRepo.authStateFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AuthState())

    private val uidFlow = authState.map { it.uid }.distinctUntilChanged()

    val flocks: StateFlow<List<Flock>> = uidFlow
        .flatMapLatest { uid ->
            if (uid.isBlank()) flowOf(emptyList()) else farmRepo.observeFlocks(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<Category>> = uidFlow
        .flatMapLatest { uid ->
            if (uid.isBlank()) {
                flowOf(emptyList())
            } else {
                farmRepo.observeCategories(uid).onEach { list ->
                    if (lastSeededUid != uid) {
                        lastSeededUid = uid
                        farmRepo.seedDefaultCategoriesIfMissing(uid, list.map { it.id }.toSet())
                    }
                }
            }
        }
        .map { list -> list.ifEmpty { DefaultCategories.build() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DefaultCategories.build())

    val transactions: StateFlow<List<FarmTransaction>> = uidFlow
        .flatMapLatest { uid ->
            if (uid.isBlank()) flowOf(emptyList()) else farmRepo.observeTransactions(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingWritesCount: StateFlow<Int> = combine(flocks, categories, transactions) { f, c, t ->
        f.count { it.hasPendingWrites } +
            c.count { it.hasPendingWrites } +
            t.count { it.hasPendingWrites }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val syncStatus: StateFlow<SyncStatus> = combine(
        isOnline,
        pendingWritesCount,
        authState
    ) { online, pending, auth ->
        when {
            !auth.isFirebaseAvailable -> SyncStatus.LocalOnly
            !online -> SyncStatus.Offline(pending)
            pending > 0 -> SyncStatus.Pending(pending)
            else -> SyncStatus.Synced
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncStatus.Synced)

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing

    init {
        // Keep local cached farm profile updated whenever cloud profile updates
        viewModelScope.launch {
            uidFlow.flatMapLatest { uid ->
                if (uid.isBlank()) flowOf(null) else farmRepo.observeUserProfile(uid)
            }.collect { profile ->
                if (profile != null) {
                    sessionPrefs.updateProfile(profile.farmName, profile.ownerName)
                }
            }
        }

        // Update lastSyncTime automatically whenever all pending writes flush while online
        viewModelScope.launch {
            syncStatus.collect { status ->
                if (status is SyncStatus.Synced && authState.value.isLoggedIn) {
                    sessionPrefs.updateLastSyncTime(System.currentTimeMillis())
                }
            }
        }
    }

    fun addFlock(flock: Flock, autoCreateSeedExpense: Boolean) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        farmRepo.addFlock(uid, flock, autoCreateSeedExpense)
    }

    fun updateFlock(oldFlock: Flock, updatedFlock: Flock, syncSeedExpense: Boolean = false) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        farmRepo.updateFlock(
            uid = uid,
            oldFlock = oldFlock,
            updatedFlock = updatedFlock,
            linkedTransactions = transactions.value,
            syncSeedExpense = syncSeedExpense
        )
    }

    fun markFlockExported(flock: Flock) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        farmRepo.markFlockExported(uid, flock)
    }

    fun deleteFlock(flockId: String) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        farmRepo.deleteFlock(uid, flockId)
    }

    fun addTransaction(tx: FarmTransaction, markFlockCompleted: Boolean = false) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        val targetFlock = tx.flockId?.let { id -> flocks.value.firstOrNull { it.id == id } }
        farmRepo.addTransaction(uid, tx, targetFlock, markFlockCompleted)
    }

    fun addSplitTransactions(txs: List<FarmTransaction>) {
        val uid = authState.value.uid
        if (uid.isBlank() || txs.isEmpty()) return
        farmRepo.addSplitTransactions(uid, txs)
    }

    fun restoreTransaction(tx: FarmTransaction) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        val targetFlock = tx.flockId?.let { id -> flocks.value.firstOrNull { it.id == id } }
        farmRepo.restoreTransaction(uid, tx, targetFlock)
    }

    fun getLastUnitPrice(categoryId: String): Long? {
        return transactions.value
            .firstOrNull { it.categoryId == categoryId && it.unitPrice > 0L }
            ?.unitPrice
    }

    fun updateTransaction(
        oldTx: FarmTransaction,
        newTx: FarmTransaction,
        markFlockCompleted: Boolean = false
    ) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        val map = flocks.value.associateBy { it.id }
        farmRepo.updateTransaction(uid, oldTx, newTx, map, markFlockCompleted)
    }

    fun deleteTransaction(tx: FarmTransaction) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        val targetFlock = tx.flockId?.let { id -> flocks.value.firstOrNull { it.id == id } }
        farmRepo.deleteTransaction(uid, tx, targetFlock)
    }

    fun addCustomCategory(
        name: String,
        type: TransactionType,
        costGroup: CostGroup,
        animalScope: AnimalScope,
        defaultUnit: String
    ) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        farmRepo.addCustomCategory(uid, name, type, costGroup, animalScope, defaultUnit)
    }

    fun updateCategory(category: Category) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        farmRepo.updateCategory(uid, category)
    }

    fun deleteCustomCategory(category: Category) {
        val uid = authState.value.uid
        if (uid.isBlank()) return
        farmRepo.deleteCustomCategory(uid, category)
    }

    fun updateFarmProfile(farmName: String, ownerName: String, onDone: () -> Unit = {}) {
        val state = authState.value
        if (state.uid.isBlank()) return
        viewModelScope.launch {
            farmRepo.updateFarmProfile(state.uid, state.email, farmName, ownerName)
            onDone()
        }
    }

    fun syncNow(onResult: (Boolean) -> Unit) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            val ok = farmRepo.syncPendingWrites()
            _isSyncing.value = false
            onResult(ok)
        }
    }

    fun setThemeMode(mode: Int) {
        viewModelScope.launch {
            sessionPrefs.setThemeMode(mode)
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    fun sendPasswordReset(onResult: (Boolean, String) -> Unit) {
        val email = authState.value.email
        if (email.isBlank()) {
            onResult(false, "Không tìm thấy email tài khoản.")
            return
        }
        viewModelScope.launch {
            when (val res = authRepo.sendPasswordReset(email)) {
                is com.khangthuy.application.data.repository.AuthResult.Success ->
                    onResult(true, "Đã gửi email đặt lại mật khẩu đến $email")
                is com.khangthuy.application.data.repository.AuthResult.Error ->
                    onResult(false, res.message)
            }
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            lastSeededUid = null
            authRepo.logout()
            onDone()
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FarmAppViewModel(container) as T
        }
    }
}
