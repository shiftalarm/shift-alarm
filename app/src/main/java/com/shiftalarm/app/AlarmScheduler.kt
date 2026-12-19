package com.shiftalarm.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class AlarmScheduler(context: Context, private val pattern: ShiftPattern = ShiftPattern.ONE) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    companion object {
        const val ACTION_ALARM = "com.shiftalarm.app.ACTION_ALARM"
        const val ACTION_SNOOZE = "com.shiftalarm.app.ACTION_SNOOZE"
        const val EXTRA_SHIFT_CODE = "shift_code"
        const val EXTRA_DATE = "shift_date"
        const val EXTRA_REMINDER = "reminder_minutes"
        const val EXTRA_ALARM_TIME = "alarm_time"
        const val EXTRA_ALARM_TYPE = "alarm_type"
        const val EXTRA_PATTERN_ID = "pattern_id"
        const val ALARM_TYPE_START = "START"
        const val ALARM_TYPE_END = "END"
        const val ATTENDANCE_REMINDER_MINUTES = 30
        val REMINDER_MINUTES = listOf(ATTENDANCE_REMINDER_MINUTES, 0)
        private val LEGACY_REMINDER_MINUTES = listOf(60, 30, 15, 0)
    }

    fun canScheduleExactAlarms(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) alarmManager.canScheduleExactAlarms() else true

    fun scheduleShift(date: LocalDate, shiftCode: String) {
        val shift = ShiftDefinitions.find(shiftCode, pattern) ?: throw IllegalArgumentException("Kode shift tidak dikenal")
        cancelScheduledAlarms(date, shift.code)

        val preferences = AlarmPreferences(appContext, pattern)
        val startTime = preferences.getStartAlarmTime(date, shift.startTime)
        val endTime = preferences.getEndAlarmTime(date, shift.endTime)
        val start = LocalDateTime.of(date, startTime)
        val now = LocalDateTime.now()
        val reminderTime = start.minusMinutes(ATTENDANCE_REMINDER_MINUTES.toLong())

        if (preferences.isAttendanceReminderEnabled() && reminderTime.isAfter(now)) {
            scheduleAlarm(reminderTime, date, shift.code, ATTENDANCE_REMINDER_MINUTES, startTime.toString(), ALARM_TYPE_START)
        }
        if (start.isAfter(now)) {
            scheduleAlarm(start, date, shift.code, 0, startTime.toString(), ALARM_TYPE_START)
        }

        val endDate = date.plusDays(shift.endDayOffset.toLong())
        val end = LocalDateTime.of(endDate, endTime)
        if (end.isAfter(now)) {
            scheduleAlarm(end, date, shift.code, 0, endTime.toString(), ALARM_TYPE_END)
        }
    }

    private fun scheduleAlarm(
        dateTime: LocalDateTime,
        date: LocalDate,
        shiftCode: String,
        reminderMinutes: Int,
        alarmTime: String,
        alarmType: String
    ) {
        if (!canScheduleExactAlarms()) throw SecurityException("Izin alarm tepat belum diberikan")
        val triggerMillis = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // A shared instant identity prevents duplicate alarms at shift boundaries.
        val requestCode = if (reminderMinutes > 0) {
            "$date-$shiftCode-$reminderMinutes-${pattern.id}".hashCode()
        } else {
            boundaryRequestCode(dateTime)
        }
        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = ACTION_ALARM
            putExtra(EXTRA_SHIFT_CODE, shiftCode)
            putExtra(EXTRA_DATE, date.toString())
            putExtra(EXTRA_REMINDER, reminderMinutes)
            putExtra(EXTRA_ALARM_TIME, alarmTime)
            putExtra(EXTRA_ALARM_TYPE, alarmType)
            putExtra(EXTRA_PATTERN_ID, pattern.id)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAsAlarmClock(triggerMillis, pendingIntent)
    }

    fun scheduleSnooze(shiftCode: String, date: LocalDate, alarmType: String, alarmTime: String) {
        if (!canScheduleExactAlarms()) throw SecurityException("Izin alarm tepat belum diberikan")
        val triggerMillis = System.currentTimeMillis() + 5 * 60 * 1000L
        val requestCode = snoozeRequestCode(shiftCode, date, alarmType)
        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_SHIFT_CODE, shiftCode)
            putExtra(EXTRA_DATE, date.toString())
            putExtra(EXTRA_REMINDER, 0)
            putExtra(EXTRA_ALARM_TIME, alarmTime)
            putExtra(EXTRA_ALARM_TYPE, alarmType)
            putExtra(EXTRA_PATTERN_ID, pattern.id)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAsAlarmClock(triggerMillis, pendingIntent)
    }

    /**
     * Restore an alarm that was already ringing when Android restarted.
     * The exact restore alarm is delivered through AlarmReceiver, which is
     * allowed to start the foreground alarm service from an exact alarm.
     */
    fun scheduleActiveAlarmRestore(active: AlarmPreferences.ActiveAlarm) {
        if (!canScheduleExactAlarms()) return
        val triggerMillis = System.currentTimeMillis() + 2_500L
        val requestCode = "ACTIVE-RESTORE-${active.date}-${active.shiftCode}-${active.patternId}".hashCode()
        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = ACTION_ALARM
            putExtra(EXTRA_SHIFT_CODE, active.shiftCode)
            putExtra(EXTRA_DATE, active.date)
            putExtra(EXTRA_REMINDER, 0)
            putExtra(EXTRA_ALARM_TIME, active.alarmTime)
            putExtra(EXTRA_ALARM_TYPE, active.alarmType)
            putExtra(EXTRA_PATTERN_ID, active.patternId)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAsAlarmClock(triggerMillis, pendingIntent)
    }

    private fun setAsAlarmClock(triggerMillis: Long, operation: PendingIntent) {
        val showIntent = PendingIntent.getActivity(
            appContext, 9917,
            Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAlarmClock(
            AlarmManager.AlarmClockInfo(triggerMillis, showIntent),
            operation
        )
    }

    // Routine rescheduling must not erase a pending five-minute snooze.
    fun cancelScheduledAlarms(date: LocalDate, shiftCode: String) {
        val shift = ShiftDefinitions.find(shiftCode, pattern) ?: return
        val prefs = AlarmPreferences(appContext, pattern)
        val start = LocalDateTime.of(date, prefs.getStartAlarmTime(date, shift.startTime))
        val endDate = date.plusDays(shift.endDayOffset.toLong())
        val end = LocalDateTime.of(endDate, prefs.getEndAlarmTime(date, shift.endTime))
        val reminder = start.minusMinutes(ATTENDANCE_REMINDER_MINUTES.toLong())
        cancelPending(reminderRequestCode(date, shiftCode), ACTION_ALARM)
        cancelPending(boundaryRequestCode(start), ACTION_ALARM)
        cancelPending(boundaryRequestCode(end), ACTION_ALARM)
        for (minutes in LEGACY_REMINDER_MINUTES) cancelPending("$date-$shiftCode-$minutes".hashCode(), ACTION_ALARM)
        cancelPending("$date-$shiftCode-END".hashCode(), ACTION_ALARM)
    }

    private fun reminderRequestCode(date: LocalDate, shiftCode: String): Int =
        "$date-$shiftCode-$ATTENDANCE_REMINDER_MINUTES-${pattern.id}".hashCode()

    private fun boundaryRequestCode(time: LocalDateTime): Int =
        "SHIFT-BOUNDARY-" + time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().hashCode()

    private fun cancelPending(requestCode: Int, action: String) {
        val intent = Intent(appContext, AlarmReceiver::class.java).apply { this.action = action }
        val pendingIntent = PendingIntent.getBroadcast(appContext, requestCode, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        pendingIntent?.let { alarmManager.cancel(it); it.cancel() }
    }

    // Explicitly cancel snoozes only when the user replaces or deletes a shift.
    fun cancelShift(date: LocalDate, shiftCode: String) {
        cancelScheduledAlarms(date, shiftCode)
        cancelSnooze(shiftCode, date, ALARM_TYPE_START)
        cancelSnooze(shiftCode, date, ALARM_TYPE_END)
    }

    fun cancelSnooze(shiftCode: String, date: LocalDate, alarmType: String) {
        val intent = Intent(appContext, AlarmReceiver::class.java).apply { action = ACTION_SNOOZE }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext, snoozeRequestCode(shiftCode, date, alarmType), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        pendingIntent?.let { alarmManager.cancel(it); it.cancel() }
    }

    private fun snoozeRequestCode(shiftCode: String, date: LocalDate, alarmType: String): Int =
        "$date-$shiftCode-SNOOZE-$alarmType-${pattern.id}".hashCode()
}
