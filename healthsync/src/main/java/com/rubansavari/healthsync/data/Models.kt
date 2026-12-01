package com.rubansavari.healthsync.data

import kotlinx.serialization.Serializable

@Serializable
data class HrPoint(val t: Long, val bpm: Int)

@Serializable
data class DayValue(val day: String, val value: Long)

@Serializable
data class Workout(val name: String, val start: Long, val minutes: Int)

@Serializable
data class SleepInfo(
    val start: Long,
    val end: Long,
    val deepMin: Int = 0,
    val remMin: Int = 0,
    val lightMin: Int = 0,
    val awakeMin: Int = 0,
) {
    val hours: Double get() = (end - start) / 3_600_000.0
}

/** Everything the app shows, read from Health Connect in one pass and cached between launches. */
@Serializable
data class HealthSnapshot(
    val syncedAt: Long,
    val latestHr: Int? = null,
    val latestHrAt: Long? = null,
    val hrToday: List<HrPoint> = emptyList(),
    val restingHr: Int? = null,
    val restingHrBaseline: Double? = null,
    val restingEstimated: Boolean = false,
    val restingMin: Int? = null,
    val restingMax: Int? = null,
    val hrv: Double? = null,
    val hrvBaseline: Double? = null,
    val hrvMin: Double? = null,
    val hrvMax: Double? = null,
    val stepsToday: Long = 0,
    val stepsDaily: List<DayValue> = emptyList(),
    val lastSleep: SleepInfo? = null,
    val sleepNights30: Int = 0,
    val sleepAvg30: Double? = null,
    val spo2: Double? = null,
    val spo2NightMin: Double? = null,
    val weightKg: Double? = null,
    val heightM: Double? = null,
    val bodyFatPct: Double? = null,
    val activeKcalToday: Double? = null,
    val totalKcalToday: Double? = null,
    val workouts: List<Workout> = emptyList(),
    val sources: List<String> = emptyList(),
) {
    val steps30Avg: Long?
        get() = stepsDaily.filter { it.value > 0 }.takeIf { it.isNotEmpty() }?.map { it.value }?.average()?.toLong()
}

data class Settings(
    val age: Int = 30,
    val stepGoal: Int = 10_000,
    val alerts: Boolean = true,
    val autoSync: Boolean = true,
) {
    val maxHr: Int get() = 220 - age
}
