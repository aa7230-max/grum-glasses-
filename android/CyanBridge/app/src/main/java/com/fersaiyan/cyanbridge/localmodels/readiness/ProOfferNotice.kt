package com.fersaiyan.cyanbridge.localmodels.readiness

import android.content.Context
import android.util.Log

/**
 * 구름 안경 does not sell anything (owner principle: "유료 결제가 돼서는 안 돼"). CyanBridge's original notice offered
 * the Pro benefits screen when this phone could not run an on-device model; this fork leaves it silent instead, and the
 * glasses answer through the AI the home screen's chips select (구름이 by default). The call site is kept so the
 * question flow still reports the condition in its logs.
 *
 * Kept deliberately small: no notification channel, no pending intent, no Pro screen.
 */
object ProOfferNotice {
    private const val TAG = "ProOfferNotice"

    fun show(context: Context) {
        Log.i(TAG, "No Pro offer in 구름 안경; the home screen's AI choice decides how this question is answered")
    }
}
