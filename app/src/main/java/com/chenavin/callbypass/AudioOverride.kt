package com.chenavin.callbypass

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.NotificationManager.Policy
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log

/**
 * Turns the sound up for a chosen caller, and puts every setting back afterwards.
 * [LoudRingLogic] decides what to change; this connects it to the real phone.
 */
object AudioOverride {
    private const val TAG = "CallBypass"
    private const val CHANNEL_ID = "dnd_ended"
    private const val NOTIFICATION_ID = 2

    /** @return true if the app must play the ringtone itself. */
    fun apply(context: Context): Boolean {
        val store = Store(context)
        return LoudRingLogic.apply(AndroidSoundSettings(context), store.changes) { store.changes = it }
    }

    /** Puts back what [apply] changed. Safe to call when nothing was changed. */
    fun restore(context: Context) {
        val store = Store(context)
        val changes = store.changes ?: return
        val leftDndOff = LoudRingLogic.restore(AndroidSoundSettings(context), changes)
        store.changes = null
        if (leftDndOff) tellDndEnded(context)
    }

    private fun tellDndEnded(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Do Not Disturb ended", NotificationManager.IMPORTANCE_LOW)
        )
        val text = "Your current mode blocks alarms, so it had to be turned off for the call to " +
            "ring. To keep it on next time, allow Alarms in that mode's settings."
        nm.notify(
            NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                .setContentTitle("Do Not Disturb is now off")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .build(),
        )
    }

    private class AndroidSoundSettings(context: Context) : SoundSettings {
        private val am = context.getSystemService(AudioManager::class.java)
        private val nm = context.getSystemService(NotificationManager::class.java)

        override val ringsNormally
            get() = dnd == Dnd.OFF && am.ringerMode == AudioManager.RINGER_MODE_NORMAL

        override val dnd
            get() = when (nm.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> Dnd.PRIORITY
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> Dnd.ALARMS_ONLY
                NotificationManager.INTERRUPTION_FILTER_NONE -> Dnd.TOTAL_SILENCE
                else -> Dnd.OFF
            }

        override val canChangeDnd get() = nm.isNotificationPolicyAccessGranted

        override val dndAllowsAlarms get() = allowsAlarms(nm.consolidatedNotificationPolicy)

        override var dndSettingsAllowAlarms: Boolean
            get() = allowsAlarms(nm.notificationPolicy)
            set(allow) = attempt("change the Do Not Disturb settings") {
                val p = nm.notificationPolicy
                val alarms = Policy.PRIORITY_CATEGORY_ALARMS
                nm.notificationPolicy = Policy(
                    if (allow) p.priorityCategories or alarms else p.priorityCategories and alarms.inv(),
                    p.priorityCallSenders,
                    p.priorityMessageSenders,
                    p.suppressedVisualEffects,
                    p.priorityConversationSenders,
                )
            }

        override var alarmVolume: Int
            get() = am.getStreamVolume(AudioManager.STREAM_ALARM)
            set(v) = setVolume(AudioManager.STREAM_ALARM, v)
        override val maxAlarmVolume get() = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)

        override var ringVolume: Int
            get() = am.getStreamVolume(AudioManager.STREAM_RING)
            set(v) = setVolume(AudioManager.STREAM_RING, v)
        override val maxRingVolume get() = am.getStreamMaxVolume(AudioManager.STREAM_RING)

        override fun switchDndToAlarmsOnly() = setFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
        override fun turnDndOff() = setFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        override fun waitForDnd() = SystemClock.sleep(30)

        private fun allowsAlarms(p: Policy) =
            p.priorityCategories and Policy.PRIORITY_CATEGORY_ALARMS != 0

        private fun setFilter(filter: Int) =
            attempt("change Do Not Disturb") { nm.setInterruptionFilter(filter) }

        private fun setVolume(stream: Int, volume: Int) =
            attempt("set volume of stream $stream") { am.setStreamVolume(stream, volume, 0) }

        private fun attempt(what: String, action: () -> Unit) {
            try {
                action()
            } catch (e: Exception) {
                Log.w(TAG, "Could not $what", e)
            }
        }
    }
}
