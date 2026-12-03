package com.example.data.remote

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.GeoPointData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.stepKingdomDataStore by preferencesDataStore(name = "step_kingdom_prefs")

data class SavedMapLocation(
    val lat: Double,
    val lng: Double,
    val label: String
) {
    fun toGeoPoint(): GeoPointData = GeoPointData(lat = lat, lng = lng)
}

data class SavedAuthSession(
    val autoLoginEnabled: Boolean,
    val authMethod: String,
    val email: String,
    val password: String
)

class LocalPreferences(private val context: Context) {
    private val onboardingDoneKey = booleanPreferencesKey("onboarding_completed")
    private val pinnedLatKey = doublePreferencesKey("pinned_map_lat_v2")
    private val pinnedLngKey = doublePreferencesKey("pinned_map_lng_v2")
    private val pinnedLabelKey = stringPreferencesKey("pinned_map_label_v2")

    // Persistent device auto-login session keys
    private val autoLoginEnabledKey = booleanPreferencesKey("auth_auto_login_enabled")
    private val authMethodKey = stringPreferencesKey("auth_last_method")
    private val savedEmailKey = stringPreferencesKey("auth_saved_email")
    private val savedPasswordKey = stringPreferencesKey("auth_saved_password")

    val onboardingCompleted: Flow<Boolean> = context.stepKingdomDataStore.data
        .map { prefs ->
            (prefs[onboardingDoneKey] ?: false) || (prefs[autoLoginEnabledKey] ?: false)
        }

    val savedAuthSession: Flow<SavedAuthSession> = context.stepKingdomDataStore.data
        .map { prefs ->
            SavedAuthSession(
                autoLoginEnabled = prefs[autoLoginEnabledKey] ?: false,
                authMethod = prefs[authMethodKey] ?: "",
                email = prefs[savedEmailKey] ?: "",
                password = prefs[savedPasswordKey] ?: ""
            )
        }

    val savedMapLocation: Flow<SavedMapLocation?> = context.stepKingdomDataStore.data
        .map { prefs ->
            val lat = prefs[pinnedLatKey]
            val lng = prefs[pinnedLngKey]
            val label = prefs[pinnedLabelKey]
            if (lat != null && lng != null && !label.isNullOrBlank()) {
                SavedMapLocation(lat = lat, lng = lng, label = label)
            } else {
                null
            }
        }

    suspend fun getSavedAuthSessionOnce(): SavedAuthSession = savedAuthSession.first()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.stepKingdomDataStore.edit { prefs ->
            prefs[onboardingDoneKey] = completed
        }
    }

    suspend fun saveEmailAuthSession(email: String, password: String) {
        context.stepKingdomDataStore.edit { prefs ->
            prefs[onboardingDoneKey] = true
            prefs[autoLoginEnabledKey] = true
            prefs[authMethodKey] = "EMAIL"
            prefs[savedEmailKey] = email.trim()
            prefs[savedPasswordKey] = password
        }
    }

    suspend fun saveGoogleAuthSession(email: String? = null) {
        context.stepKingdomDataStore.edit { prefs ->
            prefs[onboardingDoneKey] = true
            prefs[autoLoginEnabledKey] = true
            prefs[authMethodKey] = "GOOGLE"
            if (!email.isNullOrBlank()) {
                prefs[savedEmailKey] = email.trim()
            }
        }
    }

    suspend fun savePhoneAuthSession() {
        context.stepKingdomDataStore.edit { prefs ->
            prefs[onboardingDoneKey] = true
            prefs[autoLoginEnabledKey] = true
            prefs[authMethodKey] = "PHONE"
        }
    }

    suspend fun clearSavedAuthSession() {
        context.stepKingdomDataStore.edit { prefs ->
            prefs[autoLoginEnabledKey] = false
            prefs.remove(authMethodKey)
            prefs.remove(savedPasswordKey)
        }
    }

    suspend fun saveMapLocation(lat: Double, lng: Double, label: String) {
        context.stepKingdomDataStore.edit { prefs ->
            prefs[pinnedLatKey] = lat
            prefs[pinnedLngKey] = lng
            prefs[pinnedLabelKey] = label
        }
    }

    suspend fun clearSavedMapLocation() {
        context.stepKingdomDataStore.edit { prefs ->
            prefs.remove(pinnedLatKey)
            prefs.remove(pinnedLngKey)
            prefs.remove(pinnedLabelKey)
        }
    }
}
