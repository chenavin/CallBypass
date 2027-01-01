package com.chenavin.callrecorder

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** The one screen of the test app: setup, Record / Stop, and play the last recording. */
class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private var player: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        RecorderService.onChange = ::render
        render()
    }

    override fun onPause() {
        RecorderService.onChange = null
        stopPlaying()
        super.onPause()
    }

    private fun render() {
        root.removeAllViews()
        val service = RecorderService.instance
        val micOk = granted(Manifest.permission.RECORD_AUDIO)

        root.addView(text("Call Recorder Test", 26f, bold = true))

        root.addView(text("1. Setup", 19f, bold = true))
        root.addView(step("Microphone and notifications", micOk) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS), 1,
            )
        })
        root.addView(step("Accessibility switch for Call Recorder Test", service != null) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            toast("Find Call Recorder Test in the list and turn it on")
        })
        if (service == null) {
            root.addView(text(
                "Greyed out or \"Restricted setting\"? Try the switch once, then open App info below, " +
                    "tap ⋮ at the top right, choose Allow restricted settings, and try again.", 14f,
            ))
            root.addView(button("Open App info") { openAppInfo() })
        }

        root.addView(text("2. Record during a call", 19f, bold = true))
        val recording = service?.isRecording == true
        root.addView(button(if (recording) "■  Stop" else "●  Record") {
            if (recording) {
                service?.stopRecording()
            } else {
                stopPlaying()
                service?.startRecording()?.let(::toast)
                render()
            }
        }.apply {
            textSize = 24f
            minHeight = dp(96)
            isEnabled = recording || (micOk && service != null)
        })
        root.addView(text(
            when {
                recording -> "Recording. Go back to your call. It stops by itself when the call ends."
                service?.inCall == true -> "You are in a call. Tap Record."
                else -> "Start a call, come back here, and tap Record."
            }, 15f,
        ))

        root.addView(text("3. Listen", 19f, bold = true))
        val last = LastResult.load(this)
        root.addView(text(last?.message ?: "No recording yet.", 15f))
        if (last?.uri != null && !recording) {
            root.addView(button(if (player == null) "▶  Play" else "■  Stop playing") {
                if (player == null) play(last.uri) else stopPlaying()
                render()
            })
        }
        root.addView(text("Saved in the Files app under Recordings > ${CallRecording.FOLDER}.", 14f))
    }

    private fun play(uri: Uri) {
        val p = MediaPlayer()
        try {
            p.setDataSource(this, uri)
            p.setOnCompletionListener {
                stopPlaying()
                render()
            }
            p.prepare()
            p.start()
            player = p
        } catch (e: Exception) {
            p.release()
            toast("Could not play it: ${e.message}")
        }
    }

    private fun stopPlaying() {
        player?.release()
        player = null
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        // An empty result means the request was interrupted, not refused.
        if (perms.isNotEmpty() && !granted(Manifest.permission.RECORD_AUDIO)) {
            toast("Allow Microphone under Permissions")
            openAppInfo()
        }
        render()
    }

    private fun openAppInfo() = startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    )

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun step(label: String, done: Boolean, onAllow: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            text((if (done) "✅  " else "⚠️  ") + label, 15f),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f),
        )
        if (!done) row.addView(button("Allow", onAllow))
        return row
    }

    private fun text(s: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(if (bold) 20 else 4), 0, dp(4))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
