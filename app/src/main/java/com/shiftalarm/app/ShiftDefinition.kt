package com.shiftalarm.app

import java.time.LocalTime

enum class ShiftPattern(val id: String, val title: String) {
    ONE("1", "Pola 1"),
    TWO("2", "Pola 2");

    companion object {
        fun fromId(value: String?): ShiftPattern =
            entries.firstOrNull { it.id == value } ?: ONE
    }
}

data class ShiftDefinition(
    val code: String,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val endDayOffset: Int = 0
)

object ShiftDefinitions {
    val all: List<ShiftDefinition> get() = all(ShiftPattern.ONE)

    fun all(pattern: ShiftPattern): List<ShiftDefinition> = when (pattern) {
        ShiftPattern.ONE -> listOf(
            ShiftDefinition("SF", LocalTime.of(12, 0), LocalTime.of(20, 30)),
            ShiftDefinition("SO", LocalTime.of(12, 0), LocalTime.of(20, 30)),
            ShiftDefinition("PF", LocalTime.of(6, 0), LocalTime.of(14, 30)),
            ShiftDefinition("PO", LocalTime.of(6, 0), LocalTime.of(14, 30)),
            ShiftDefinition("MF", LocalTime.of(17, 0), LocalTime.of(8, 30), 1),
            ShiftDefinition("MO", LocalTime.of(17, 0), LocalTime.of(8, 30), 1),
            ShiftDefinition("R", LocalTime.of(6, 30), LocalTime.of(16, 0))
        )
        ShiftPattern.TWO -> listOf(
            ShiftDefinition("PSF", LocalTime.of(6, 0), LocalTime.of(19, 30)),
            ShiftDefinition("PSO", LocalTime.of(6, 0), LocalTime.of(19, 30)),
            ShiftDefinition("MF1", LocalTime.of(17, 30), LocalTime.MIDNIGHT, 1),
            ShiftDefinition("MO1", LocalTime.of(17, 30), LocalTime.MIDNIGHT, 1),
            ShiftDefinition("MF2", LocalTime.MIDNIGHT, LocalTime.of(8, 0)),
            ShiftDefinition("MO2", LocalTime.MIDNIGHT, LocalTime.of(8, 0)),
            ShiftDefinition("R", LocalTime.of(6, 30), LocalTime.of(16, 0))
        )
    }

    fun find(code: String, pattern: ShiftPattern = ShiftPattern.ONE): ShiftDefinition? =
        all(pattern).find { it.code.equals(code.trim(), ignoreCase = true) }
}
