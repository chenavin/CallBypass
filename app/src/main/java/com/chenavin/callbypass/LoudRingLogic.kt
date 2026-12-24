package com.chenavin.callbypass

/** Do Not Disturb as the app needs to see it. */
enum class Dnd { OFF, PRIORITY, ALARMS_ONLY, TOTAL_SILENCE }

/** The phone settings that decide whether a ring can be heard. */
interface SoundSettings {
    /** True only when the phone is on Ring and DND is off. */
    val ringsNormally: Boolean
    val dnd: Dnd
    val canChangeDnd: Boolean

    /** Whether the DND rules in force right now, from any source, let alarms through. */
    val dndAllowsAlarms: Boolean

    /** Whether the phone's own DND settings let alarms through (modes have their own). */
    var dndSettingsAllowAlarms: Boolean

    /** 0 means DND is muting alarms, not that the user chose 0. */
    var alarmVolume: Int
    val maxAlarmVolume: Int
    var ringVolume: Int
    val maxRingVolume: Int

    fun switchDndToAlarmsOnly()
    fun turnDndOff()

    /** Waits a moment for Android to act on a DND change. */
    fun waitForDnd()
}

/** What the app changed for a call. Null or false means it was left alone. */
data class Changes(
    val alarmVolume: Int? = null,
    val ringVolume: Int? = null,
    val allowedAlarmsInDnd: Boolean = false,
    val switchedToAlarmsOnly: Boolean = false,
)

/**
 * Decides what to change so a chosen caller is heard, and how to undo it.
 *
 * The rule is to touch as little as possible. In particular, switching DND to "Alarms
 * only" is a last resort, because Android cannot fully undo it:
 *  - It sets the ringer to silent. Going from there back to ordinary DND makes Android
 *    remember "silent" as the user's own choice, so the phone stays silent after DND ends.
 *  - DND that came from a schedule comes back as if switched on by hand, and so does
 *    not end with the schedule.
 */
object LoudRingLogic {
    private const val MAX_WAITS = 10

    /**
     * Makes the ring audible. [save] is called before each change, so that it can be
     * undone even if the app is killed.
     * @return true if the app must play the ringtone itself, as an alarm.
     */
    fun apply(phone: SoundSettings, alreadyChanged: Changes?, save: (Changes) -> Unit): Boolean {
        var changes = alreadyChanged ?: Changes()

        if (phone.ringsNormally) {
            if (changes.ringVolume == null) {
                changes = changes.copy(ringVolume = phone.ringVolume)
                save(changes)
            }
            phone.ringVolume = phone.maxRingVolume
            return false
        }

        if (alarmsBlocked(phone) && phone.canChangeDnd) {
            if (phone.dnd == Dnd.PRIORITY && !phone.dndSettingsAllowAlarms) {
                changes = changes.copy(allowedAlarmsInDnd = true)
                save(changes)
                phone.dndSettingsAllowAlarms = true
            }
            if (alarmsBlocked(phone)) {
                changes = changes.copy(switchedToAlarmsOnly = true)
                save(changes)
                phone.switchDndToAlarmsOnly()
            }
            // The alarm volume reads as 0 until Android has unmuted it.
            var waits = 0
            while (phone.alarmVolume == 0 && waits++ < MAX_WAITS) phone.waitForDnd()
        }

        if (changes.alarmVolume == null) {
            // Never save a muted 0: restoring it would quieten the morning alarm.
            phone.alarmVolume.takeIf { it > 0 }?.let {
                changes = changes.copy(alarmVolume = it)
                save(changes)
            }
        }
        phone.alarmVolume = phone.maxAlarmVolume
        return true
    }

    /** Undoes [changes]. @return true if DND had to be left off. */
    fun restore(phone: SoundSettings, changes: Changes): Boolean {
        changes.alarmVolume?.let { phone.alarmVolume = it }
        // Setting the ring volume on vibrate or silent would change the ringer mode.
        changes.ringVolume?.let { if (it > 0 && phone.ringsNormally) phone.ringVolume = it }

        if (!phone.canChangeDnd) return false
        if (changes.allowedAlarmsInDnd) phone.dndSettingsAllowAlarms = false
        // Turning DND off is the one way out of "Alarms only" that makes Android put the
        // ringer back. Turning DND on again here would outlive the schedule it came from.
        // If the user changed DND during the call, their choice stands.
        if (changes.switchedToAlarmsOnly && phone.dnd == Dnd.ALARMS_ONLY) {
            phone.turnDndOff()
            return true
        }
        return false
    }

    private fun alarmsBlocked(phone: SoundSettings) = when (phone.dnd) {
        Dnd.OFF, Dnd.ALARMS_ONLY -> false
        Dnd.PRIORITY -> !phone.dndAllowsAlarms
        Dnd.TOTAL_SILENCE -> true
    }
}
