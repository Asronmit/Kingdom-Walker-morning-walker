package com.example.data.remote

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.localAccountDataStore by preferencesDataStore(name = "step_kingdom_local_account")

data class LocalPhoneSession(
    val userId: String,
    val phoneNumber: String,
    val displayName: String,
    val profileCreated: Boolean
)

/**
 * Device-local DataStore persistence used exclusively when the user signs in via Local Phone OTP
 * Mode (when Firebase Phone Auth SMS is not yet enabled in Firebase Console).
 * Never touches Cloud Firestore.
 */
class LocalAccountStore(private val context: Context) {

    private object Keys {
        val ACTIVE_USER_ID = stringPreferencesKey("active_user_id")
        val ACTIVE_PHONE = stringPreferencesKey("active_phone")
        val ACTIVE_DISPLAY_NAME = stringPreferencesKey("active_display_name")
        val PROFILE_CREATED = booleanPreferencesKey("profile_created")

        val KINGDOM_NAME = stringPreferencesKey("kingdom_name")
        val AVATAR_ID = stringPreferencesKey("avatar_id")
        val BANNER_COLOR = stringPreferencesKey("banner_color")
        val BANNER_EMBLEM = stringPreferencesKey("banner_emblem")
        val CITY = stringPreferencesKey("city")
        val STATE = stringPreferencesKey("state")
        val COUNTRY = stringPreferencesKey("country")

        val LEVEL = longPreferencesKey("level")
        val XP = longPreferencesKey("xp")
        val COINS = longPreferencesKey("coins")
        val SHIELDS = longPreferencesKey("shields")
        val TOTAL_STEPS = longPreferencesKey("total_steps")
        val TODAY_STEPS = longPreferencesKey("today_steps")
        val TODAY_DISTANCE = doublePreferencesKey("today_distance")
        val TODAY_CALORIES = longPreferencesKey("today_calories")
        val TODAY_DURATION = longPreferencesKey("today_duration")
        val TOTAL_AREA = doublePreferencesKey("total_area")
        val TERRITORY_COUNT = longPreferencesKey("territory_count")
        val BATTLES_WON = longPreferencesKey("battles_won")
        val BATTLES_LOST = longPreferencesKey("battles_lost")
        val STREAK_DAYS = longPreferencesKey("streak_days")
        val LAST_REWARD_DAY = longPreferencesKey("last_reward_day")
        val LAST_REWARD_EPOCH = longPreferencesKey("last_reward_epoch")

        val HIDE_HOME_ZONE = booleanPreferencesKey("hide_home_zone")
        val SAFETY_WARNINGS = booleanPreferencesKey("safety_warnings")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val DEMO_MODE = booleanPreferencesKey("demo_mode")
    }

    val activeSession: Flow<LocalPhoneSession?> = context.localAccountDataStore.data.map { prefs ->
        val uid = prefs[Keys.ACTIVE_USER_ID]
        val phone = prefs[Keys.ACTIVE_PHONE]
        if (uid.isNullOrBlank() || phone.isNullOrBlank()) {
            null
        } else {
            LocalPhoneSession(
                userId = uid,
                phoneNumber = phone,
                displayName = prefs[Keys.ACTIVE_DISPLAY_NAME] ?: "Sovereign",
                profileCreated = prefs[Keys.PROFILE_CREATED] ?: false
            )
        }
    }

    val profileFlow: Flow<UserProfile?> = context.localAccountDataStore.data.map { prefs ->
        val uid = prefs[Keys.ACTIVE_USER_ID]
        val created = prefs[Keys.PROFILE_CREATED] ?: false
        if (uid.isNullOrBlank() || !created) {
            null
        } else {
            UserProfile(
                id = uid,
                userId = uid,
                fullName = prefs[Keys.ACTIVE_DISPLAY_NAME] ?: "Sovereign",
                kingdomName = prefs[Keys.KINGDOM_NAME] ?: "Sunrise Keep",
                phoneNumber = prefs[Keys.ACTIVE_PHONE],
                avatarId = prefs[Keys.AVATAR_ID] ?: "royal_knight",
                bannerColor = prefs[Keys.BANNER_COLOR] ?: "purple",
                bannerEmblem = prefs[Keys.BANNER_EMBLEM] ?: "crown",
                level = prefs[Keys.LEVEL] ?: 1L,
                xp = prefs[Keys.XP] ?: 0L,
                coins = prefs[Keys.COINS] ?: 150L,
                shields = prefs[Keys.SHIELDS] ?: 1L,
                totalSteps = prefs[Keys.TOTAL_STEPS] ?: 0L,
                todaySteps = prefs[Keys.TODAY_STEPS] ?: 0L,
                todayDistanceMeters = prefs[Keys.TODAY_DISTANCE] ?: 0.0,
                todayCalories = prefs[Keys.TODAY_CALORIES] ?: 0L,
                todayDurationSec = prefs[Keys.TODAY_DURATION] ?: 0L,
                totalAreaSqM = prefs[Keys.TOTAL_AREA] ?: 0.0,
                territoryCount = prefs[Keys.TERRITORY_COUNT] ?: 0L,
                battlesWon = prefs[Keys.BATTLES_WON] ?: 0L,
                battlesLost = prefs[Keys.BATTLES_LOST] ?: 0L,
                streakDays = prefs[Keys.STREAK_DAYS] ?: 1L,
                lastDailyRewardDay = prefs[Keys.LAST_REWARD_DAY] ?: 0L,
                lastDailyRewardEpochDay = prefs[Keys.LAST_REWARD_EPOCH] ?: 0L,
                hideHomeZone = prefs[Keys.HIDE_HOME_ZONE] ?: true,
                safetyWarningsEnabled = prefs[Keys.SAFETY_WARNINGS] ?: true,
                notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
                darkModeEnabled = prefs[Keys.DARK_MODE] ?: true,
                demoModeEnabled = prefs[Keys.DEMO_MODE] ?: false,
                city = prefs[Keys.CITY] ?: "San Francisco",
                state = prefs[Keys.STATE] ?: "California",
                country = prefs[Keys.COUNTRY] ?: "United States"
            )
        }
    }

    suspend fun signInLocalPhone(phoneE164: String, displayName: String?) {
        val cleanDigits = phoneE164.filter { it.isDigit() }
        val uid = "local_phone_$cleanDigits"
        val current = context.localAccountDataStore.data.first()
        val sameAccount = current[Keys.ACTIVE_PHONE] == phoneE164 && (current[Keys.PROFILE_CREATED] == true)
        context.localAccountDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_USER_ID] = uid
            prefs[Keys.ACTIVE_PHONE] = phoneE164
            if (!displayName.isNullOrBlank()) {
                prefs[Keys.ACTIVE_DISPLAY_NAME] = displayName.trim().take(80)
            } else if (prefs[Keys.ACTIVE_DISPLAY_NAME].isNullOrBlank()) {
                prefs[Keys.ACTIVE_DISPLAY_NAME] = "Sovereign"
            }
            if (!sameAccount) {
                prefs[Keys.PROFILE_CREATED] = false
            }
        }
    }

    suspend fun saveProfile(profile: UserProfile) {
        context.localAccountDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_USER_ID] = profile.userId
            prefs[Keys.ACTIVE_DISPLAY_NAME] = profile.fullName
            profile.phoneNumber?.let { prefs[Keys.ACTIVE_PHONE] = it }
            prefs[Keys.PROFILE_CREATED] = true
            prefs[Keys.KINGDOM_NAME] = profile.kingdomName
            prefs[Keys.AVATAR_ID] = profile.avatarId
            prefs[Keys.BANNER_COLOR] = profile.bannerColor
            prefs[Keys.BANNER_EMBLEM] = profile.bannerEmblem
            prefs[Keys.CITY] = profile.city
            prefs[Keys.STATE] = profile.state
            prefs[Keys.COUNTRY] = profile.country
            prefs[Keys.LEVEL] = profile.level
            prefs[Keys.XP] = profile.xp
            prefs[Keys.COINS] = profile.coins
            prefs[Keys.SHIELDS] = profile.shields
            prefs[Keys.TOTAL_STEPS] = profile.totalSteps
            prefs[Keys.TODAY_STEPS] = profile.todaySteps
            prefs[Keys.TODAY_DISTANCE] = profile.todayDistanceMeters
            prefs[Keys.TODAY_CALORIES] = profile.todayCalories
            prefs[Keys.TODAY_DURATION] = profile.todayDurationSec
            prefs[Keys.TOTAL_AREA] = profile.totalAreaSqM
            prefs[Keys.TERRITORY_COUNT] = profile.territoryCount
            prefs[Keys.BATTLES_WON] = profile.battlesWon
            prefs[Keys.BATTLES_LOST] = profile.battlesLost
            prefs[Keys.STREAK_DAYS] = profile.streakDays
            prefs[Keys.LAST_REWARD_DAY] = profile.lastDailyRewardDay
            prefs[Keys.LAST_REWARD_EPOCH] = profile.lastDailyRewardEpochDay
            prefs[Keys.HIDE_HOME_ZONE] = profile.hideHomeZone
            prefs[Keys.SAFETY_WARNINGS] = profile.safetyWarningsEnabled
            prefs[Keys.NOTIFICATIONS_ENABLED] = profile.notificationsEnabled
            prefs[Keys.DARK_MODE] = profile.darkModeEnabled
            prefs[Keys.DEMO_MODE] = profile.demoModeEnabled
        }
    }

    suspend fun signOut() {
        context.localAccountDataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_USER_ID)
        }
    }

    suspend fun deleteLocalAccount() {
        context.localAccountDataStore.edit { it.clear() }
    }
}
