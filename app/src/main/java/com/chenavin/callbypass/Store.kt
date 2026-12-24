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

    // ---- What was changed for the current call, so it can be put back ----

    var changes: Changes?
        get() {
            if (!prefs.getBoolean(KEY_CHANGED, false)) return null
            return Changes(
                alarmVolume = prefs.getInt(KEY_ALARM_VOLUME, -1).takeIf { it >= 0 },
                ringVolume = prefs.getInt(KEY_RING_VOLUME, -1).takeIf { it >= 0 },
                allowedAlarmsInDnd = prefs.getBoolean(KEY_ALLOWED_ALARMS, false),
                switchedToAlarmsOnly = prefs.getBoolean(KEY_ALARMS_ONLY, false),
            )
        }
        set(value) {
            // commit, not apply: it must be on disk before the phone's settings change.
            prefs.edit()
                .putBoolean(KEY_CHANGED, value != null)
                .putInt(KEY_ALARM_VOLUME, value?.alarmVolume ?: -1)
                .putInt(KEY_RING_VOLUME, value?.ringVolume ?: -1)
                .putBoolean(KEY_ALLOWED_ALARMS, value?.allowedAlarmsInDnd ?: false)
                .putBoolean(KEY_ALARMS_ONLY, value?.switchedToAlarmsOnly ?: false)
                .commit()
        }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_CONTACTS = "contacts"
        const val KEY_CHANGED = "changed"
        const val KEY_ALARM_VOLUME = "changed_alarm_volume"
        const val KEY_RING_VOLUME = "changed_ring_volume"
        const val KEY_ALLOWED_ALARMS = "changed_allowed_alarms"
        const val KEY_ALARMS_ONLY = "changed_alarms_only"
    }
}
