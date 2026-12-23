package com.sovit.vidwall

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Google Play Billing (8.x API) — 소모성 상품 1회 구매로 변경 횟수 1,000회 충전.
 *
 * Play Console 준비:
 *  - 인앱 상품 ID: [PRODUCT_CREDITS_1000], 가격 ₩1,000 (소모성 상품, Consumable)
 *  - 앱을 AAB로 내부 테스트 트랙에 올린 뒤 라이선스 테스터 계정으로 결제 플로우 확인
 */
object Billing {
    const val PRODUCT_CREDITS_1000 = "vidwall_credits_1000"
    const val CREDITS_PER_PURCHASE = 1000

    private var client: BillingClient? = null
    private var appContext: Context? = null
    private var productDetails: ProductDetails? = null

    /** 스토어가 알려준 가격 표시 문자열(예: "₩1,000"). UI 가 observe 한다. */
    var priceText by mutableStateOf<String?>(null)

    var onCreditsGranted: ((Int) -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null

    private fun msg(id: Int, vararg args: Any): String =
        appContext?.getString(id, *args) ?: ""

    private val purchasesUpdatedListener = PurchasesUpdatedListener { result, purchases ->
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.forEach { handlePurchase(it) }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            else -> onStatus?.invoke(msg(R.string.err_purchase_failed, result.responseCode))
        }
    }

    fun init(ctx: Context) {
        val app = ctx.applicationContext
        appContext = app
        if (client?.isReady == true) return
        client?.endConnection()
        val c = BillingClient.newBuilder(app)
            .setListener(purchasesUpdatedListener)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
            )
            .build()
        client = c
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProduct()
                    consumePending()
                } else {
                    onStatus?.invoke(msg(R.string.err_play_connect_failed, result.responseCode))
                }
            }

            override fun onBillingServiceDisconnected() {
                onStatus?.invoke(msg(R.string.err_play_disconnected))
            }
        })
    }

    private fun queryProduct() {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT_CREDITS_1000)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()
        client?.queryProductDetailsAsync(params) { res, list ->
            if (res.responseCode == BillingClient.BillingResponseCode.OK) {
                val pd = list.productDetailsList.firstOrNull { it.productId == PRODUCT_CREDITS_1000 }
                productDetails = pd
                priceText = pd?.oneTimePurchaseOfferDetails?.formattedPrice
            }
        }
    }

    fun canPurchase(): Boolean = client?.isReady == true && productDetails != null

    /** 구매 플로우 시작. 상품 정보가 없으면 false (Play Console 미등록·미출시 상태). */
    fun purchase(activity: Activity): Boolean {
        val pd = productDetails ?: return false
        val c = client ?: return false
        if (!c.isReady) return false
        val flow = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(pd)
                        .build()
                )
            )
            .build()
        c.launchBillingFlow(activity, flow)
        return true
    }

    /** 앱 재시작 시 아직 소모(consume)되지 않은 구매를 처리해 크레딧을 복구한다. */
    private fun consumePending() {
        val c = client ?: return
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        c.queryPurchasesAsync(params) { res, list ->
            if (res.responseCode == BillingClient.BillingResponseCode.OK) {
                list.forEach { handlePurchase(it) }
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        if (purchase.products.none { it == PRODUCT_CREDITS_1000 }) return
        val c = client ?: return
        val params = ConsumeParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        c.consumeAsync(params) { result, _ ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                val ctx = appContext ?: return@consumeAsync
                Credits.add(ctx, CREDITS_PER_PURCHASE)
                onCreditsGranted?.invoke(CREDITS_PER_PURCHASE)
            } else {
                onStatus?.invoke(msg(R.string.err_consume_failed, result.responseCode))
            }
        }
    }

    fun release() {
        client?.endConnection()
        client = null
        productDetails = null
        priceText = null
    }

    // 랜딩 결제 키(ytk_) 입력은 GitHub direct 빌드 전용 — Play 빌드에서는 UI가 숨겨지고 여기 도달하면 실패한다.
    internal fun redeemKey(raw: String): Int = throw IllegalStateException("play_build")
    internal fun isClaimed(ctx: Context, key: String): Boolean = false
    internal fun markClaimed(ctx: Context, key: String) {}
}
