package com.chenavin.callbypass

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.util.Log

/**
 * Turns the sound up for a chosen caller, and puts every setting back afterwards.
 *
 * How it gets around vibrate, silent and Do Not Disturb:
 *  - If the phone is already in normal ring mode and DND is off, the phone's own
 *    ringtone will play, so we only raise the ring volume to the maximum.
 *  - Otherwise we play the ringtone ourselves on the ALARM audio stream. Vibrate and
 *    silent mode do not mute alarms. If DND is on, we switch it to "Alarms only" for
 *    the length of the call, so the alarm stream is let through, then put it back.
 */
object AudioOverride {
    private const val TAG = "CallBypass"

    /** @return true if the app must play the ringtone itself. */
    fun apply(context: Context): Boolean {
        val store = Store(context)
        val am = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)

        val filter = nm.currentInterruptionFilter
        val dndOn = filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN

        if (!store.hasSavedAudioState) {
            store.saveAudioState(
                alarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM),
                ringVolume = am.getStreamVolume(AudioManager.STREAM_RING),
                interruptionFilter = filter,
                changedFilter = false,
            )
        }

        if (dndOn && filter != NotificationManager.INTERRUPTION_FILTER_ALARMS) {
            if (nm.isNotificationPolicyAccessGranted) {
                try {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
                    store.markFilterChanged()
                } catch (e: Exception) {
                    Log.w(TAG, "Could not change Do Not Disturb", e)
                }
            } else {
                Log.w(TAG, "DND is on but Do Not Disturb access was not granted")
            }
        }

        val playOwnRing = am.ringerMode != AudioManager.RINGER_MODE_NORMAL || dndOn
        if (playOwnRing) {
            setMax(am, AudioManager.STREAM_ALARM)
        } else {
            setMax(am, AudioManager.STREAM_RING)
        }
        return playOwnRing
    }

    /** Puts back what [apply] changed. Safe to call when nothing was changed. */
    fun restore(context: Context) {
        val store = Store(context)
        if (!store.hasSavedAudioState) return
        val am = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)

        set(am, AudioManager.STREAM_ALARM, store.savedAlarmVolume)
        // Setting the ring volume while on vibrate/silent would switch the phone to
        // normal ring mode, so only touch it in normal mode.
        if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            set(am, AudioManager.STREAM_RING, store.savedRingVolume)
        }
        if (store.changedFilter && nm.isNotificationPolicyAccessGranted) {
            try {
                nm.setInterruptionFilter(store.savedFilter)
            } catch (e: Exception) {
                Log.w(TAG, "Could not restore Do Not Disturb", e)
            }
        }
        store.clearAudioState()
    }

    private fun setMax(am: AudioManager, stream: Int) =
        set(am, stream, am.getStreamMaxVolume(stream))

    private fun set(am: AudioManager, stream: Int, volume: Int) {
        if (volume < 0) return
        try {
            am.setStreamVolume(stream, volume, 0)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not set volume of stream $stream", e)
        }
    }
}
