package com.exteragram.messenger.preferences

import android.content.Context

/**
 * Server-validated T7 Plus entitlement.
 * Telegram Premium remains independent. Profile cosmetics stay available to everyone.
 */
object T7PlusEntitlement {
    @JvmStatic
    fun isActive(context: Context, account: Int): Boolean =
        T7PlusApi.isActive(context, account)
}
