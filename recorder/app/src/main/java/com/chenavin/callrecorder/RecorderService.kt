package com.chenavin.callrecorder

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent

/**
 * Holds the recording while a call is going on. It records only after Record is tapped, and
 * stops on Stop or when the call ends. See the manifest for why it is an accessibility service.
 */
class RecorderService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager
    private var recording: CallRecording? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val modeListener = AudioManager.OnModeChangedListener {
        // Re-check shortly after: the mode can flicker when the audio moves to the speaker.
        main.removeCallbacks(stopIfCallEnded)
        main.postDelayed(stopIfCallEnded, 1000)
        onChange?.invoke()
    }
    private val stopIfCallEnded = Runnable { if (!inCall) stopRecording() }

    val inCall: Boolean
        get() = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
    val isRecording: Boolean get() = recording != null

    override fun onServiceConnected() {
        audio = getSystemService(AudioManager::class.java)
        audio.addOnModeChangedListener(mainExecutor, modeListener)
        instance = this
        onChange?.invoke()
    }

    /** Returns what went wrong, or null if the recording started. Main thread only. */
    fun startRecording(): String? {
        if (recording != null) return null
        if (!inCall) return "Start a phone call first"
        return try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            val r = CallRecording(applicationContext) { result -> main.post { finished(result) } }
            r.start()
            recording = r
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callrecorder:recording")
                .apply { acquire(MAX_CALL_MS) }
            null
        } catch (e: Exception) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            "Could not start: ${e.message}"
        }
    }

    /** The result arrives a moment later, in [finished]. */
    fun stopRecording() {
        recording?.stop()
    }

    private fun finished(result: CallRecording.Result) {
        recording = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        LastResult.save(applicationContext, result)
        onChange?.invoke()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopRecording()
        stopSelf(startId)
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Recording", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RecorderService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Recording call")
            .setUsesChronometer(true)
            .setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_pause), "Stop", stop,
                ).build()
            )
            .build()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit // none are requested
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        if (instance !== this) return
        instance = null
        audio.removeOnModeChangedListener(modeListener)
        main.removeCallbacks(stopIfCallEnded)
        stopRecording()
        onChange?.invoke()
    }

    companion object {
        /** The running service, or null while its accessibility switch is off. Main thread only. */
        var instance: RecorderService? = null
            private set

        /** Called on the main thread when anything the screen shows has changed. */
        var onChange: (() -> Unit)? = null

        private const val ACTION_STOP = "com.chenavin.callrecorder.STOP"
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_ID = 1
        private const val MAX_CALL_MS = 4 * 60 * 60 * 1000L
    }
}
