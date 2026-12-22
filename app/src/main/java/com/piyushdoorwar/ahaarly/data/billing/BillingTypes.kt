package com.piyushdoorwar.ahaarly.data.billing

import com.piyushdoorwar.ahaarly.core.billing.PlayOffer
import com.piyushdoorwar.ahaarly.core.billing.PlayPurchase

/** BL-13, BL-20: Google Play's answer to a product details query, with the response code's name. */
data class OfferQuery(val responseCode: String, val offers: List<PlayOffer>)

/** BL-16: one `onPurchasesUpdated` call: the response code's name and the purchases it carried. */
data class PurchaseUpdate(val responseCode: String, val purchases: List<PlayPurchase>)
