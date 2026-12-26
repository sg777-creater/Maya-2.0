package com.example.service

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.example.data.model.DeviceContextSnapshot
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Reads zero-permission live device context (time, date, day, battery level)
 * and safely opens requested Android apps so Maya behaves like she truly knows your phone.
 */
object DeviceContextHelper {

    fun snapshot(context: Context): DeviceContextSnapshot {
        val now = Date()
        val cal = Calendar.getInstance()
        val time = SimpleDateFormat("h:mm a", Locale.US).format(now)
        val date = SimpleDateFormat("d MMMM yyyy", Locale.US).format(now)
        val day = SimpleDateFormat("EEEE", Locale.US).format(now)

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else null
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        return DeviceContextSnapshot(
            timeText = time,
            dateText = date,
            dayOfWeek = day,
            hourOfDay = cal.get(Calendar.HOUR_OF_DAY),
            batteryPercent = percent,
            isCharging = charging,
        )
    }

    fun launchTarget(context: Context, target: String): Boolean {
        val intent = when (target.lowercase()) {
            "com.whatsapp", "whatsapp" -> context.packageManager.getLaunchIntentForPackage("com.whatsapp")
                ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
            "com.google.android.youtube", "youtube" -> context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
            "com.instagram.android", "instagram" -> context.packageManager.getLaunchIntentForPackage("com.instagram.android")
            "com.android.chrome", "chrome", "browser" -> context.packageManager.getLaunchIntentForPackage("com.android.chrome")
            "settings" -> Intent(Settings.ACTION_SETTINGS)
            "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "dialer", "phone" -> Intent(Intent.ACTION_DIAL)
            "alarm", "clock" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            else -> context.packageManager.getLaunchIntentForPackage(target)
        } ?: return false

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
