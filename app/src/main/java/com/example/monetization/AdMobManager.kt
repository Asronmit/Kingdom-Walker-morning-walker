package com.example.monetization

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

data class RewardedAdUiState(
    val isLoading: Boolean = false,
    val isReady: Boolean = false,
    val errorMessage: String? = null
)

object AdMobManager {
    private const val TAG = "AdMobManager"
    private const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
    private const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"

    private val initialized = AtomicBoolean(false)

    val bannerUnitId: String
        get() = BuildConfig.ADMOB_BANNER_UNIT_ID.takeIf { it.isNotBlank() } ?: TEST_BANNER_ID

    val rewardedUnitId: String
        get() = BuildConfig.ADMOB_REWARDED_UNIT_ID.takeIf { it.isNotBlank() } ?: TEST_REWARDED_ID

    fun initialize(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            runCatching {
                if (BuildConfig.DEBUG) {
                    val config = RequestConfiguration.Builder()
                        .setTestDeviceIds(listOf(AdRequest.DEVICE_ID_EMULATOR))
                        .build()
                    MobileAds.setRequestConfiguration(config)
                }
                MobileAds.initialize(context.applicationContext) { status ->
                    Log.d(TAG, "AdMob initialized: ${status.adapterStatusMap.keys}")
                }
            }.onFailure { err ->
                Log.w(TAG, "AdMob initialization skipped: ${err.message}")
            }
        }
    }
}

class RewardedAdController(private val appContext: Context) {
    private var rewardedAd: RewardedAd? = null

    private val _state = MutableStateFlow(RewardedAdUiState())
    val state: StateFlow<RewardedAdUiState> = _state.asStateFlow()

    fun preloadIfNeeded(isSubscribed: Boolean) {
        if (isSubscribed) {
            rewardedAd = null
            _state.value = RewardedAdUiState(isLoading = false, isReady = false, errorMessage = null)
            return
        }
        if (rewardedAd != null || _state.value.isLoading) return

        _state.value = RewardedAdUiState(isLoading = true, isReady = false, errorMessage = null)
        AdMobManager.initialize(appContext)

        runCatching {
            RewardedAd.load(
                appContext,
                AdMobManager.rewardedUnitId,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                        _state.value = RewardedAdUiState(isLoading = false, isReady = true, errorMessage = null)
                    }

                    override fun onAdFailedToLoad(loadError: LoadAdError) {
                        rewardedAd = null
                        _state.value = RewardedAdUiState(
                            isLoading = false,
                            isReady = false,
                            errorMessage = loadError.message.ifBlank { "Ad not ready right now. Tap to retry." }
                        )
                    }
                }
            )
        }.onFailure { err ->
            rewardedAd = null
            _state.value = RewardedAdUiState(
                isLoading = false,
                isReady = false,
                errorMessage = err.message ?: "Could not load AdMob ad."
            )
        }
    }

    fun showRewardedAd(
        activity: Activity?,
        isSubscribed: Boolean,
        remainingAdsToday: Int,
        onEarnedReward: () -> Unit,
        onStatusMessage: (String) -> Unit
    ) {
        if (isSubscribed) {
            onStatusMessage("Ad-Free Pro subscription is active — ads are disabled.")
            return
        }
        if (remainingAdsToday <= 0) {
            onStatusMessage("Daily limit reached (10/10 ads watched). Come back tomorrow!")
            return
        }
        if (activity == null) {
            onStatusMessage("Unable to open ad right now. Please try again.")
            return
        }

        val ad = rewardedAd
        if (ad == null) {
            onStatusMessage("Loading AdMob rewarded ad... tap Watch Ad again in a moment.")
            preloadIfNeeded(isSubscribed = false)
            return
        }

        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                _state.value = RewardedAdUiState(isLoading = false, isReady = false)
                if (!earned) {
                    onStatusMessage("Watch the full ad to earn your Step Coins.")
                }
                preloadIfNeeded(isSubscribed = false)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                rewardedAd = null
                _state.value = RewardedAdUiState(
                    isLoading = false,
                    isReady = false,
                    errorMessage = adError.message
                )
                onStatusMessage("Could not display ad. Reloading...")
                preloadIfNeeded(isSubscribed = false)
            }
        }

        ad.show(activity) {
            if (!earned) {
                earned = true
                onEarnedReward()
            }
        }
    }
}

/**
 * Renders a real AdMob Banner Ad ONLY for Free users.
 * When [isSubscribed] is true, no AdView is created or requested at all.
 */
@Composable
fun AdMobBannerSlot(
    isSubscribed: Boolean,
    modifier: Modifier = Modifier
) {
    if (isSubscribed) return

    val context = LocalContext.current
    val adView = remember(context) {
        AdMobManager.initialize(context)
        AdView(context).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = AdMobManager.bannerUnitId
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    Log.d("AdMobManager", "Banner ad loaded")
                }

                override fun onAdFailedToLoad(loadError: LoadAdError) {
                    Log.w("AdMobManager", "Banner ad failed to load (${loadError.code}): ${loadError.message}")
                }
            }
            loadAd(AdRequest.Builder().build())
        }
    }

    DisposableEffect(adView) {
        onDispose {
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
        AndroidView(factory = { adView })
    }
}
