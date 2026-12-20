#!/usr/bin/env python3
"""Static regression checks for Shift Alarm alarm recovery and schedule patterns."""
from pathlib import Path
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
manifest = ET.parse(root / "app/src/main/AndroidManifest.xml").getroot()
android = "{http://schemas.android.com/apk/res/android}"

permissions = {node.get(android + "name") for node in manifest.findall("uses-permission")}
required_permissions = {
    "android.permission.RECEIVE_BOOT_COMPLETED",
    "android.permission.SCHEDULE_EXACT_ALARM",
}
missing = required_permissions - permissions
assert not missing, f"Missing manifest permissions: {sorted(missing)}"

app = manifest.find("application")
assert app is not None
receivers = {node.get(android + "name"): node for node in app.findall("receiver")}
boot = receivers.get(".BootReceiver")
assert boot is not None, "BootReceiver is not registered"
actions = {
    action.get(android + "name")
    for intent_filter in boot.findall("intent-filter")
    for action in intent_filter.findall("action")
}
assert "android.intent.action.BOOT_COMPLETED" in actions
assert "android.intent.action.MY_PACKAGE_REPLACED" in actions
assert "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" in actions

base = root / "app/src/main/java/com/shiftalarm/app"
boot_source = (base / "BootReceiver.kt").read_text()
scheduler_source = (base / "AlarmScheduler.kt").read_text()
store_source = (base / "ShiftScheduleStore.kt").read_text()
assignment_source = (base / "PatternAssignmentStore.kt").read_text()
prefs_source = (base / "AlarmPreferences.kt").read_text()
receiver_source = (base / "AlarmReceiver.kt").read_text()
definition_source = (base / "ShiftDefinition.kt").read_text()
main_source = (base / "MainActivity.kt").read_text()
icon_source = (root / "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml").read_text()
icon_round_source = (root / "app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml").read_text()
icon_scale_source = (root / "app/src/main/res/drawable/shift_alarm_launcher_inset.xml").read_text()
icon_asset = root / "app/src/main/res/drawable-nodpi/shift_alarm_launcher.webp"
gradle_source = (root / "app/build.gradle.kts").read_text()

checks = {
    "boot receiver loads saved schedules": "getAllShifts()" in boot_source,
    "boot receiver reschedules each saved shift": "scheduler.scheduleShift(date, code)" in boot_source,
    "boot receiver checks exact-alarm access": "canScheduleExactAlarms()" in boot_source,
    "scheduler uses exact alarm clock API": "alarmManager.setAlarmClock(" in scheduler_source,
    "scheduler checks exact-alarm access": "canScheduleExactAlarms()" in scheduler_source,
    "schedule store persists changes synchronously": ".commit()" in store_source,
    "active alarm state persists synchronously": ".commit()" in prefs_source and "setActiveAlarm(" in prefs_source,
    "alarm receiver starts foreground alarm service": "startForegroundService(serviceIntent)" in receiver_source,
    "existing package ID is preserved": 'applicationId = "com.shiftalarm.app2"' in gradle_source,
    "Android 11+ compatibility is preserved": "minSdk = 30" in gradle_source,
    "both Pola 1 and Pola 2 are defined": 'ONE("1", "Pola 1")' in definition_source and 'TWO("2", "Pola 2")' in definition_source,
    "Pola 1 original shift definitions remain": 'ShiftDefinition("SF", LocalTime.of(12, 0), LocalTime.of(20, 30))' in definition_source and 'ShiftDefinition("R", LocalTime.of(6, 30), LocalTime.of(16, 0))' in definition_source,
    "Pola 2 shift definitions are present": all(code in definition_source for code in ['"PSF"', '"PSO"', '"MF1"', '"MO1"', '"MF2"', '"MO2"']),
    "Pola 2 midnight boundary is represented": 'LocalTime.MIDNIGHT, 1' in definition_source and 'LocalTime.MIDNIGHT, LocalTime.of(8, 0)' in definition_source,
    "Pola 2 schedule storage is separate": '"shift_schedule_pattern_2"' in store_source,
    "Pola 2 custom times are separate": '"alarm_time_2_$date"' in prefs_source and '"alarm_end_time_2_$date"' in prefs_source,
    "individual date pattern assignment is implemented": "fun setDate(date: LocalDate" in assignment_source and "fun getDateOverrides(month: YearMonth)" in assignment_source and "fun getPattern(date: LocalDate)" in assignment_source,
    "global default is used only for dates without an explicit assignment": "fun getGlobalPattern()" in assignment_source and "preferences.getString(dateKey(date), null) ?: getGlobalPattern().id" in assignment_source,
    "legacy month defaults are removed without freezing every day": "legacyKeys = preferences.all.keys.filter { it.startsWith(\"month_\") }" in assignment_source and "legacyKeys.forEach(editor::remove)" in assignment_source and "fun getPattern(date: LocalDate)" in assignment_source,
    "global pattern change updates only the global default": "fun setGlobalPattern(pattern: ShiftPattern)" in assignment_source and "putString(KEY_DEFAULT_PATTERN, pattern.id)" in assignment_source,
    "stored shifts backfill only missing date indexes": "val allStoredDates = (patternOne.keys + patternTwo.keys).distinct().sorted()" in assignment_source and "if (preferences.contains(dateKey(date))) return@forEach" in assignment_source and "inOne && !inTwo" in assignment_source and "inTwo && !inOne" in assignment_source,
    "orphaned date assignments without saved shifts are removed": "indexedDates.filter { it !in allStoredDates }" in assignment_source and "editor.remove(dateKey(date))" in assignment_source,
    "saved shifts without a date assignment are backfilled on every startup": "val allStoredDates = (patternOne.keys + patternTwo.keys).distinct().sorted()" in assignment_source and "allStoredDates.forEach { date ->" in assignment_source and "if (preferences.contains(dateKey(date))) return@forEach" in assignment_source,
    "legacy backfill never overwrites a saved date pattern": "if (preferences.contains(dateKey(date))) return@forEach" in assignment_source and "fun removeDate(date: LocalDate)" in assignment_source and "patternAssignments.removeDate(selectedDate)" in main_source,
    "pattern settings remain in Profile": '"POLA JADWAL DINAS"' in main_source,
    "profile offers one global active-pattern selector": "globalPatternSpinner" in main_source and "patternAssignments.setGlobalPattern(chosenPattern)" in main_source and "SIMPAN POLA AKTIF" in main_source and "PENGATURAN POLA PER BULAN" not in main_source,
    "global pattern change refreshes alarms for all assigned schedules": "patternAssignments.setGlobalPattern(chosenPattern)" in main_source and "rescheduleFutureShifts()" in main_source,
    "saving a calendar shift assigns only that date to the active pattern": "patternAssignments.setDate(selectedDate, activePattern)" in main_source,
    "switching date pattern preserves the old pattern's alarm cleanup": "previousScheduler.cancelShift(selectedDate, oldCode)" in main_source,
    "summary description does not mention patterns": "termasuk dari Pola 1 dan Pola 2" not in main_source and "Monthly summary combines shift codes from Pattern 1 and Pattern 2" not in main_source,
    "dark mode uses theme-aware text in shift and pattern controls": "setTextColor(primaryText)" in main_source and "setTextColor(if (isSelected) Color.WHITE" in main_source,
    "wallpaper label uses the concise WALLPAPER title": 'tr("WALLPAPER", "WALLPAPER"), secondaryText, 9.5f' in main_source,
    "wallpaper tile supports two-line text": "maxLines = 2" in main_source, 
    "alarm status checks full-screen permission and notification channel": "fullScreenAlarmReady()" in main_source and "channel.importance < android.app.NotificationManager.IMPORTANCE_HIGH" in main_source,
    "calendar reads pattern assigned to each date": "patternAssignments.getPattern(date)" in main_source,
    "calendar displays the shift from the pattern assigned to each date": "ShiftScheduleStore(this, datePattern).getShift(date)" in main_source and "datePattern == calendarPattern" not in main_source,
    "calendar displays date and shift code without pattern label": 'text = if (code == null) "$day" else "$day\\n$code"' in main_source and "Pola 1" not in main_source.split("private fun renderCalendar()", 1)[1].split("private fun ", 1)[0],
    "monthly summary combines patterns and groups by shift code": "activeScheduleEntries()" in main_source and "schedules.groupingBy { it.code }.eachCount()" in main_source,
    "boot restores schedules according to date assignments": "assignments.getPattern(date) != pattern" in boot_source,
    "midnight duplicate delivery is filtered": '"last_trigger_at"' in receiver_source and "triggerAt" in receiver_source,
    "confirmed original launcher artwork is included": icon_asset.is_file() and icon_asset.stat().st_size > 10000,
    "adaptive and round icons use the inset original artwork": "@drawable/shift_alarm_launcher_inset" in icon_source and "@drawable/shift_alarm_launcher_inset" in icon_round_source,
    "launcher artwork has balanced safe-area spacing": all(f'android:inset{side}="28dp"' in icon_scale_source for side in ("Left", "Top", "Right", "Bottom")),
    "launcher background remains white": "#FFFFFF" in (root / "app/src/main/res/values/ic_launcher_background.xml").read_text(),
}
failed = [name for name, passed in checks.items() if not passed]
for name, passed in checks.items():
    print(f"{'PASS' if passed else 'FAIL'}: {name}")
assert not failed, "Shift Alarm static checks failed: " + "; ".join(failed)
print("PASS: Shift Alarm static regression checks")
