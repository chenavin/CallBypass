package com.chenavin.callbypass

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log

/**
 * Runs while a chosen contact's call is ringing. It is a foreground service so
 * Android keeps it alive in the background; that needs the app's battery usage set
 * to "Unrestricted" (the setup screen asks for it).
 */
class LoudRingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { finish() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finish()
            return START_NOT_STICKY
        }
        val name = intent?.getStringExtra(EXTRA_NAME) ?: "Chosen contact"
        val testSeconds = intent?.getIntExtra(EXTRA_TEST_SECONDS, 0) ?: 0

        startForeground(
            NOTIFICATION_ID,
            buildNotification(name, testSeconds > 0),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        if (!isRunning) {
            isRunning = true
            val playOwnRing = AudioOverride.apply(this) || testSeconds > 0
            if (playOwnRing) RingPlayer.start(this)
        }
        // Safety net: never ring longer than this, even if the "call ended" signal is missed.
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, if (testSeconds > 0) testSeconds * 1000L else MAX_RING_MS)
        return START_NOT_STICKY
    }

    private fun finish() {
        handler.removeCallbacks(timeout)
        RingPlayer.stop(this)
        AudioOverride.restore(this)
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (isRunning) {
            RingPlayer.stop(this)
            AudioOverride.restore(this)
            isRunning = false
        }
        handler.removeCallbacks(timeout)
        super.onDestroy()
    }

    private fun buildNotification(name: String, test: Boolean): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Loud ring", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while a chosen contact's call is ringing out loud"
                setSound(null, null)
            }
        )
        val silence = PendingIntent.getBroadcast(
            this, 0, Intent(this, SilenceReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val silenceAction = Notification.Action.Builder(null, "Silence", silence).build()
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle(if (test) "Testing loud ring" else "Loud ring: $name")
            .setContentText("Ringing out loud even on vibrate, silent or Do Not Disturb")
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_CALL)
            .addAction(silenceAction)
            .build()
    }

    /** The "Silence" button on the notification. */
    class SilenceReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = stop(context)
    }

    companion object {
        private const val TAG = "CallBypass"
        private const val CHANNEL_ID = "loud_ring"
        private const val NOTIFICATION_ID = 1
        private const val MAX_RING_MS = 90_000L
        private const val ACTION_STOP = "com.chenavin.callbypass.STOP"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_TEST_SECONDS = "test_seconds"

        @Volatile
        var isRunning = false
            private set

        fun start(context: Context, name: String, testSeconds: Int = 0) {
            val intent = Intent(context, LoudRingService::class.java)
                .putExtra(EXTRA_NAME, name)
                .putExtra(EXTRA_TEST_SECONDS, testSeconds)
            try {
                context.startForegroundService(intent)
            } catch (e: Exception) {
                // Usually means battery usage is not "Unrestricted". Ring anyway from
                // this process; it normally lives long enough for one call.
                Log.w(TAG, "Foreground service not allowed, ringing without it", e)
                if (AudioOverride.apply(context)) RingPlayer.start(context)
            }
        }

        fun stop(context: Context) {
            if (isRunning) {
                try {
                    context.startService(
                        Intent(context, LoudRingService::class.java).setAction(ACTION_STOP)
                    )
                    return
                } catch (e: Exception) {
                    Log.w(TAG, "Could not reach the service to stop it", e)
                }
            }
            RingPlayer.stop(context)
            AudioOverride.restore(context)
        }
    }
}
