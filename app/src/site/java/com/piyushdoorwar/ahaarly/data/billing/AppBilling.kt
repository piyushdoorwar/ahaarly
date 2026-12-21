package com.piyushdoorwar.ahaarly.data.billing

import android.app.Activity
import android.content.Context
import com.piyushdoorwar.ahaarly.core.billing.PlayPurchaseSource
import com.piyushdoorwar.ahaarly.core.billing.PurchaseQuery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * BL-01: the site APK has no Play Billing dependency and never shows Buy credits or runs a
 * purchase sync, whatever the credits summary says.
 */
@Suppress("UNUSED_PARAMETER")
class AppBilling(context: Context, scope: CoroutineScope) : PlayPurchaseSource {
    val supported: Boolean = false

    val updates: Flow<PurchaseUpdate> = emptyFlow()

    suspend fun connect(): String = UNAVAILABLE

    suspend fun queryOffers(productIds: List<String>): OfferQuery = OfferQuery(UNAVAILABLE, emptyList())

    override suspend fun queryPurchases(): PurchaseQuery = PurchaseQuery(UNAVAILABLE, emptyList())

    fun launch(activity: Activity, productId: String, offerToken: String, accountRef: String): String = UNAVAILABLE

    private companion object {
        const val UNAVAILABLE = "BILLING_UNAVAILABLE"
    }
}
