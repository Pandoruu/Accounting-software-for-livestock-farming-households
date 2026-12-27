package com.khangthuy.application.di

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.khangthuy.application.data.local.NetworkMonitor
import com.khangthuy.application.data.local.SessionPreferences
import com.khangthuy.application.data.repository.AuthRepository
import com.khangthuy.application.data.repository.FarmRepository

class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext
    val sessionPreferences = SessionPreferences(appContext)
    val networkMonitor = NetworkMonitor(appContext)

    private var firestoreInstance: FirebaseFirestore? = null

    fun getFirestore(): FirebaseFirestore? {
        if (firestoreInstance != null) return firestoreInstance
        if (FirebaseApp.getApps(appContext).isEmpty()) return null
        return runCatching {
            val db = Firebase.firestore
            val settings = firestoreSettings {
                setLocalCacheSettings(
                    persistentCacheSettings {
                        setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                    }
                )
            }
            db.firestoreSettings = settings
            firestoreInstance = db
            db
        }.getOrNull()
    }

    val authRepository = AuthRepository(
        sessionPreferences = sessionPreferences,
        networkMonitor = networkMonitor,
        firestoreProvider = ::getFirestore
    )

    val farmRepository = FarmRepository(
        firestoreProvider = ::getFirestore,
        sessionPreferences = sessionPreferences
    )
}
