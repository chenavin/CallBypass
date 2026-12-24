package com.chenavin.callbypass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoudRingLogicTest {
    private var saved: Changes? = null

    private fun ring(phone: FakePhone) = LoudRingLogic.apply(phone, saved) { saved = it }
    private fun hangUp(phone: FakePhone) =
        LoudRingLogic.restore(phone, saved ?: Changes()).also { saved = null }

    /** The bug in version 1.0: this is what the old code did to the phone. */
    @Test
    fun switchingToAlarmsOnlyAndBackLeavesThePhoneSilent() {
        val phone = FakePhone(ringer = Ringer.NORMAL, schedule = Dnd.PRIORITY)
        phone.setManualDnd(Dnd.ALARMS_ONLY)
        phone.setManualDnd(Dnd.PRIORITY)
        phone.endSchedule()
        assertEquals(Dnd.PRIORITY, phone.dnd) // DND outlives its schedule
        phone.turnDndOff()
        assertEquals(Ringer.SILENT, phone.ringer) // and the ringer stays silent after it
    }

    @Test
    fun scheduledDndIsLeftAloneAndEndsOnItsOwn() {
        for (ringer in Ringer.entries) {
            val phone = FakePhone(ringer, schedule = Dnd.PRIORITY)
            assertTrue(ring(phone))
            assertTrue(phone.alarmAudibleAtFullVolume)
            assertFalse(hangUp(phone))
            assertEquals(Dnd.PRIORITY, phone.dnd)
            assertEquals(4, phone.alarmVolume)
            phone.endSchedule()
            assertEquals(Dnd.OFF, phone.dnd)
            assertEquals(ringer, phone.ringer)
            assertEquals(3, phone.storedRingVolume)
        }
    }

    @Test
    fun vibrateAndSilentAreLeftAlone() {
        for (ringer in listOf(Ringer.VIBRATE, Ringer.SILENT)) {
            val phone = FakePhone(ringer)
            assertTrue(ring(phone))
            assertTrue(phone.alarmAudibleAtFullVolume)
            hangUp(phone)
            assertEquals(ringer, phone.ringer)
            assertEquals(4, phone.alarmVolume)
        }
    }

    @Test
    fun normalModeOnlyRaisesTheRingVolume() {
        val phone = FakePhone(Ringer.NORMAL)
        assertFalse(ring(phone))
        assertFalse(ring(phone)) // Android reports ringing more than once
        assertEquals(phone.maxRingVolume, phone.ringVolume)
        hangUp(phone)
        assertEquals(3, phone.ringVolume)
        assertEquals(Ringer.NORMAL, phone.ringer)
    }

    @Test
    fun manualDndThatBlocksAlarmsIsRestored() {
        val phone = FakePhone(Ringer.NORMAL, manual = Dnd.PRIORITY, settingsAllowAlarms = false)
        assertTrue(ring(phone))
        assertTrue(phone.alarmAudibleAtFullVolume)
        assertFalse(hangUp(phone))
        assertEquals(Dnd.PRIORITY, phone.dnd)
        assertFalse(phone.dndSettingsAllowAlarms)
        phone.turnDndOff()
        assertEquals(Ringer.NORMAL, phone.ringer)
        assertEquals(4, phone.alarmVolume)
    }

    @Test
    fun modeThatBlocksAlarmsIsEndedAndTheRingerComesBack() {
        val phones = listOf(
            FakePhone(Ringer.NORMAL, schedule = Dnd.PRIORITY, scheduleAllowsAlarms = false),
            FakePhone(Ringer.NORMAL, schedule = Dnd.TOTAL_SILENCE),
        )
        for (phone in phones) {
            assertTrue(ring(phone))
            assertTrue(phone.alarmAudibleAtFullVolume)
            assertTrue(hangUp(phone))
            assertEquals(Dnd.OFF, phone.dnd)
            assertEquals(Ringer.NORMAL, phone.ringer)
            assertEquals(4, phone.alarmVolume)
        }
    }

    @Test
    fun scheduleEndingDuringTheCallDoesNotSilenceThePhone() {
        val phone = FakePhone(Ringer.NORMAL, schedule = Dnd.PRIORITY)
        ring(phone)
        phone.endSchedule()
        hangUp(phone)
        assertEquals(Ringer.NORMAL, phone.ringer)
        assertEquals(3, phone.ringVolume)
    }

    @Test
    fun withoutDndAccessNothingAboutDndChanges() {
        val phone = FakePhone(
            Ringer.NORMAL, schedule = Dnd.PRIORITY, scheduleAllowsAlarms = false, canChangeDnd = false,
        )
        assertTrue(ring(phone))
        assertFalse(hangUp(phone))
        assertEquals(Dnd.PRIORITY, phone.dnd)
    }
}

enum class Ringer { NORMAL, VIBRATE, SILENT }

/**
 * Copies how Android 16 ties DND to the ringer (ZenModeHelper.applyZenToRingerMode,
 * RingerModeDelegate.onSetRingerModeInternal and setManualZenMode).
 */
class FakePhone(
    var ringer: Ringer,
    private var schedule: Dnd = Dnd.OFF,
    private var manual: Dnd = Dnd.OFF,
    private var settingsAllowAlarms: Boolean = true,
    private val scheduleAllowsAlarms: Boolean = true,
    override val canChangeDnd: Boolean = true,
) : SoundSettings {
    private var rememberedRinger = ringer
    private var storedAlarmVolume = 4
    var storedRingVolume = 3
        private set

    init {
        applyDndToRinger()
    }

    override val dnd get() = if (manual != Dnd.OFF) manual else schedule
    override val ringsNormally get() = dnd == Dnd.OFF && ringer == Ringer.NORMAL
    override val dndAllowsAlarms
        get() = (manual != Dnd.PRIORITY || settingsAllowAlarms) &&
            (schedule == Dnd.OFF || scheduleAllowsAlarms)
    override var dndSettingsAllowAlarms
        get() = settingsAllowAlarms
        set(v) {
            settingsAllowAlarms = v
        }

    private val alarmMuted
        get() = dnd == Dnd.TOTAL_SILENCE || (dnd == Dnd.PRIORITY && !dndAllowsAlarms)
    val alarmAudibleAtFullVolume get() = !alarmMuted && storedAlarmVolume == maxAlarmVolume

    override val maxAlarmVolume = 7
    override val maxRingVolume = 7
    override var alarmVolume
        get() = if (alarmMuted) 0 else storedAlarmVolume
        set(v) {
            storedAlarmVolume = v
        }
    override var ringVolume
        get() = if (ringer == Ringer.NORMAL) storedRingVolume else 0
        set(v) {
            if (v == 0) ringer = Ringer.VIBRATE else storedRingVolume = v
        }

    override fun switchDndToAlarmsOnly() = setManualDnd(Dnd.ALARMS_ONLY)
    override fun turnDndOff() = setManualDnd(Dnd.OFF)
    override fun waitForDnd() = Unit

    fun setManualDnd(value: Dnd) {
        manual = value
        if (value == Dnd.OFF) schedule = Dnd.OFF
        applyDndToRinger()
    }

    fun endSchedule() {
        schedule = Dnd.OFF
        applyDndToRinger()
    }

    private fun applyDndToRinger() {
        when (dnd) {
            Dnd.ALARMS_ONLY, Dnd.TOTAL_SILENCE -> if (ringer != Ringer.SILENT) {
                rememberedRinger = ringer
                ringer = Ringer.SILENT
            }
            Dnd.PRIORITY -> rememberedRinger = ringer
            Dnd.OFF -> if (ringer == Ringer.SILENT) ringer = rememberedRinger
        }
    }
}
