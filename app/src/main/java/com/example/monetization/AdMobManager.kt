package com.example.monetization

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.lang.ref.WeakReference
import com.example.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

data class RewardedAdUiState(
    val isLoading: Boolean = false,
    val isReady: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Central AdMob configuration & initialization manager for Kingdom Walker.
 *
 * Build Variant Separation:
 * - Debug builds (`BuildConfig.ADMOB_USE_TEST_ADS == true`):
 *   Always uses Google's official test Ad Unit IDs and registers the Android Emulator test device
 *   to protect the publisher's AdMob account from invalid traffic during development and personal testing.
 * - Release / Production builds (`BuildConfig.ADMOB_USE_TEST_ADS == false`):
 *   Uses your production AdMob App ID (`ca-app-pub-5903493311782903~3703743499`) and production Ad Unit IDs
 *   from BuildConfig / `.env`, logging an explicit warning if any ad unit is still set to a Google test prefix.
 */
object AdMobManager {
    const val TAG = "AdMobManager"

    // Google's official sample publisher prefix & test Ad Unit IDs (for debug builds and personal testing)
    private const val GOOGLE_TEST_PUBLISHER_PREFIX = "ca-app-pub-3940256099942544"
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"
    const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"

    // Your verified production AdMob IDs
    const val PROD_APP_ID = "ca-app-pub-5903493311782903~3703743499"
    const val PROD_BANNER_ID = "ca-app-pub-5903493311782903/3548433460"
    const val PROD_REWARDED_ID = "ca-app-pub-5903493311782903/9829489523"
    const val PROD_INTERSTITIAL_ID = "ca-app-pub-5903493311782903/8716999669"

    // Obsolete / mismatched unit fragments that must never override the verified AdMob IDs
    private val OBSOLETE_ID_FRAGMENTS = listOf(
        "7976964760", // Obsolete Banner Ad Unit ID
        "4861746640", // Interstitial unit previously misassigned to Rewarded
        "5538910203"  // Obsolete App ID suffix
    )

    private val initializing = AtomicBoolean(false)
    private val initialized = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val readyCallbacks = ConcurrentLinkedQueue<() -> Unit>()

    /** True only when explicitly configured to serve Google sample test ads (`ADMOB_USE_TEST_ADS == true`). */
    val useTestAds: Boolean
        get() = BuildConfig.ADMOB_USE_TEST_ADS

    fun isObsoleteId(id: String): Boolean {
        val trimmed = id.trim()
        return OBSOLETE_ID_FRAGMENTS.any { fragment -> trimmed.contains(fragment) }
    }

    /** Active AdMob App ID configured via environment variables / BuildConfig / AndroidManifest. */
    val configuredAppId: String
        get() = BuildConfig.ADMOB_PROD_APP_ID.trim()
            .takeIf { it.isNotBlank() && it.contains("~") && !isGoogleTestId(it) && !isObsoleteId(it) }
            ?: BuildConfig.ADMOB_APP_ID.trim()
                .takeIf { it.isNotBlank() && it.contains("~") && !isGoogleTestId(it) && !isObsoleteId(it) }
            ?: PROD_APP_ID

    private fun isValidAdUnitId(id: String): Boolean =
        id.isNotBlank() &&
            id.startsWith("ca-app-pub-") &&
            id.contains("/") &&
            !id.contains("~") &&
            !isObsoleteId(id)

    /**
     * Active Banner Ad Unit ID:
     * - Test mode -> Google official test banner (`ca-app-pub-3940256099942544/6300978111`)
     * - Production mode -> Verified Banner Ad Unit ID (`ca-app-pub-5903493311782903/3548433460`)
     */
    val bannerUnitId: String
        get() {
            if (useTestAds) return TEST_BANNER_ID
            val prodProp = BuildConfig.ADMOB_PROD_BANNER_ID.trim()
            val envProp = BuildConfig.ADMOB_BANNER_UNIT_ID.trim()
            return when {
                isValidAdUnitId(prodProp) && !isGoogleTestId(prodProp) -> prodProp
                isValidAdUnitId(envProp) && !isGoogleTestId(envProp) -> envProp
                else -> PROD_BANNER_ID
            }
        }

    /**
     * Active Rewarded Ad Unit ID:
     * - Test mode -> Google official test rewarded (`ca-app-pub-3940256099942544/5224354917`)
     * - Production mode -> Verified Rewarded Ad Unit ID (`ca-app-pub-5903493311782903/9829489523`)
     */
    val rewardedUnitId: String
        get() {
            if (useTestAds) return TEST_REWARDED_ID
            val prodProp = BuildConfig.ADMOB_PROD_REWARDED_ID.trim()
            val envProp = BuildConfig.ADMOB_REWARDED_UNIT_ID.trim()
            return when {
                isValidAdUnitId(prodProp) && !isGoogleTestId(prodProp) -> prodProp
                isValidAdUnitId(envProp) && !isGoogleTestId(envProp) -> envProp
                else -> PROD_REWARDED_ID
            }
        }

    /**
     * Active Interstitial Ad Unit ID:
     * - Test mode -> Google official test interstitial (`ca-app-pub-3940256099942544/1033173712`)
     * - Production mode -> Verified Interstitial Ad Unit ID (`ca-app-pub-5903493311782903/8716999669`)
     */
    val interstitialUnitId: String
        get() {
            if (useTestAds) return TEST_INTERSTITIAL_ID
            val prodProp = BuildConfig.ADMOB_PROD_INTERSTITIAL_ID.trim()
            val envProp = BuildConfig.ADMOB_INTERSTITIAL_UNIT_ID.trim()
            return when {
                isValidAdUnitId(prodProp) && !isGoogleTestId(prodProp) -> prodProp
                isValidAdUnitId(envProp) && !isGoogleTestId(envProp) -> envProp
                else -> PROD_INTERSTITIAL_ID
            }
        }

    fun isGoogleTestId(adOrAppId: String): Boolean =
        adOrAppId.trim().startsWith(GOOGLE_TEST_PUBLISHER_PREFIX)

    /**
     * Ordered candidate Banner Ad Unit IDs to try:
     * In production mode (`useTestAds == false`), ONLY uses your verified production Banner Unit ID
     * (`ca-app-pub-5903493311782903/3548433460`) and NEVER falls back to Google's sample test ad unit.
     */
    fun bannerCandidateUnitIds(): List<String> {
        if (useTestAds) return listOf(TEST_BANNER_ID)
        return listOf(
            bannerUnitId,
            PROD_BANNER_ID
        ).map { it.trim() }
            .filter { isValidAdUnitId(it) && !isGoogleTestId(it) }
            .distinct()
            .ifEmpty { listOf(PROD_BANNER_ID) }
    }

    /**
     * Ordered candidate Rewarded Ad Unit IDs to try:
     * In production mode (`useTestAds == false`), ONLY uses your verified production Rewarded Unit ID
     * (`ca-app-pub-5903493311782903/9829489523`) and NEVER falls back to Google's sample test unit.
     */
    fun rewardedCandidateUnitIds(): List<String> {
        if (useTestAds) return listOf(TEST_REWARDED_ID)
        return listOf(
            rewardedUnitId,
            PROD_REWARDED_ID
        ).map { it.trim() }
            .filter { isValidAdUnitId(it) && !isGoogleTestId(it) }
            .distinct()
            .ifEmpty { listOf(PROD_REWARDED_ID) }
    }

    /**
     * Ordered candidate Interstitial Ad Unit IDs to try:
     * In production mode (`useTestAds == false`), ONLY uses your verified production Interstitial Unit ID
     * (`ca-app-pub-5903493311782903/8716999669`) and NEVER falls back to Google's sample test unit.
     */
    fun interstitialCandidateUnitIds(): List<String> {
        if (useTestAds) return listOf(TEST_INTERSTITIAL_ID)
        return listOf(
            interstitialUnitId,
            PROD_INTERSTITIAL_ID
        ).map { it.trim() }
            .filter { isValidAdUnitId(it) && !isGoogleTestId(it) }
            .distinct()
            .ifEmpty { listOf(PROD_INTERSTITIAL_ID) }
    }

    /**
     * Initializes Google Mobile Ads SDK once and invokes [onReady] on the main thread when ready.
     * Logs full diagnostics for manifest App ID, build variant mode, and active Ad Unit IDs.
     */
    fun initialize(context: Context, onReady: (() -> Unit)? = null) {
        if (onReady != null) {
            if (initialized.get()) {
                mainHandler.post(onReady)
                return
            }
            readyCallbacks.add(onReady)
        }

        if (!initializing.compareAndSet(false, true)) {
            return
        }

        val appCtx = context.applicationContext
        runCatching {
            val manifestAppId = readManifestAdMobAppId(appCtx)
            val modeLabel = if (useTestAds) "TEST_ADS" else "PRODUCTION_ADS"
            Log.i(
                TAG,
                "Initializing Google Mobile Ads SDK | Variant=${BuildConfig.BUILD_TYPE} ($modeLabel) | " +
                    "ManifestAppId=$manifestAppId | ConfiguredAppId=$configuredAppId | " +
                    "BannerUnit=$bannerUnitId | RewardedUnit=$rewardedUnitId | InterstitialUnit=$interstitialUnitId"
            )

            val reqConfigBuilder = RequestConfiguration.Builder()
            if (useTestAds) {
                reqConfigBuilder.setTestDeviceIds(listOf(AdRequest.DEVICE_ID_EMULATOR))
            } else {
                reqConfigBuilder.setTestDeviceIds(emptyList())
            }
            MobileAds.setRequestConfiguration(reqConfigBuilder.build())

            MobileAds.initialize(appCtx) { status ->
                initialized.set(true)
                val adapters = status.adapterStatusMap.entries.joinToString { (name, st) ->
                    "$name=${st.initializationState}(${st.latency}ms)"
                }
                Log.i(TAG, "Google Mobile Ads SDK initialized ($modeLabel) | Adapters: [$adapters]")
                drainReadyCallbacks()
            }
        }.onFailure { err ->
            Log.e(TAG, "Google Mobile Ads SDK initialization failed: ${err.message}", err)
            initialized.set(true)
            drainReadyCallbacks()
        }
    }

    private fun drainReadyCallbacks() {
        mainHandler.post {
            while (true) {
                val cb = readyCallbacks.poll() ?: break
                runCatching { cb() }.onFailure { Log.w(TAG, "AdMob post-init callback error: ${it.message}") }
            }
        }
    }

    private fun readManifestAdMobAppId(context: Context): String = runCatching {
        val appInfo = context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA
        )
        appInfo.metaData?.getString("com.google.android.gms.ads.APPLICATION_ID").orEmpty()
    }.getOrDefault("")
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

class RewardedAdController(private val appContext: Context) {
    private var rewardedAd: RewardedAd? = null
    private var loadedUnitId: String = AdMobManager.rewardedUnitId
    private var activityRef: WeakReference<Activity>? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var loadStartedAtMillis: Long = 0L
    private var loadAttemptId: Int = 0
    private var backgroundRetryCount: Int = 0
    private var retryRunnable: Runnable? = null
    private var watchdogRunnable: Runnable? = null

    private data class PendingShowRequest(
        val activityRef: WeakReference<Activity>,
        val onEarnedReward: () -> Unit,
        val onStatusMessage: (String) -> Unit
    )

    private var pendingShowRequest: PendingShowRequest? = null

    private val _state = MutableStateFlow(RewardedAdUiState())
    val state: StateFlow<RewardedAdUiState> = _state.asStateFlow()

    companion object {
        private const val LOAD_WATCHDOG_TIMEOUT_MS = 10_000L
        private const val POST_DISMISS_PRELOAD_DELAY_MS = 650L
        private const val AUTO_RETRY_DELAY_MS = 15_000L
        private const val MAX_BACKGROUND_RETRIES = 2
    }

    fun attachActivity(activity: Activity?) {
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            activityRef = WeakReference(activity)
        }
    }

    private fun activeContextForLoad(): Context {
        val act = activityRef?.get()
        return if (act != null && !act.isFinishing && !act.isDestroyed) act else appContext
    }

    private fun cancelScheduledTimers() {
        retryRunnable?.let { mainHandler.removeCallbacks(it) }
        retryRunnable = null
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
    }

    fun preloadIfNeeded(
        isSubscribed: Boolean,
        activity: Activity? = null,
        forceReload: Boolean = false
    ) {
        attachActivity(activity)
        if (isSubscribed) {
            cancelScheduledTimers()
            pendingShowRequest = null
            rewardedAd = null
            _state.value = RewardedAdUiState(isLoading = false, isReady = false, errorMessage = null)
            return
        }

        if (!forceReload && rewardedAd != null) {
            _state.value = RewardedAdUiState(isLoading = false, isReady = true, errorMessage = null)
            return
        }

        val now = System.currentTimeMillis()
        val isStuckLoading = _state.value.isLoading && (now - loadStartedAtMillis > LOAD_WATCHDOG_TIMEOUT_MS)
        if (!forceReload && _state.value.isLoading && !isStuckLoading) {
            return
        }

        cancelScheduledTimers()
        if (forceReload) {
            rewardedAd = null
        }

        val candidates = AdMobManager.rewardedCandidateUnitIds()
        val currentAttempt = ++loadAttemptId
        loadStartedAtMillis = now
        _state.value = RewardedAdUiState(isLoading = true, isReady = false, errorMessage = null)

        val timeoutTask = Runnable {
            if (loadAttemptId == currentAttempt && _state.value.isLoading && rewardedAd == null) {
                Log.w(AdMobManager.TAG, "[RewardedAd] Load watchdog timeout after ${LOAD_WATCHDOG_TIMEOUT_MS}ms — resetting loader state")
                _state.value = RewardedAdUiState(
                    isLoading = false,
                    isReady = false,
                    errorMessage = "Ad request timed out. Tap Watch Ad to retry."
                )
                val pending = pendingShowRequest
                pendingShowRequest = null
                pending?.onStatusMessage?.invoke("Ad request timed out. Tap Watch Ad to try again.")
            }
        }
        watchdogRunnable = timeoutTask
        mainHandler.postDelayed(timeoutTask, LOAD_WATCHDOG_TIMEOUT_MS)

        AdMobManager.initialize(appContext) {
            loadCandidateAtIndex(candidates, 0, currentAttempt)
        }
    }

    private fun scheduleBackgroundRetry() {
        retryRunnable?.let { mainHandler.removeCallbacks(it) }
        if (backgroundRetryCount >= MAX_BACKGROUND_RETRIES) {
            Log.d(AdMobManager.TAG, "[RewardedAd] Skipping background retry (max retries reached; will retry on user tap)")
            return
        }
        val hostActivity = activityRef?.get()
        if (hostActivity == null || hostActivity.isFinishing || hostActivity.isDestroyed) {
            return
        }
        backgroundRetryCount++
        val delayMs = AUTO_RETRY_DELAY_MS * backgroundRetryCount
        val task = Runnable {
            val activeHost = activityRef?.get()
            if (rewardedAd == null && !_state.value.isLoading && activeHost != null && !activeHost.isFinishing && !activeHost.isDestroyed) {
                Log.i(AdMobManager.TAG, "[RewardedAd] Running scheduled background retry ($backgroundRetryCount/$MAX_BACKGROUND_RETRIES)...")
                preloadIfNeeded(isSubscribed = false)
            }
        }
        retryRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun loadCandidateAtIndex(candidates: List<String>, index: Int, attemptId: Int) {
        if (attemptId != loadAttemptId) return
        if (index >= candidates.size) {
            cancelScheduledTimers()
            rewardedAd = null
            _state.value = RewardedAdUiState(
                isLoading = false,
                isReady = false,
                errorMessage = "Ad not ready right now. Tap to retry."
            )
            return
        }
        val unitId = candidates[index]
        val isTestUnit = AdMobManager.isGoogleTestId(unitId)
        val loadContext = activeContextForLoad()
        Log.i(
            AdMobManager.TAG,
            "[RewardedAd] Requesting ad (${index + 1}/${candidates.size}) | unitId=$unitId | isTestUnit=$isTestUnit | context=${loadContext.javaClass.simpleName} | buildType=${BuildConfig.BUILD_TYPE}"
        )
        runCatching {
            RewardedAd.load(
                loadContext,
                unitId,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        if (attemptId != loadAttemptId) return
                        cancelScheduledTimers()
                        backgroundRetryCount = 0
                        rewardedAd = ad
                        loadedUnitId = unitId
                        _state.value = RewardedAdUiState(isLoading = false, isReady = true, errorMessage = null)
                        Log.i(
                            AdMobManager.TAG,
                            "[RewardedAd] Loaded successfully | unitId=$unitId | responseId=${ad.responseInfo.responseId} | adapter=${ad.responseInfo.mediationAdapterClassName}"
                        )

                        // If the user tapped "Watch Ad" while it was loading, automatically show it right away!
                        val pending = pendingShowRequest
                        if (pending != null) {
                            pendingShowRequest = null
                            val act = pending.activityRef.get() ?: activityRef?.get()
                            if (act != null && !act.isFinishing && !act.isDestroyed) {
                                Log.i(AdMobManager.TAG, "[RewardedAd] Auto-showing queued rewarded ad after load completed")
                                presentLoadedAd(
                                    ad = ad,
                                    unitId = unitId,
                                    activity = act,
                                    onEarnedReward = pending.onEarnedReward,
                                    onStatusMessage = pending.onStatusMessage
                                )
                            }
                        }
                    }

                    override fun onAdFailedToLoad(loadError: LoadAdError) {
                        if (attemptId != loadAttemptId) return
                        Log.w(
                            AdMobManager.TAG,
                            "[RewardedAd] Failed to load | unitId=$unitId | code=${loadError.code} | domain=${loadError.domain} | message=${loadError.message}"
                        )
                        if (index + 1 < candidates.size) {
                            Log.i(AdMobManager.TAG, "[RewardedAd] Retrying with fallback unit (${candidates[index + 1]})")
                            loadCandidateAtIndex(candidates, index + 1, attemptId)
                        } else {
                            cancelScheduledTimers()
                            rewardedAd = null
                            val friendlyError = formatAdLoadError(loadError)
                            _state.value = RewardedAdUiState(
                                isLoading = false,
                                isReady = false,
                                errorMessage = friendlyError
                            )
                            val pending = pendingShowRequest
                            pendingShowRequest = null
                            pending?.onStatusMessage?.invoke(friendlyError)
                            scheduleBackgroundRetry()
                        }
                    }
                }
            )
        }.onFailure { err ->
            if (attemptId != loadAttemptId) return
            Log.e(AdMobManager.TAG, "[RewardedAd] Exception during load request: ${err.message}", err)
            if (index + 1 < candidates.size) {
                loadCandidateAtIndex(candidates, index + 1, attemptId)
            } else {
                cancelScheduledTimers()
                rewardedAd = null
                val msg = err.message ?: "Could not load AdMob ad."
                _state.value = RewardedAdUiState(
                    isLoading = false,
                    isReady = false,
                    errorMessage = msg
                )
                val pending = pendingShowRequest
                pendingShowRequest = null
                pending?.onStatusMessage?.invoke(msg)
                scheduleBackgroundRetry()
            }
        }
    }

    private fun formatAdLoadError(loadError: LoadAdError): String = when (loadError.code) {
        AdRequest.ERROR_CODE_NO_FILL ->
            "AdMob has no video ad available right now (No Fill / cooldown). Retrying automatically in a few seconds..."
        AdRequest.ERROR_CODE_NETWORK_ERROR ->
            "Network error while loading AdMob ad. Check your connection and tap Watch Ad again."
        else ->
            "AdMob ad is preparing (${loadError.message}). Retrying automatically..."
    }

    fun showRewardedAd(
        activity: Activity?,
        isSubscribed: Boolean,
        remainingAdsToday: Int,
        onEarnedReward: () -> Unit,
        onStatusMessage: (String) -> Unit
    ) {
        attachActivity(activity)
        if (isSubscribed) {
            onStatusMessage("Ad-Free Pro subscription is active — ads are disabled.")
            return
        }
        if (remainingAdsToday <= 0) {
            onStatusMessage("Daily limit reached (10/10 ads watched). Come back tomorrow!")
            return
        }
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onStatusMessage("Unable to open ad right now. Please try again.")
            return
        }

        val ad = rewardedAd
        if (ad == null) {
            // Queue auto-show so the ad opens automatically the moment loading finishes!
            pendingShowRequest = PendingShowRequest(
                activityRef = WeakReference(activity),
                onEarnedReward = onEarnedReward,
                onStatusMessage = onStatusMessage
            )
            onStatusMessage("Loading AdMob video ad... it will open automatically in a moment.")
            val isStaleLoad = !_state.value.isLoading ||
                (System.currentTimeMillis() - loadStartedAtMillis > 5_000L)
            backgroundRetryCount = 0
            preloadIfNeeded(
                isSubscribed = false,
                activity = activity,
                forceReload = isStaleLoad
            )
            return
        }

        pendingShowRequest = null
        presentLoadedAd(
            ad = ad,
            unitId = loadedUnitId,
            activity = activity,
            onEarnedReward = onEarnedReward,
            onStatusMessage = onStatusMessage
        )
    }

    private fun presentLoadedAd(
        ad: RewardedAd,
        unitId: String,
        activity: Activity,
        onEarnedReward: () -> Unit,
        onStatusMessage: (String) -> Unit
    ) {
        // Clear current reference immediately so it cannot be shown twice
        rewardedAd = null
        _state.value = RewardedAdUiState(isLoading = false, isReady = false, errorMessage = null)

        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                Log.i(AdMobManager.TAG, "[RewardedAd] Shown full screen | unitId=$unitId")
            }

            override fun onAdImpression() {
                Log.i(
                    AdMobManager.TAG,
                    "[RewardedAd] Impression recorded | unitId=$unitId | isTestUnit=${AdMobManager.isGoogleTestId(unitId)}"
                )
            }

            override fun onAdClicked() {
                Log.i(AdMobManager.TAG, "[RewardedAd] Clicked | unitId=$unitId")
            }

            override fun onAdDismissedFullScreenContent() {
                Log.i(AdMobManager.TAG, "[RewardedAd] Dismissed | unitId=$unitId | rewardEarned=$earned")
                if (!earned) {
                    onStatusMessage("Watch the full ad to earn your Step Coins.")
                }
                // Wait 650ms for AdActivity teardown and MainActivity resume before preloading the next ad
                mainHandler.postDelayed({
                    preloadIfNeeded(isSubscribed = false, activity = activityRef?.get(), forceReload = true)
                }, POST_DISMISS_PRELOAD_DELAY_MS)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(
                    AdMobManager.TAG,
                    "[RewardedAd] Failed to show | unitId=$unitId | code=${adError.code} | message=${adError.message}"
                )
                _state.value = RewardedAdUiState(
                    isLoading = false,
                    isReady = false,
                    errorMessage = adError.message
                )
                onStatusMessage("Could not display ad (${adError.message}). Reloading next ad...")
                mainHandler.postDelayed({
                    preloadIfNeeded(isSubscribed = false, activity = activityRef?.get(), forceReload = true)
                }, POST_DISMISS_PRELOAD_DELAY_MS)
            }
        }

        ad.show(activity) { rewardItem ->
            if (!earned) {
                earned = true
                Log.i(
                    AdMobManager.TAG,
                    "[RewardedAd] Reward completed | unitId=$unitId | type=${rewardItem.type} | amount=${rewardItem.amount} -> crediting +15 Step Coins"
                )
                onEarnedReward()
            }
        }
    }

    fun cancelPendingShow() {
        pendingShowRequest = null
    }
}

/**
 * Interstitial Ad controller triggered ONLY on explicit reward/withdrawal button actions.
 * Never shown while battling or using the map. Disabled automatically for Pro subscribers.
 */
class InterstitialAdController(private val appContext: Context) {
    private var interstitialAd: InterstitialAd? = null
    private var loadedUnitId: String = AdMobManager.interstitialUnitId
    private var isLoading: Boolean = false
    private var loadStartedAtMillis: Long = 0L
    private var lastShownAtMillis: Long = 0L
    private var activityRef: WeakReference<Activity>? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        private const val MIN_INTERSTITIAL_INTERVAL_MS = 20_000L
        private const val LOAD_WATCHDOG_TIMEOUT_MS = 10_000L
        private const val POST_DISMISS_PRELOAD_DELAY_MS = 650L
    }

    fun attachActivity(activity: Activity?) {
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            activityRef = WeakReference(activity)
        }
    }

    private fun activeContextForLoad(): Context {
        val act = activityRef?.get()
        return if (act != null && !act.isFinishing && !act.isDestroyed) act else appContext
    }

    fun preloadIfNeeded(isSubscribed: Boolean, activity: Activity? = null) {
        attachActivity(activity)
        if (isSubscribed) {
            interstitialAd = null
            isLoading = false
            return
        }
        val now = System.currentTimeMillis()
        val isStuck = isLoading && (now - loadStartedAtMillis > LOAD_WATCHDOG_TIMEOUT_MS)
        if (interstitialAd != null || (isLoading && !isStuck)) return

        val candidates = AdMobManager.interstitialCandidateUnitIds()
        isLoading = true
        loadStartedAtMillis = now

        AdMobManager.initialize(appContext) {
            loadCandidateAtIndex(candidates, 0)
        }
    }

    private fun loadCandidateAtIndex(candidates: List<String>, index: Int) {
        if (index >= candidates.size) {
            interstitialAd = null
            isLoading = false
            return
        }
        val unitId = candidates[index]
        val isTestUnit = AdMobManager.isGoogleTestId(unitId)
        val loadContext = activeContextForLoad()
        Log.i(
            AdMobManager.TAG,
            "[InterstitialAd] Requesting ad (${index + 1}/${candidates.size}) | unitId=$unitId | isTestUnit=$isTestUnit | context=${loadContext.javaClass.simpleName} | buildType=${BuildConfig.BUILD_TYPE}"
        )
        runCatching {
            InterstitialAd.load(
                loadContext,
                unitId,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialAd = ad
                        loadedUnitId = unitId
                        isLoading = false
                        Log.i(
                            AdMobManager.TAG,
                            "[InterstitialAd] Loaded successfully | unitId=$unitId | responseId=${ad.responseInfo.responseId}"
                        )
                    }

                    override fun onAdFailedToLoad(loadError: LoadAdError) {
                        Log.w(
                            AdMobManager.TAG,
                            "[InterstitialAd] Failed to load | unitId=$unitId | code=${loadError.code} | message=${loadError.message}"
                        )
                        if (index + 1 < candidates.size) {
                            loadCandidateAtIndex(candidates, index + 1)
                        } else {
                            interstitialAd = null
                            isLoading = false
                        }
                    }
                }
            )
        }.onFailure { err ->
            Log.e(AdMobManager.TAG, "[InterstitialAd] Exception during load: ${err.message}", err)
            if (index + 1 < candidates.size) {
                loadCandidateAtIndex(candidates, index + 1)
            } else {
                interstitialAd = null
                isLoading = false
            }
        }
    }

    fun showIfAvailable(
        activity: Activity?,
        isSubscribed: Boolean,
        transitionName: String = "transition",
        onDismissed: () -> Unit = {}
    ) {
        attachActivity(activity)
        if (isSubscribed || activity == null || activity.isFinishing || activity.isDestroyed) {
            onDismissed()
            return
        }
        val now = System.currentTimeMillis()
        if (lastShownAtMillis > 0L && now - lastShownAtMillis < MIN_INTERSTITIAL_INTERVAL_MS) {
            Log.d(
                AdMobManager.TAG,
                "[InterstitialAd] Skipped at '$transitionName' (cooldown active: ${(MIN_INTERSTITIAL_INTERVAL_MS - (now - lastShownAtMillis)) / 1000}s remaining)"
            )
            onDismissed()
            return
        }
        val ad = interstitialAd
        if (ad == null) {
            preloadIfNeeded(isSubscribed = false, activity = activity)
            onDismissed()
            return
        }
        interstitialAd = null
        val unitId = loadedUnitId
        lastShownAtMillis = now
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                Log.i(AdMobManager.TAG, "[InterstitialAd] Shown full screen at '$transitionName' | unitId=$unitId")
            }

            override fun onAdImpression() {
                Log.i(
                    AdMobManager.TAG,
                    "[InterstitialAd] Impression recorded at '$transitionName' | unitId=$unitId | isTestUnit=${AdMobManager.isGoogleTestId(unitId)}"
                )
            }

            override fun onAdClicked() {
                Log.i(AdMobManager.TAG, "[InterstitialAd] Clicked | unitId=$unitId")
            }

            override fun onAdDismissedFullScreenContent() {
                Log.i(AdMobManager.TAG, "[InterstitialAd] Dismissed at '$transitionName' | unitId=$unitId")
                mainHandler.postDelayed({
                    preloadIfNeeded(isSubscribed = false, activity = activityRef?.get())
                }, POST_DISMISS_PRELOAD_DELAY_MS)
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(
                    AdMobManager.TAG,
                    "[InterstitialAd] Failed to show at '$transitionName' | unitId=$unitId | code=${adError.code} | message=${adError.message}"
                )
                mainHandler.postDelayed({
                    preloadIfNeeded(isSubscribed = false, activity = activityRef?.get())
                }, POST_DISMISS_PRELOAD_DELAY_MS)
                onDismissed()
            }
        }
        ad.show(activity)
    }
}

/**
 * Renders an AdMob Banner Ad ONLY for Free users.
 * Binds to Activity context and Lifecycle (resume/pause/destroy), and automatically retries loading
 * on transient No-Fill (Code 3) or network recovery so the banner doesn't remain blank for the whole session.
 */
@Composable
fun AdMobBannerSlot(
    isSubscribed: Boolean,
    modifier: Modifier = Modifier
) {
    if (isSubscribed) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hostContext = remember(context) { context.findHostActivity() ?: context }
    val candidates = remember { AdMobManager.bannerCandidateUnitIds() }
    val candidateIndexState = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val activeUnitId = candidates.getOrElse(candidateIndexState.intValue) { AdMobManager.PROD_BANNER_ID }
    var isBannerLoaded by remember { mutableStateOf(false) }
    var isRequestInFlight by remember { mutableStateOf(false) }
    var bannerRetryAttempts by remember(activeUnitId) { androidx.compose.runtime.mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val adView = remember(hostContext, activeUnitId) {
        AdView(hostContext).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = activeUnitId
        }
    }

    DisposableEffect(adView, activeUnitId, lifecycleOwner) {
        val retryRunnable = object : Runnable {
            override fun run() {
                if (!isBannerLoaded && !isRequestInFlight) {
                    isRequestInFlight = true
                    Log.i(
                        AdMobManager.TAG,
                        "[BannerAd] Retrying banner request | unitId=$activeUnitId | buildType=${BuildConfig.BUILD_TYPE}"
                    )
                    runCatching { adView.loadAd(AdRequest.Builder().build()) }
                        .onFailure { isRequestInFlight = false }
                }
            }
        }

        adView.adListener = object : AdListener() {
            override fun onAdLoaded() {
                isRequestInFlight = false
                isBannerLoaded = true
                bannerRetryAttempts = 0
                mainHandler.removeCallbacks(retryRunnable)
                Log.i(
                    AdMobManager.TAG,
                    "[BannerAd] Loaded successfully | unitId=$activeUnitId | isTestUnit=${AdMobManager.isGoogleTestId(activeUnitId)} | responseId=${adView.responseInfo?.responseId}"
                )
            }

            override fun onAdFailedToLoad(loadError: LoadAdError) {
                isRequestInFlight = false
                Log.w(
                    AdMobManager.TAG,
                    "[BannerAd] Failed to load | unitId=$activeUnitId | code=${loadError.code} | domain=${loadError.domain} | message=${loadError.message}"
                )
                val nextIdx = candidateIndexState.intValue + 1
                if (nextIdx < candidates.size) {
                    Log.i(AdMobManager.TAG, "[BannerAd] Retrying with fallback banner unit (${candidates[nextIdx]})")
                    candidateIndexState.intValue = nextIdx
                } else if (bannerRetryAttempts < 3) {
                    bannerRetryAttempts++
                    val backoffMs = 30_000L * bannerRetryAttempts
                    mainHandler.removeCallbacks(retryRunnable)
                    mainHandler.postDelayed(retryRunnable, backoffMs)
                } else {
                    mainHandler.removeCallbacks(retryRunnable)
                }
            }

            override fun onAdImpression() {
                Log.i(
                    AdMobManager.TAG,
                    "[BannerAd] Impression recorded | unitId=$activeUnitId | isTestUnit=${AdMobManager.isGoogleTestId(activeUnitId)}"
                )
            }

            override fun onAdClicked() {
                Log.i(AdMobManager.TAG, "[BannerAd] Clicked | unitId=$activeUnitId")
            }

            override fun onAdOpened() {
                Log.d(AdMobManager.TAG, "[BannerAd] Opened overlay | unitId=$activeUnitId")
            }

            override fun onAdClosed() {
                Log.d(AdMobManager.TAG, "[BannerAd] Closed overlay | unitId=$activeUnitId")
            }
        }

        AdMobManager.initialize(hostContext) {
            if (!isBannerLoaded && !isRequestInFlight) {
                isRequestInFlight = true
                Log.i(
                    AdMobManager.TAG,
                    "[BannerAd] Requesting ad (${candidateIndexState.intValue + 1}/${candidates.size}) | unitId=$activeUnitId | isTestUnit=${AdMobManager.isGoogleTestId(activeUnitId)} | buildType=${BuildConfig.BUILD_TYPE}"
                )
                runCatching { adView.loadAd(AdRequest.Builder().build()) }
                    .onFailure { isRequestInFlight = false }
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    runCatching { adView.resume() }
                    if (!isBannerLoaded && !isRequestInFlight && bannerRetryAttempts < 3) {
                        mainHandler.removeCallbacks(retryRunnable)
                        mainHandler.postDelayed(retryRunnable, 1_500L)
                    }
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    mainHandler.removeCallbacks(retryRunnable)
                    runCatching { adView.pause() }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            mainHandler.removeCallbacks(retryRunnable)
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { adView.destroy() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("admob_banner_slot"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(factory = { adView }, update = { })
    }
}

