package com.shiftalarm.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class AlarmReceiver : BroadcastReceiver() {

    companion object {
        const val ATTENDANCE_NOTIFICATION_ID = 2030
    }

    override fun onReceive(context: Context, intent: Intent) {
        val shiftCode = intent.getStringExtra(AlarmScheduler.EXTRA_SHIFT_CODE) ?: return
        val date = intent.getStringExtra(AlarmScheduler.EXTRA_DATE) ?: return
        val alarmType = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TYPE)
            ?: AlarmScheduler.ALARM_TYPE_START
        val isSnooze = intent.action == AlarmScheduler.ACTION_SNOOZE
        val patternId = intent.getStringExtra(AlarmScheduler.EXTRA_PATTERN_ID) ?: ShiftPattern.ONE.id
        val reminderMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_REMINDER, 0)
        val triggerAt = intent.getLongExtra(AlarmScheduler.EXTRA_TRIGGER_AT, 0L)

        var resolvedShiftCode = shiftCode
        var resolvedDate = date
        var resolvedAlarmTime = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TIME)
        var resolvedAlarmType = alarmType

        if (!isSnooze && patternId == ShiftPattern.TWO.id && triggerAt > 0L) {
            val shiftDate = runCatching { LocalDate.parse(date) }.getOrNull()
            if (shiftDate != null) {
                val schedules = ShiftScheduleStore(context, ShiftPattern.TWO)
                val prefs = AlarmPreferences(context, ShiftPattern.TWO)
                val isExactlyMidnight = Instant.ofEpochMilli(triggerAt)
                    .atZone(ZoneId.systemDefault()).toLocalTime().toString() == "00:00"
                val pairedCode = if (!isExactlyMidnight) null else when {
                    alarmType == AlarmScheduler.ALARM_TYPE_END && shiftCode in setOf("MF1", "MO1") -> {
                        val nextDate = shiftDate.plusDays(1)
                        val nextCode = schedules.getShift(nextDate)
                        val expected = if (shiftCode == "MF1") "MF2" else "MO2"
                        val nextDefinition = ShiftDefinitions.find(expected, ShiftPattern.TWO)
                        val nextStart = nextDefinition?.let { prefs.getStartAlarmTime(nextDate, it.startTime) }
                        if (nextCode == expected && nextStart?.toString() == "00:00") expected else null
                    }
                    alarmType == AlarmScheduler.ALARM_TYPE_START && shiftCode in setOf("MF2", "MO2") -> {
                        val previousDate = shiftDate.minusDays(1)
                        val previousCode = schedules.getShift(previousDate)
                        val expected = if (shiftCode == "MF2") "MF1" else "MO1"
                        val previousDefinition = ShiftDefinitions.find(expected, ShiftPattern.TWO)
                        val previousEnd = previousDefinition?.let { prefs.getEndAlarmTime(previousDate, it.endTime) }
                        if (previousCode == expected && previousEnd?.toString() == "00:00") expected else null
                    }
                    else -> null
                }
                if (pairedCode != null) {
                    val firstCode = if (shiftCode.endsWith("1")) shiftCode else pairedCode
                    val secondCode = if (shiftCode.endsWith("2")) shiftCode else pairedCode
                    resolvedShiftCode = "$firstCode+$secondCode"
                    resolvedDate = Instant.ofEpochMilli(triggerAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                    resolvedAlarmTime = "00:00"
                    resolvedAlarmType = AlarmScheduler.ALARM_TYPE_TRANSITION
                }
            }
        }

        if (!isSnooze && alarmType == AlarmScheduler.ALARM_TYPE_START &&
            reminderMinutes == AlarmScheduler.ATTENDANCE_REMINDER_MINUTES) {
            startAttendanceReminder(context, shiftCode, date)
            return
        }

        // Deduplicate only a verified paired midnight transition. Unrelated
        // shifts that happen to share a trigger instant must still ring.
        if (!isSnooze && resolvedAlarmType == AlarmScheduler.ALARM_TYPE_TRANSITION && triggerAt > 0L) {
            val dedupe = context.getSharedPreferences("shift_alarm_delivery_dedupe", Context.MODE_PRIVATE)
            val transitionKey = "transition_${resolvedDate}_${resolvedShiftCode}"
            synchronized(AlarmReceiver::class.java) {
                if (dedupe.getLong(transitionKey, Long.MIN_VALUE) == triggerAt) return
                dedupe.edit().putLong(transitionKey, triggerAt).commit()
            }
        }

        val serviceIntent = Intent(context, AlarmService::class.java).apply {
            action = intent.action ?: AlarmScheduler.ACTION_ALARM
            putExtra(AlarmScheduler.EXTRA_SHIFT_CODE, resolvedShiftCode)
            putExtra(AlarmScheduler.EXTRA_DATE, resolvedDate)
            putExtra(AlarmScheduler.EXTRA_REMINDER, 0)
            putExtra(AlarmScheduler.EXTRA_ALARM_TIME, resolvedAlarmTime)
            putExtra(AlarmScheduler.EXTRA_ALARM_TYPE, resolvedAlarmType)
            putExtra(AlarmScheduler.EXTRA_PATTERN_ID, patternId)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
            else context.startService(serviceIntent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun startAttendanceReminder(context: Context, shiftCode: String, date: String) {
        val serviceIntent = Intent(context, AttendanceReminderService::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_SHIFT_CODE, shiftCode)
            putExtra(AlarmScheduler.EXTRA_DATE, date)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
            else context.startService(serviceIntent)
        } catch (error: Exception) {
            error.printStackTrace()
            showAttendanceReminderFallback(context, shiftCode, date)
        }
    }

    private fun showAttendanceReminderFallback(context: Context, shiftCode: String, date: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefs = AlarmPreferences(context)
        val reminderText = prefs.getAttendanceReminderText()
        val soundUri = prefs.getAttendanceRingtoneUri() ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val channelId = "shift_attendance_fallback_v4_" + (soundUri?.toString()?.hashCode()?.toUInt()?.toString(16) ?: "default")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Pengingat Absen", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Pengingat persiapan dinas 30 menit sebelum alarm utama"
                setShowBadge(false)
                enableVibration(true)
                setSound(soundUri, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
            manager.createNotificationChannel(channel)
        }

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context).setPriority(Notification.PRIORITY_HIGH).setSound(soundUri)
        }.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Persiapan Dinas $shiftCode")
            .setContentText(reminderText)
            .setStyle(Notification.BigTextStyle().bigText(reminderText))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOngoing(false)
            .build()

        try {
            manager.notify((date + "-" + shiftCode).hashCode(), notification)
        } catch (_: SecurityException) {
            // Izin notifikasi boleh dimatikan; alarm utama tetap dijadwalkan terpisah.
        }
    }
}
