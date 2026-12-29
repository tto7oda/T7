package com.exteragram.messenger.preferences

import android.content.Context

/**
 * T7 Plus is a free, device-local feature tier.
 *
 * It is intentionally independent from Telegram Premium and does not contact
 * any backend, require a promo code, or change Telegram account entitlements.
 * Every T7 account can use Plus-tier cosmetics.
 */
object T7PlusEntitlement {
    @JvmStatic
    @Suppress("UNUSED_PARAMETER")
    fun isActive(context: Context, account: Int): Boolean = true
}
