package com.shiftalarm.app

import android.content.Context
import java.time.LocalDate
import java.time.YearMonth

data class PatternSegment(val startDay: Int, val endDay: Int, val pattern: ShiftPattern)

/** One pattern per date; a month can be divided into separate date ranges. */
class PatternAssignmentStore(context: Context) {
    private val preferences = context.getSharedPreferences("shift_alarm_pattern_assignments", Context.MODE_PRIVATE)

    fun getPattern(date: LocalDate): ShiftPattern {
        val id = preferences.getString(dateKey(date), null)
            ?: preferences.getString(monthKey(YearMonth.from(date)), null)
            ?: preferences.getString(KEY_DEFAULT_PATTERN, ShiftPattern.ONE.id)
        return ShiftPattern.fromId(id)
    }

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
     * Change the base pattern for every date, regardless of month.
     * Old date/month exceptions are cleared, but shift schedules in both
     * ShiftScheduleStore files are deliberately left untouched.
     */
    fun setGlobalPattern(pattern: ShiftPattern) {
        val editor = preferences.edit().putString(KEY_DEFAULT_PATTERN, pattern.id)
        preferences.all.keys
            .filter { it.startsWith("date_") || it.startsWith("month_") }
            .forEach(editor::remove)
        check(editor.commit()) { "Gagal menerapkan pola ke seluruh tanggal." }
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
        if (preferences.getBoolean(KEY_MIGRATED, false)) return
        val editor = preferences.edit().putString(KEY_DEFAULT_PATTERN, previouslyActive.id)
        (patternOne.keys + patternTwo.keys).distinct().sorted().forEach { date ->
            val selected = when {
                previouslyActive == ShiftPattern.ONE && patternOne.containsKey(date) -> ShiftPattern.ONE
                previouslyActive == ShiftPattern.TWO && patternTwo.containsKey(date) -> ShiftPattern.TWO
                patternOne.containsKey(date) -> ShiftPattern.ONE
                else -> ShiftPattern.TWO
            }
            editor.putString(dateKey(date), selected.id)
        }
        editor.putBoolean(KEY_MIGRATED, true)
        check(editor.commit()) { "Gagal memigrasikan pola jadwal lama." }
    }

    private fun dateKey(date: LocalDate) = "date_$date"
    private fun monthKey(month: YearMonth) = "month_$month"

    companion object {
        private const val KEY_DEFAULT_PATTERN = "default_pattern"
        private const val KEY_MIGRATED = "migrated_from_global_pattern_v1"
    }
}
