package com.chenavin.callbypass

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log

/** Plays the phone's ringtone on the alarm stream, looping, with vibration. */
object RingPlayer {
    private const val TAG = "CallBypass"
    private var player: MediaPlayer? = null
    private var vibrating = false

    val isPlaying: Boolean get() = player != null

    @Synchronized
    fun start(context: Context) {
        if (player != null) return
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context.applicationContext, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not play ringtone $uri", e)
            player?.release()
            player = null
        }

        val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        if (vibrator != null && vibrator.hasVibrator()) {
            val pattern = longArrayOf(0, 1000, 1000)
            vibrator.vibrate(
                VibrationEffect.createWaveform(pattern, 0),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
            )
            vibrating = true
        }
    }

    @Synchronized
    fun stop(context: Context) {
        player?.let {
            try {
                it.stop()
            } catch (_: IllegalStateException) {
            }
            it.release()
        }
        player = null
        if (vibrating) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.cancel()
            vibrating = false
        }
    }
}
