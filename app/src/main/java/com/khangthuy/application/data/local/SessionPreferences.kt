package com.khangthuy.application.data.local

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "khang_thuy_session_prefs")

data class CachedSession(
    val uid: String = "",
    val email: String = "",
    val farmName: String = DEFAULT_FARM_NAME,
    val ownerName: String = "",
    val lastSyncTime: Long = 0L,
    val themeMode: Int = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
) {
    val isLoggedIn: Boolean get() = uid.isNotBlank()

    companion object {
        const val DEFAULT_FARM_NAME = "Trang trại Khang Thuy"
    }
}

class SessionPreferences(private val context: Context) {

    private object Keys {
        val UID = stringPreferencesKey("cached_uid")
        val EMAIL = stringPreferencesKey("cached_email")
        val FARM_NAME = stringPreferencesKey("cached_farm_name")
        val OWNER_NAME = stringPreferencesKey("cached_owner_name")
        val LAST_SYNC_TIME = longPreferencesKey("last_sync_time")
        val THEME_MODE = intPreferencesKey("theme_mode")
    }

    val sessionFlow: Flow<CachedSession> = context.dataStore.data.map { prefs ->
        CachedSession(
            uid = prefs[Keys.UID].orEmpty(),
            email = prefs[Keys.EMAIL].orEmpty(),
            farmName = prefs[Keys.FARM_NAME]?.takeIf { it.isNotBlank() } ?: CachedSession.DEFAULT_FARM_NAME,
            ownerName = prefs[Keys.OWNER_NAME].orEmpty(),
            lastSyncTime = prefs[Keys.LAST_SYNC_TIME] ?: 0L,
            themeMode = prefs[Keys.THEME_MODE] ?: AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        )
    }

    suspend fun getSession(): CachedSession = sessionFlow.first()

    suspend fun saveSession(
        uid: String,
        email: String,
        farmName: String = CachedSession.DEFAULT_FARM_NAME,
        ownerName: String = ""
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.UID] = uid
            prefs[Keys.EMAIL] = email
            prefs[Keys.FARM_NAME] = farmName.ifBlank { CachedSession.DEFAULT_FARM_NAME }
            prefs[Keys.OWNER_NAME] = ownerName
        }
    }

    suspend fun updateProfile(farmName: String, ownerName: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FARM_NAME] = farmName.ifBlank { CachedSession.DEFAULT_FARM_NAME }
            prefs[Keys.OWNER_NAME] = ownerName
        }
    }

    suspend fun updateLastSyncTime(epochMillis: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_TIME] = epochMillis
        }
    }

    suspend fun setThemeMode(mode: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode
        }
    }

    suspend fun clearSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.UID)
            prefs.remove(Keys.EMAIL)
            prefs.remove(Keys.FARM_NAME)
            prefs.remove(Keys.OWNER_NAME)
            prefs.remove(Keys.LAST_SYNC_TIME)
        }
    }
}
