package com.khangthuy.application.data.repository

import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.khangthuy.application.data.local.CachedSession
import com.khangthuy.application.data.local.NetworkMonitor
import com.khangthuy.application.data.local.SessionPreferences
import com.khangthuy.application.data.model.UserProfile
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.tasks.await

sealed class AuthResult {
    data class Success(val uid: String) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

data class AuthState(
    val uid: String = "",
    val email: String = "",
    val farmName: String = CachedSession.DEFAULT_FARM_NAME,
    val ownerName: String = "",
    val isLoggedIn: Boolean = false,
    val isFirebaseAvailable: Boolean = true
)

class AuthRepository(
    private val sessionPreferences: SessionPreferences,
    private val networkMonitor: NetworkMonitor,
    private val firestoreProvider: () -> FirebaseFirestore?
) {

    val isFirebaseConfigured: Boolean
        get() = FirebaseApp.getApps(com.khangthuy.application.KhangThuyApplication.instance).isNotEmpty()

    private val auth: FirebaseAuth?
        get() = if (isFirebaseConfigured) runCatching { Firebase.auth }.getOrNull() else null

    val firebaseUidFlow: Flow<String?> = callbackFlow {
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { fa ->
            trySend(fa.currentUser?.uid)
        }
        firebaseAuth.addAuthStateListener(listener)
        awaitClose { firebaseAuth.removeAuthStateListener(listener) }
    }

    val authStateFlow: Flow<AuthState> = combine(
        firebaseUidFlow,
        sessionPreferences.sessionFlow
    ) { firebaseUid, cached ->
        val effectiveUid = firebaseUid?.takeIf { it.isNotBlank() } ?: cached.uid
        val firebaseEmail = auth?.currentUser?.email.orEmpty()
        AuthState(
            uid = effectiveUid,
            email = firebaseEmail.ifBlank { cached.email },
            farmName = cached.farmName.ifBlank { CachedSession.DEFAULT_FARM_NAME },
            ownerName = cached.ownerName,
            isLoggedIn = effectiveUid.isNotBlank(),
            isFirebaseAvailable = isFirebaseConfigured
        )
    }

    suspend fun getEffectiveUid(): String {
        val current = auth?.currentUser?.uid
        if (!current.isNullOrBlank()) return current
        return sessionPreferences.getSession().uid
    }

    suspend fun login(email: String, password: String): AuthResult {
        if (!networkMonitor.isCurrentlyOnline()) {
            return AuthResult.Error("Không có kết nối mạng. Vui lòng bật Wi-Fi hoặc 4G để đăng nhập.")
        }
        val firebaseAuth = auth ?: return AuthResult.Error("Chưa cấu hình Firebase.")
        return try {
            val result = firebaseAuth.signInWithEmailAndPassword(email.trim(), password).await()
            val user = result.user ?: return AuthResult.Error("Không lấy được thông tin tài khoản.")

            var farmName = CachedSession.DEFAULT_FARM_NAME
            var ownerName = ""
            val db = firestoreProvider()
            if (db != null) {
                runCatching {
                    val doc = db.collection("users").document(user.uid).get().await()
                    val profile = UserProfile.fromSnapshot(doc)
                    if (profile != null) {
                        farmName = profile.farmName
                        ownerName = profile.ownerName
                    } else {
                        val now = System.currentTimeMillis()
                        val newProfile = UserProfile(
                            uid = user.uid,
                            farmName = farmName,
                            ownerName = ownerName,
                            email = user.email ?: email.trim(),
                            hasSeededDefaultCategories = false,
                            createdAt = now,
                            updatedAt = now
                        )
                        db.collection("users").document(user.uid).set(newProfile.toFirestoreMap())
                    }
                }
            }

            sessionPreferences.saveSession(
                uid = user.uid,
                email = user.email ?: email.trim(),
                farmName = farmName,
                ownerName = ownerName
            )
            AuthResult.Success(user.uid)
        } catch (e: Exception) {
            AuthResult.Error(mapAuthError(e))
        }
    }

    suspend fun register(
        farmName: String,
        ownerName: String,
        email: String,
        password: String
    ): AuthResult {
        if (!networkMonitor.isCurrentlyOnline()) {
            return AuthResult.Error("Không có kết nối mạng. Vui lòng bật Wi-Fi hoặc 4G để đăng ký.")
        }
        val firebaseAuth = auth ?: return AuthResult.Error("Chưa cấu hình Firebase.")
        return try {
            val cleanEmail = email.trim()
            val cleanFarm = farmName.trim().ifBlank { CachedSession.DEFAULT_FARM_NAME }
            val cleanOwner = ownerName.trim()

            val result = firebaseAuth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: return AuthResult.Error("Đăng ký thất bại, vui lòng thử lại.")

            val now = System.currentTimeMillis()
            val profile = UserProfile(
                uid = user.uid,
                farmName = cleanFarm,
                ownerName = cleanOwner,
                email = cleanEmail,
                hasSeededDefaultCategories = false,
                createdAt = now,
                updatedAt = now
            )

            firestoreProvider()?.collection("users")
                ?.document(user.uid)
                ?.set(profile.toFirestoreMap())

            sessionPreferences.saveSession(
                uid = user.uid,
                email = cleanEmail,
                farmName = cleanFarm,
                ownerName = cleanOwner
            )
            AuthResult.Success(user.uid)
        } catch (e: Exception) {
            AuthResult.Error(mapAuthError(e))
        }
    }

    suspend fun sendPasswordReset(email: String): AuthResult {
        if (!networkMonitor.isCurrentlyOnline()) {
            return AuthResult.Error("Không có kết nối mạng. Không thể gửi email đặt lại mật khẩu.")
        }
        val firebaseAuth = auth ?: return AuthResult.Error("Chưa cấu hình Firebase.")
        return try {
            firebaseAuth.sendPasswordResetEmail(email.trim()).await()
            AuthResult.Success("")
        } catch (e: Exception) {
            AuthResult.Error(mapAuthError(e))
        }
    }

    suspend fun logout() {
        runCatching { auth?.signOut() }
        sessionPreferences.clearSession()
    }

    private fun mapAuthError(e: Exception): String = when (e) {
        is FirebaseAuthWeakPasswordException -> "Mật khẩu cần ít nhất 6 ký tự."
        is FirebaseAuthInvalidCredentialsException -> "Email hoặc mật khẩu không đúng."
        is FirebaseAuthUserCollisionException -> "Email này đã được đăng ký trước đó."
        is FirebaseAuthInvalidUserException -> "Tài khoản không tồn tại hoặc đã bị vô hiệu hóa."
        else -> {
            val msg = e.localizedMessage.orEmpty()
            if (msg.contains("network", ignoreCase = true)) {
                "Không có kết nối mạng. Vui lòng kiểm tra Wi-Fi hoặc 4G."
            } else if (msg.contains("CONFIGURATION_NOT_FOUND", ignoreCase = true)) {
                "Chưa bật phương thức đăng nhập Email/Mật khẩu trên Firebase Console."
            } else {
                "Lỗi xác thực: ${msg.ifBlank { "Vui lòng thử lại." }}"
            }
        }
    }
}
