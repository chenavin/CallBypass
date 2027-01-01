package com.chenavin.callrecorder

import android.content.Context
import android.net.Uri

/** Remembers the latest recording, so the screen can show and play it. */
class LastResult(val message: String, val uri: Uri?) {
    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("last", Context.MODE_PRIVATE)

        fun save(context: Context, r: CallRecording.Result) {
            val lines = mutableListOf<String>()
            if (r.uri != null) lines += "${r.name}\n${r.seconds} seconds" else lines += "Nothing was saved."
            if (r.error != null) lines += "⚠️ Problem: ${r.error}"
            if (r.mutedPercent > 0) lines += "⚠️ Android muted the microphone for ${r.mutedPercent}% of it."
            prefs(context).edit()
                .putString("message", lines.joinToString("\n"))
                .putString("uri", r.uri?.toString())
                .apply()
        }

        fun load(context: Context): LastResult? {
            val p = prefs(context)
            val message = p.getString("message", null) ?: return null
            return LastResult(message, p.getString("uri", null)?.let(Uri::parse))
        }
    }
}
