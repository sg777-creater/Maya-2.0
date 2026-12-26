package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.MayaApplication
import com.example.R

/**
 * Play-policy-compliant Foreground Service hosting Maya's hands-free wake detector.
 * Android 14+ requires explicit `foregroundServiceType="microphone"` and persistent notification
 * with instant Mute/Unmute and Stop controls.
 */
class MayaWakeService : Service() {

    private val controller: WakeWordController
        get() = (application as MayaApplication).container.wakeWordController

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                controller.engageKillSwitch()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                val nextMuted = !controller.isMuted
                controller.setMuted(nextMuted)
                updateNotification(nextMuted)
                return START_STICKY
            }
            else -> {
                val notification = buildNotification(controller.isMuted)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        } else {
                            0
                        },
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                controller.start()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        controller.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_wake_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_wake_desc)
                setShowBadge(false)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(muted: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(muted))
    }

    private fun buildNotification(muted: Boolean): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val muteIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MayaWakeService::class.java).setAction(ACTION_TOGGLE_MUTE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, MayaWakeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = if (muted) getString(R.string.notif_wake_muted) else getString(R.string.notif_wake_title)
        val muteLabel = if (muted) getString(R.string.notif_action_unmute) else getString(R.string.notif_action_mute)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(getString(R.string.notif_wake_text))
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, muteLabel, muteIntent)
            .addAction(0, getString(R.string.notif_action_stop), stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "maya_wake_channel"
        private const val NOTIFICATION_ID = 4101
        const val ACTION_START = "com.example.maya.ACTION_WAKE_START"
        const val ACTION_STOP = "com.example.maya.ACTION_WAKE_STOP"
        const val ACTION_TOGGLE_MUTE = "com.example.maya.ACTION_WAKE_MUTE"

        fun start(context: Context) {
            val intent = Intent(context, MayaWakeService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MayaWakeService::class.java))
        }
    }
}
