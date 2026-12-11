package com.chenavin.callbypass

import android.content.Context
import android.content.SharedPreferences
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import org.json.JSONArray
import org.json.JSONObject

/** A caller who should always ring out loud. */
data class VipContact(val name: String, val number: String)

/** Everything the app remembers, kept in SharedPreferences. */
class Store(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("callbypass", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    fun contacts(): List<VipContact> {
        val raw = prefs.getString(KEY_CONTACTS, "[]") ?: "[]"
        val array = JSONArray(raw)
        return (0 until array.length()).map {
            val o = array.getJSONObject(it)
            VipContact(o.getString("name"), o.getString("number"))
        }
    }

    fun add(contact: VipContact) {
        val list = contacts().filterNot { sameNumber(it.number, contact.number) } + contact
        save(list)
    }

    fun remove(contact: VipContact) = save(contacts().filterNot { it == contact })

    private fun save(list: List<VipContact>) {
        val array = JSONArray()
        list.sortedBy { it.name.lowercase() }.forEach {
            array.put(JSONObject().put("name", it.name).put("number", it.number))
        }
        prefs.edit().putString(KEY_CONTACTS, array.toString()).apply()
    }

    /** Returns the chosen contact that matches an incoming number, if any. */
    fun match(incoming: String?): VipContact? {
        if (incoming.isNullOrBlank()) return null
        return contacts().firstOrNull { sameNumber(it.number, incoming) }
    }

    private fun sameNumber(a: String, b: String): Boolean {
        val iso = (appContext.getSystemService(TelephonyManager::class.java)
            ?.networkCountryIso ?: "").uppercase()
        if (iso.isNotEmpty() && PhoneNumberUtils.areSamePhoneNumber(a, b, iso)) return true
        // Fallback: compare the last 9 digits, which ignores country codes and a
        // leading 0 (for example +972 54-123-4567 and 054-123-4567).
        val da = a.filter { it.isDigit() }
        val db = b.filter { it.isDigit() }
        if (da.length < 7 || db.length < 7) return da == db && da.isNotEmpty()
        return da.takeLast(9).trimStart('0') == db.takeLast(9).trimStart('0')
    }

    // ---- Settings saved while we are overriding them, so they can be put back ----

    val hasSavedAudioState: Boolean get() = prefs.contains(KEY_SAVED_ALARM_VOL)

    fun saveAudioState(alarmVolume: Int, ringVolume: Int, interruptionFilter: Int, changedFilter: Boolean) {
        prefs.edit()
            .putInt(KEY_SAVED_ALARM_VOL, alarmVolume)
            .putInt(KEY_SAVED_RING_VOL, ringVolume)
            .putInt(KEY_SAVED_FILTER, interruptionFilter)
            .putBoolean(KEY_CHANGED_FILTER, changedFilter)
            .commit()
    }

    fun markFilterChanged() {
        prefs.edit().putBoolean(KEY_CHANGED_FILTER, true).commit()
    }

    val savedAlarmVolume get() = prefs.getInt(KEY_SAVED_ALARM_VOL, -1)
    val savedRingVolume get() = prefs.getInt(KEY_SAVED_RING_VOL, -1)
    val savedFilter get() = prefs.getInt(KEY_SAVED_FILTER, 0)
    val changedFilter get() = prefs.getBoolean(KEY_CHANGED_FILTER, false)

    fun clearAudioState() {
        prefs.edit()
            .remove(KEY_SAVED_ALARM_VOL)
            .remove(KEY_SAVED_RING_VOL)
            .remove(KEY_SAVED_FILTER)
            .remove(KEY_CHANGED_FILTER)
            .commit()
    }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_CONTACTS = "contacts"
        const val KEY_SAVED_ALARM_VOL = "saved_alarm_volume"
        const val KEY_SAVED_RING_VOL = "saved_ring_volume"
        const val KEY_SAVED_FILTER = "saved_filter"
        const val KEY_CHANGED_FILTER = "changed_filter"
    }
}
