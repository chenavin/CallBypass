package com.chenavin.callbypass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log

/**
 * Hears every change in call state. When a chosen contact's call starts ringing,
 * it starts [LoudRingService]. Android sends RINGING twice: once without the
 * number and once with it (the number needs the call log permission).
 */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                val store = Store(context)
                if (!store.enabled || number == null) return
                val contact = store.match(number) ?: return
                Log.i(TAG, "Loud ring for ${contact.name}")
                LoudRingService.start(context, contact.name)
            }
            // Answered (OFFHOOK) or ended (IDLE): stop ringing and put settings back.
            // Also a backstop if the service was killed before it could restore things.
            else -> LoudRingService.stop(context)
        }
    }

    private companion object {
        const val TAG = "CallBypass"
    }
}
