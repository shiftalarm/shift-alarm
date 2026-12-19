package com.shiftalarm.app

import android.content.Context
import java.time.LocalDate

/**
 * Pola 1 retains the original preference file and date keys from v1.2.3.
 * Pola 2 has its own preference file and cannot overwrite Pola 1.
 */
class ShiftScheduleStore(context: Context, val pattern: ShiftPattern = ShiftPattern.ONE) {
    private val preferences = context.getSharedPreferences(
        if (pattern == ShiftPattern.ONE) "shift_schedule" else "shift_schedule_pattern_2",
        Context.MODE_PRIVATE
    )

    fun setShift(date: LocalDate, code: String) {
        require(ShiftDefinitions.find(code, pattern) != null) {
            "Kode shift tidak dikenal untuk " + pattern.title + ": " + code
        }
        preferences.edit().putString(date.toString(), code.uppercase()).commit()
    }

    fun getShift(date: LocalDate): String? = preferences.getString(date.toString(), null)

    fun removeShift(date: LocalDate) {
        preferences.edit().remove(date.toString()).commit()
    }

    fun getAllShifts(): Map<LocalDate, String> =
        preferences.all.mapNotNull { (key, value) ->
            val date = runCatching { LocalDate.parse(key) }.getOrNull()
            val code = value as? String
            if (date != null && code != null && ShiftDefinitions.find(code, pattern) != null) date to code else null
        }.toMap()

    fun clearAll() { preferences.edit().clear().apply() }
}
