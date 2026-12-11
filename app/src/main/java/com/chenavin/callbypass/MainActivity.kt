package com.chenavin.callbypass

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * The one screen of the app: setup steps, the on/off switch, and the list of
 * contacts whose calls always ring out loud. Built in code to keep the project small.
 */
class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        val scroll = ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        root.removeAllViews()

        root.addView(text("CallBypass", 26f, bold = true))
        root.addView(
            text(
                "Calls from the people below ring out loud, even when the phone is on " +
                    "vibrate, silent or Do Not Disturb. Your settings go back to how they " +
                    "were when the call is answered or ends.",
                15f,
            )
        )

        // ---- Setup ----
        root.addView(header("1. Setup"))
        val phoneOk = granted(Manifest.permission.READ_PHONE_STATE) &&
            granted(Manifest.permission.READ_CALL_LOG)
        root.addView(step("Phone and call log access (to see who is calling)", phoneOk) {
            requestPermissions(
                arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG),
                REQ_PERMS,
            )
        })
        root.addView(step("Notifications (shows a Silence button while ringing)",
            granted(Manifest.permission.POST_NOTIFICATIONS)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_PERMS)
        })
        val nm = getSystemService(NotificationManager::class.java)
        root.addView(step("Do Not Disturb access (to ring through DND)",
            nm.isNotificationPolicyAccessGranted) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            toast("Find CallBypass in the list and allow it")
        })
        val pm = getSystemService(PowerManager::class.java)
        root.addView(step("Battery: Unrestricted (so it works when the app is closed)",
            pm.isIgnoringBatteryOptimizations(packageName)) {
            @Suppress("BatteryLife")
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName"))
            )
        })

        // ---- On / off ----
        root.addView(header("2. On or off"))
        root.addView(Switch(this).apply {
            text = "Loud ring for chosen contacts"
            textSize = 16f
            isChecked = store.enabled
            setOnCheckedChangeListener { _, on -> store.enabled = on }
            setPadding(0, dp(8), 0, dp(8))
        })
        root.addView(button("Test loud ring (5 seconds)") {
            LoudRingService.start(this, "Test", testSeconds = 5)
        })

        // ---- Contacts ----
        root.addView(header("3. Contacts that always ring"))
        root.addView(button("+ Add a contact") {
            val pick = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            startActivityForResult(pick, REQ_PICK)
        })
        val contacts = store.contacts()
        if (contacts.isEmpty()) {
            root.addView(text("No contacts yet. Tap Add a contact.", 15f))
        }
        contacts.forEach { c ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            row.addView(
                text("${c.name}\n${c.number}", 16f),
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f),
            )
            row.addView(Button(this).apply {
                text = "Remove"
                setOnClickListener {
                    store.remove(c)
                    render()
                }
            })
            root.addView(row)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0) ?: "Unknown"
                val number = cursor.getString(1) ?: return
                store.add(VipContact(name, number))
                toast("Added $name")
            }
        }
        render()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (results.any { it != PackageManager.PERMISSION_GRANTED }) {
            toast("If Android stops asking, allow it in App info > Permissions")
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
        render()
    }

    // ---- Small view helpers ----

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun step(label: String, done: Boolean, onGrant: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(
            text((if (done) "✅  " else "⚠️  ") + label, 15f),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f),
        )
        if (!done) row.addView(Button(this).apply {
            text = "Allow"
            setOnClickListener { onGrant() }
        })
        return row
    }

    private fun header(s: String) = text(s, 19f, bold = true).apply {
        setPadding(0, dp(24), 0, dp(6))
    }

    private fun text(s: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(4))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val REQ_PERMS = 1
        const val REQ_PICK = 2
    }
}
