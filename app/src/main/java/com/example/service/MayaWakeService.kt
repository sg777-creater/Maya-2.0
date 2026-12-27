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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.MayaApplication
import com.example.R

/**
 * Play-policy-compliant Foreground Service hosting both:
 * 1. Maya's hands-free wake detector, AND
 * 2. Continuous background Live Talk session (keeps talking/listening across Home screen,
 *    YouTube, WhatsApp, or screen-off until the user explicitly taps Stop).
 */
class MayaWakeService : Service() {

    private val appContainer
        get() = (application as MayaApplication).container

    private val controller: WakeWordController
        get() = appContainer.wakeWordController

    private val liveSession: MayaLiveSessionCoordinator
        get() = appContainer.liveSession

    private var wakeLock: PowerManager.WakeLock? = null
    private var liveTalkMode = false

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                liveTalkMode = false
                releaseWakeLock()
                liveSession.stopLiveTalk()
                controller.engageKillSwitch()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_LIVE -> {
                liveTalkMode = false
                releaseWakeLock()
                liveSession.stopLiveTalk()
                controller.resumeFromLiveTalk()
                if (!controller.isRunning) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                updateNotification(muted = controller.isMuted, liveMode = false)
                return START_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                val nextMuted = !controller.isMuted
                controller.setMuted(nextMuted)
                if (nextMuted) {
                    liveSession.pauseForMute()
                } else if (liveTalkMode) {
                    liveSession.resumeFromMute()
                }
                updateNotification(muted = nextMuted, liveMode = liveTalkMode)
                return START_STICKY
            }
            ACTION_START_LIVE -> {
                liveTalkMode = true
                promoteForeground(muted = controller.isMuted, liveMode = true)
                acquireWakeLock()
                controller.suspendForLiveTalk()
                liveSession.startLiveTalk()
                return START_STICKY
            }
            else -> {
                promoteForeground(muted = controller.isMuted, liveMode = liveTalkMode)
                if (!liveTalkMode) {
                    controller.start()
                }
                return START_STICKY
            }
        }
    }

    private fun promoteForeground(muted: Boolean, liveMode: Boolean) {
        val notification = buildNotification(muted = muted, liveMode = liveMode)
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
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(PowerManager::class.java) ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Maya:LiveTalkWakeLock").apply {
                setReferenceCounted(false)
                acquire(2 * 60 * 60 * 1000L) // Safe 2-hour cap, released immediately on Stop
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        if (!liveTalkMode) {
            controller.stop()
        }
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

    private fun updateNotification(muted: Boolean, liveMode: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(muted = muted, liveMode = liveMode))
    }

    private fun buildNotification(muted: Boolean, liveMode: Boolean): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val muteIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MayaWakeService::class.java).setAction(ACTION_TOGGLE_MUTE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopAction = if (liveMode) ACTION_STOP_LIVE else ACTION_STOP
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, MayaWakeService::class.java).setAction(stopAction),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = when {
            muted -> getString(R.string.notif_wake_muted)
            liveMode -> getString(R.string.notif_live_title)
            else -> getString(R.string.notif_wake_title)
        }
        val text = if (liveMode && !muted) {
            getString(R.string.notif_live_text)
        } else {
            getString(R.string.notif_wake_text)
        }
        val muteLabel = if (muted) getString(R.string.notif_action_unmute) else getString(R.string.notif_action_mute)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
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
        const val ACTION_START_LIVE = "com.example.maya.ACTION_LIVE_START"
        const val ACTION_STOP_LIVE = "com.example.maya.ACTION_LIVE_STOP"
        const val ACTION_STOP = "com.example.maya.ACTION_WAKE_STOP"
        const val ACTION_TOGGLE_MUTE = "com.example.maya.ACTION_WAKE_MUTE"

        fun start(context: Context) {
            val intent = Intent(context, MayaWakeService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun startLiveTalk(context: Context) {
            val intent = Intent(context, MayaWakeService::class.java).setAction(ACTION_START_LIVE)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stopLiveTalk(context: Context) {
            val intent = Intent(context, MayaWakeService::class.java).setAction(ACTION_STOP_LIVE)
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MayaWakeService::class.java))
        }
    }
}
