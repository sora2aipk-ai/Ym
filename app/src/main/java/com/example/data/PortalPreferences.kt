package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "younis_portal_prefs")

data class PortalPrefsSnapshot(
    val desktopMode: Boolean = false,
    val customShareMessage: String = "",
    val includeCurrentUrlInShare: Boolean = true,
    val trackedDownloadIds: Set<Long> = emptySet()
)

class PortalPreferences(private val context: Context) {

    private object Keys {
        val DESKTOP_MODE = booleanPreferencesKey("desktop_mode")
        val CUSTOM_SHARE_MESSAGE = stringPreferencesKey("custom_share_message")
        val INCLUDE_CURRENT_URL = booleanPreferencesKey("include_current_url")
        val TRACKED_DOWNLOAD_IDS = stringSetPreferencesKey("tracked_download_ids")
    }

    val preferencesFlow: Flow<PortalPrefsSnapshot> = context.dataStore.data.map { prefs ->
        PortalPrefsSnapshot(
            desktopMode = prefs[Keys.DESKTOP_MODE] ?: false,
            customShareMessage = prefs[Keys.CUSTOM_SHARE_MESSAGE] ?: "",
            includeCurrentUrlInShare = prefs[Keys.INCLUDE_CURRENT_URL] ?: true,
            trackedDownloadIds = prefs[Keys.TRACKED_DOWNLOAD_IDS]
                ?.mapNotNull { it.toLongOrNull() }
                ?.toSet()
                ?: emptySet()
        )
    }

    suspend fun setDesktopMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DESKTOP_MODE] = enabled }
    }

    suspend fun setCustomShareMessage(message: String) {
        context.dataStore.edit { it[Keys.CUSTOM_SHARE_MESSAGE] = message }
    }

    suspend fun setIncludeCurrentUrl(include: Boolean) {
        context.dataStore.edit { it[Keys.INCLUDE_CURRENT_URL] = include }
    }

    suspend fun addTrackedDownloadId(downloadId: Long) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.TRACKED_DOWNLOAD_IDS] ?: emptySet()
            prefs[Keys.TRACKED_DOWNLOAD_IDS] = current + downloadId.toString()
        }
    }

    suspend fun removeTrackedDownloadId(downloadId: Long) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.TRACKED_DOWNLOAD_IDS] ?: emptySet()
            prefs[Keys.TRACKED_DOWNLOAD_IDS] = current - downloadId.toString()
        }
    }
}
