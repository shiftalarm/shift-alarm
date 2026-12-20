package com.shiftalarm.app

import android.content.Context
import java.time.LocalDate
import java.time.YearMonth

data class PatternSegment(val startDay: Int, val endDay: Int, val pattern: ShiftPattern)

/** One pattern per date; a month can be divided into separate date ranges. */
class PatternAssignmentStore(context: Context) {
    private val preferences = context.getSharedPreferences("shift_alarm_pattern_assignments", Context.MODE_PRIVATE)

    /** The global default applies only when a date has no saved assignment. */
    fun getGlobalPattern(): ShiftPattern =
        ShiftPattern.fromId(preferences.getString(KEY_DEFAULT_PATTERN, ShiftPattern.ONE.id))

    fun getPattern(date: LocalDate): ShiftPattern =
        ShiftPattern.fromId(preferences.getString(dateKey(date), null) ?: getGlobalPattern().id)

    fun getMonthDefault(month: YearMonth): ShiftPattern =
        ShiftPattern.fromId(preferences.getString(monthKey(month), null)
            ?: preferences.getString(KEY_DEFAULT_PATTERN, ShiftPattern.ONE.id))

    fun setDate(date: LocalDate, pattern: ShiftPattern) {
        check(preferences.edit().putString(dateKey(date), pattern.id).commit()) {
            "Gagal menyimpan pola untuk tanggal tersebut."
        }
    }

    fun getDateOverrides(month: YearMonth): Map<LocalDate, ShiftPattern> =
        preferences.all.mapNotNull { (key, value) ->
            if (!key.startsWith("date_")) return@mapNotNull null
            val date = runCatching { LocalDate.parse(key.removePrefix("date_")) }.getOrNull()
                ?: return@mapNotNull null
            if (YearMonth.from(date) != month) return@mapNotNull null
            val id = value as? String ?: return@mapNotNull null
            date to ShiftPattern.fromId(id)
        }.toMap()

    fun setMonthDefault(month: YearMonth, pattern: ShiftPattern) {
        check(preferences.edit().putString(monthKey(month), pattern.id).commit())
    }

    /**
     * Change the default used by dates that have never been assigned.
     * Existing date assignments are immutable during this operation.
     * Legacy month defaults are materialized into per-date assignments first,
     * so schedules created with the former monthly feature keep their pattern.
     */
    /**
     * Retire old month-wide defaults without converting every day into a
     * permanent date override. Only dates that actually contain a saved shift
     * are assigned by migrateLegacyData(); all other dates follow the current
     * global active pattern.
     */
    fun migrateLegacyMonthDefaults() {
        val legacyKeys = preferences.all.keys.filter { it.startsWith("month_") }
        if (legacyKeys.isEmpty()) return
        val editor = preferences.edit()
        legacyKeys.forEach(editor::remove)
        check(editor.commit()) { "Gagal menghapus pengaturan pola bulanan lama." }
    }

    fun setGlobalPattern(pattern: ShiftPattern) {
        // Changing the global default must not manufacture date assignments
        // from obsolete month-wide defaults. Explicit date assignments remain
        // untouched; unassigned dates immediately follow the new global value.
        val editor = preferences.edit().putString(KEY_DEFAULT_PATTERN, pattern.id)
        preferences.all.keys.filter { it.startsWith("month_") }.forEach(editor::remove)
        check(editor.commit()) { "Gagal menyimpan pola aktif." }
    }

    fun setRange(start: LocalDate, end: LocalDate, pattern: ShiftPattern) {
        require(!start.isAfter(end)) { "Tanggal awal tidak boleh melewati tanggal akhir." }
        require(YearMonth.from(start) == YearMonth.from(end)) { "Rentang harus berada dalam satu bulan." }
        val editor = preferences.edit()
        var date = start
        while (!date.isAfter(end)) {
            editor.putString(dateKey(date), pattern.id)
            date = date.plusDays(1)
        }
        check(editor.commit()) { "Gagal menyimpan rentang pola jadwal." }
    }

    fun getSegments(month: YearMonth): List<PatternSegment> {
        val result = mutableListOf<PatternSegment>()
        var startDay = 1
        var current = getPattern(month.atDay(1))
        for (day in 2..month.lengthOfMonth()) {
            val pattern = getPattern(month.atDay(day))
            if (pattern != current) {
                result += PatternSegment(startDay, day - 1, current)
                startDay = day
                current = pattern
            }
        }
        result += PatternSegment(startDay, month.lengthOfMonth(), current)
        return result
    }

    /** One-time migration; existing schedule data is never moved or deleted. */
    fun migrateLegacyData(
        patternOne: Map<LocalDate, String>,
        patternTwo: Map<LocalDate, String>,
        previouslyActive: ShiftPattern
    ) {
        val alreadyMigrated = preferences.getBoolean(KEY_MIGRATED, false)
        val editor = preferences.edit()
        var changed = false
        if (!alreadyMigrated) {
            editor.putString(KEY_DEFAULT_PATTERN, previouslyActive.id)
            changed = true
        }

        // Reconcile the assignment index against the two authoritative
        // schedule stores on every startup. A date saved only in Pattern 1
        // belongs to Pattern 1; a date saved only in Pattern 2 belongs to
        // Pattern 2, regardless of the currently selected global default.
        // Orphan assignments (including all-days generated by old monthly
        // migration code) are removed so those dates follow the global default.
        val allStoredDates = (patternOne.keys + patternTwo.keys).toSet()
        val indexedDates = preferences.all.keys
            .filter { it.startsWith("date_") }
            .mapNotNull { key ->
                runCatching { LocalDate.parse(key.removePrefix("date_")) }.getOrNull()
            }.toSet()
        (allStoredDates + indexedDates).forEach { date ->
            val inOne = patternOne.containsKey(date)
            val inTwo = patternTwo.containsKey(date)
            val key = dateKey(date)
            val existing = preferences.getString(key, null)
            when {
                inOne && !inTwo && existing != ShiftPattern.ONE.id -> {
                    editor.putString(key, ShiftPattern.ONE.id)
                    changed = true
                }
                inTwo && !inOne && existing != ShiftPattern.TWO.id -> {
                    editor.putString(key, ShiftPattern.TWO.id)
                    changed = true
                }
                inOne && inTwo && existing == null -> {
                    editor.putString(key, previouslyActive.id)
                    changed = true
                }
                !inOne && !inTwo && existing != null -> {
                    editor.remove(key)
                    changed = true
                }
            }
        }

        if (!alreadyMigrated) {
            editor.putBoolean(KEY_MIGRATED, true)
            changed = true
        }
        if (changed) check(editor.commit()) { "Gagal memigrasikan dan mempertahankan pola jadwal lama." }
    }

    private fun dateKey(date: LocalDate) = "date_$date"
    private fun monthKey(month: YearMonth) = "month_$month"

    companion object {
        private const val KEY_DEFAULT_PATTERN = "default_pattern"
        private const val KEY_MIGRATED = "migrated_from_global_pattern_v1"
    }
}
