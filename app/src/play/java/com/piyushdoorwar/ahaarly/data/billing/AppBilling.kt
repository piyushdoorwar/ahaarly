package com.piyushdoorwar.ahaarly.data.billing

import android.app.Activity
import android.content.Context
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
import com.piyushdoorwar.ahaarly.core.billing.BillingResponseNames
import com.piyushdoorwar.ahaarly.core.billing.PlayOffer
import com.piyushdoorwar.ahaarly.core.billing.PlayPurchase
import com.piyushdoorwar.ahaarly.core.billing.PlayPurchaseSource
import com.piyushdoorwar.ahaarly.core.billing.PlayPurchaseState
import com.piyushdoorwar.ahaarly.core.billing.PurchaseQuery
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * BL-01, BL-10: the Play build's Google Play Billing. One `BillingClient` for the process, with
 * pending one-time purchases and automatic service reconnection, connected only when needed (the
 * Buy credits page and the purchase sync), never on the main thread. The process ending ends it.
 * The app never consumes or acknowledges a purchase (BL-03), and nothing here is logged (BL-24).
 */
@Suppress("UNUSED_PARAMETER")
class AppBilling(context: Context, scope: CoroutineScope) : PlayPurchaseSource {
    /** BL-01, BL-11: true only in the Play build. */
    val supported: Boolean = true

    private val appContext = context.applicationContext
    private val _updates = MutableSharedFlow<PurchaseUpdate>(extraBufferCapacity = 16)

    /** BL-16: every `onPurchasesUpdated`, for the outbox and the Buy credits page. */
    val updates: Flow<PurchaseUpdate> = _updates.asSharedFlow()

    private val listener = PurchasesUpdatedListener { result, purchases ->
        _updates.tryEmit(PurchaseUpdate(nameOf(result), purchases.orEmpty().mapNotNull(::toPlayPurchase)))
    }

    // Built on first use, which is off the main thread (connect runs on Dispatchers.IO).
    private val client: BillingClient by lazy {
        BillingClient.newBuilder(appContext)
            .setListener(listener)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
    }
    private val connectLock = Mutex()
    @Volatile private var connected = false

    /** The product details of the last query, so a row's tap launches with its own details (BL-15). */
    private val details = ConcurrentHashMap<String, ProductDetails>()

    /** BL-10: connects once; later calls reuse the connection (the library reconnects by itself). */
    suspend fun connect(): String = withContext(Dispatchers.IO) {
        connectLock.withLock {
            if (connected) return@withLock "OK"
            // A setup answer that never comes ends as a disconnect, so a sync never hangs (BL-19).
            val result = withTimeoutOrNull(CONNECT_TIMEOUT_MS) { suspendCancellableCoroutine<BillingResult> { continuation ->
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(billingResult: BillingResult) {
                        if (continuation.isActive) continuation.resume(billingResult)
                    }

                    override fun onBillingServiceDisconnected() {
                        // Automatic service reconnection restores the connection on the next call.
                        connected = false
                    }
                })
            } } ?: return@withLock "SERVICE_DISCONNECTED"
            val name = nameOf(result)
            connected = name == "OK"
            name
        }
    }

    /** BL-13: each product's first one-time purchase offer, for the summary's product ids. */
    suspend fun queryOffers(productIds: List<String>): OfferQuery {
        val connection = connect()
        if (connection != "OK") return OfferQuery(connection, emptyList())
        if (productIds.isEmpty()) return OfferQuery("OK", emptyList())
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productIds.map {
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(it)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            })
            .build()
        return withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                client.queryProductDetailsAsync(params) { billingResult, queryResult ->
                    val name = nameOf(billingResult)
                    val offers = if (name != "OK") emptyList() else queryResult.productDetailsList.orEmpty().mapNotNull { product ->
                        // BL-13: the first one-time purchase offer; a product with one offer may list none.
                        val offer = product.oneTimePurchaseOfferDetailsList?.firstOrNull()
                            ?: product.oneTimePurchaseOfferDetails
                            ?: return@mapNotNull null
                        details[product.productId] = product
                        PlayOffer(product.productId, offer.formattedPrice.orEmpty(), offer.offerToken.orEmpty())
                    }
                    if (continuation.isActive) continuation.resume(OfferQuery(name, offers))
                }
            }
        }
    }

    /** BL-19: `queryPurchasesAsync` for one-time products. */
    override suspend fun queryPurchases(): PurchaseQuery {
        val connection = connect()
        if (connection != "OK") return PurchaseQuery(connection, emptyList())
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        return withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                client.queryPurchasesAsync(params) { billingResult, purchases ->
                    val result = PurchaseQuery(nameOf(billingResult), purchases.orEmpty().mapNotNull(::toPlayPurchase))
                    if (continuation.isActive) continuation.resume(result)
                }
            }
        }
    }

    /**
     * BL-15: opens Google Play's purchase sheet for one row, with the account reference from the
     * summary that built the page. Returns the launch response code's name (BL-20). Call it on the
     * main thread, after [queryOffers] returned the row's product.
     */
    fun launch(activity: Activity, productId: String, offerToken: String, accountRef: String): String {
        val product = details[productId] ?: return "DEVELOPER_ERROR"
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(product)
                    .setOfferToken(offerToken)
                    .build(),
            ))
            .setObfuscatedAccountId(accountRef)
            .build()
        return nameOf(client.launchBillingFlow(activity, params))
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 20_000L
    }

    private fun nameOf(result: BillingResult): String = BillingResponseNames.of(result.responseCode) ?: "UNKNOWN"

    /** BL-01: `getProductsList()`, not the methods 9.2.1 deprecated. One product per purchase (BL-02). */
    private fun toPlayPurchase(purchase: Purchase): PlayPurchase? {
        val productId = purchase.productsList.orEmpty().firstOrNull()?.productId ?: return null
        val token = purchase.purchaseToken?.takeIf { it.isNotEmpty() } ?: return null
        val state = when (purchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> PlayPurchaseState.PURCHASED
            Purchase.PurchaseState.PENDING -> PlayPurchaseState.PENDING
            else -> PlayPurchaseState.OTHER
        }
        return PlayPurchase(token, productId, state)
    }
}
