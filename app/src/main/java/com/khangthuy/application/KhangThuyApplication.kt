package com.khangthuy.application

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.google.firebase.FirebaseApp
import com.khangthuy.application.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class KhangThuyApplication : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        instance = this

        runCatching { FirebaseApp.initializeApp(this) }
        container = AppContainer(this)
        // Eagerly configure Firestore unlimited persistent offline disk cache
        container.getFirestore()

        appScope.launch {
            val session = container.sessionPreferences.sessionFlow.first()
            AppCompatDelegate.setDefaultNightMode(session.themeMode)
        }
    }

    companion object {
        lateinit var instance: KhangThuyApplication
            private set
    }
}
