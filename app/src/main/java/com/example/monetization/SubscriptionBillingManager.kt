package com.example.monetization

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SubscriptionBillingState(
    val billingConnected: Boolean = false,
    val monthlyPrice: String = "₹99 / month",
    val yearlyPrice: String = "₹799 / year",
    val productsLoaded: Boolean = false,
    val isPurchasing: Boolean = false
)

/**
 * Google Play Billing integration for Step Kingdom Ad-Free Pro subscriptions.
 * Product IDs to configure in Google Play Console:
 * - step_kingdom_pro_monthly
 * - step_kingdom_pro_yearly
 */
class SubscriptionBillingManager(
    context: Context,
    private val onPurchaseRequiresServerVerification: (productId: String, purchaseToken: String, plan: String) -> Unit,
    private val onStatusMessage: (String) -> Unit
) : PurchasesUpdatedListener {

    companion object {
        private const val TAG = "SubBillingManager"
        const val PRODUCT_MONTHLY = "step_kingdom_pro_monthly"
        const val PRODUCT_YEARLY = "step_kingdom_pro_yearly"
    }

    private val _state = MutableStateFlow(SubscriptionBillingState())
    val state: StateFlow<SubscriptionBillingState> = _state.asStateFlow()

    private var productDetailsMap: Map<String, ProductDetails> = emptyMap()

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .build()

    fun startConnection() {
        if (billingClient.isReady) {
            querySubscriptionProducts()
            queryActiveSubscriptions(silent = true)
            return
        }
        runCatching {
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        _state.value = _state.value.copy(billingConnected = true)
                        querySubscriptionProducts()
                        queryActiveSubscriptions(silent = true)
                    } else {
                        Log.w(TAG, "Billing setup unavailable: ${billingResult.debugMessage}")
                        _state.value = _state.value.copy(billingConnected = false)
                    }
                }

                override fun onBillingServiceDisconnected() {
                    _state.value = _state.value.copy(billingConnected = false)
                }
            })
        }.onFailure { err ->
            Log.w(TAG, "Play Billing connection failed: ${err.message}")
        }
    }

    private fun querySubscriptionProducts() {
        if (!billingClient.isReady) return
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_MONTHLY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_YEARLY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && productDetailsList.isNotEmpty()) {
                productDetailsMap = productDetailsList.associateBy { it.productId }
                val monthlyFormatted = productDetailsMap[PRODUCT_MONTHLY]
                    ?.subscriptionOfferDetails?.firstOrNull()
                    ?.pricingPhases?.pricingPhaseList?.firstOrNull()
                    ?.formattedPrice?.let { "$it / month" }
                    ?: _state.value.monthlyPrice
                val yearlyFormatted = productDetailsMap[PRODUCT_YEARLY]
                    ?.subscriptionOfferDetails?.firstOrNull()
                    ?.pricingPhases?.pricingPhaseList?.firstOrNull()
                    ?.formattedPrice?.let { "$it / year" }
                    ?: _state.value.yearlyPrice
                _state.value = _state.value.copy(
                    monthlyPrice = monthlyFormatted,
                    yearlyPrice = yearlyFormatted,
                    productsLoaded = true
                )
            }
        }
    }

    fun queryActiveSubscriptions(silent: Boolean = false) {
        if (!billingClient.isReady) {
            if (!silent) onStatusMessage("Google Play Billing is not connected on this device.")
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        billingClient.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                if (!silent) onStatusMessage("Could not verify Play Store subscriptions right now.")
                return@queryPurchasesAsync
            }
            val activePurchase = purchases.firstOrNull { purchase ->
                purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                    (purchase.products.contains(PRODUCT_MONTHLY) || purchase.products.contains(PRODUCT_YEARLY))
            }
            if (activePurchase != null) {
                acknowledgeIfNeeded(activePurchase)
                val isYearly = activePurchase.products.contains(PRODUCT_YEARLY)
                val productId = if (isYearly) PRODUCT_YEARLY else PRODUCT_MONTHLY
                val plan = if (isYearly) "yearly" else "monthly"
                onPurchaseRequiresServerVerification(productId, activePurchase.purchaseToken, plan)
                if (!silent) onStatusMessage("Verifying your Google Play subscription with backend...")
            } else if (!silent) {
                onStatusMessage("No active Google Play subscription found for this account.")
            }
        }
    }

    fun launchSubscriptionPurchase(activity: Activity?, yearly: Boolean) {
        if (activity == null) {
            onStatusMessage("Unable to launch Play Store checkout right now.")
            return
        }
        val productId = if (yearly) PRODUCT_YEARLY else PRODUCT_MONTHLY
        val productDetails = productDetailsMap[productId]
        val offerToken = productDetails?.subscriptionOfferDetails?.firstOrNull()?.offerToken

        if (!billingClient.isReady || productDetails == null || offerToken.isNullOrBlank()) {
            onStatusMessage(
                "Configure subscription product '$productId' in Google Play Console to process live purchases."
            )
            return
        }

        _state.value = _state.value.copy(isPurchasing = true)
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
            .setOfferToken(offerToken)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _state.value = _state.value.copy(isPurchasing = false)
            onStatusMessage(result.debugMessage.ifBlank { "Could not start subscription checkout." })
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        _state.value = _state.value.copy(isPurchasing = false)
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases.orEmpty().forEach { purchase ->
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        acknowledgeIfNeeded(purchase)
                        val isYearly = purchase.products.contains(PRODUCT_YEARLY)
                        val productId = if (isYearly) PRODUCT_YEARLY else PRODUCT_MONTHLY
                        val plan = if (isYearly) "yearly" else "monthly"
                        onPurchaseRequiresServerVerification(productId, purchase.purchaseToken, plan)
                        onStatusMessage("Purchase received! Verifying Kingdom Pro entitlement on server...")
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                onStatusMessage("Subscription checkout cancelled.")
            }
            else -> {
                onStatusMessage(billingResult.debugMessage.ifBlank { "Subscription purchase failed." })
            }
        }
    }

    private fun acknowledgeIfNeeded(purchase: Purchase) {
        if (!purchase.isAcknowledged) {
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient.acknowledgePurchase(ackParams) { res ->
                Log.d(TAG, "Acknowledge purchase result: ${res.responseCode}")
            }
        }
    }

    fun endConnection() {
        runCatching { billingClient.endConnection() }
    }
}
