package com.example.data.remote

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.stepKingdomDataStore by preferencesDataStore(name = "step_kingdom_prefs")

class LocalPreferences(private val context: Context) {
    private val onboardingDoneKey = booleanPreferencesKey("onboarding_completed")

    val onboardingCompleted: Flow<Boolean> = context.stepKingdomDataStore.data
        .map { prefs -> prefs[onboardingDoneKey] ?: false }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.stepKingdomDataStore.edit { prefs ->
            prefs[onboardingDoneKey] = completed
        }
    }
}
