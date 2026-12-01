package com.rubansavari.healthsync.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/** Reads Galaxy Watch data (written by Samsung Health) from Health Connect. Read-only: nothing is ever written. */
class HealthRepo(private val context: Context) {

    val client: HealthConnectClient by lazy { HealthConnectClient.getOrCreate(context) }

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context, PROVIDER)

    suspend fun granted(): Set<String> = client.permissionController.getGrantedPermissions()

    private var changesToken: String? = null

    /**
     * Cheap check for new data since the last call, using Health Connect's changes API.
     * Returns true when something new arrived (or the token expired), so the caller can re-read.
     */
    suspend fun hasChanges(granted: Set<String>): Boolean {
        val types = RECORD_TYPES.filter { HealthPermission.getReadPermission(it) in granted }.toSet()
        if (types.isEmpty()) return false
        val start = changesToken
        if (start == null) {
            changesToken = client.getChangesToken(ChangesTokenRequest(recordTypes = types))
            return false
        }
        var token: String = start
        var any = false
        while (true) {
            val r = client.getChanges(token)
            if (r.changesTokenExpired) {
                changesToken = null
                return true
            }
            if (r.changes.isNotEmpty()) any = true
            token = r.nextChangesToken
            if (!r.hasMore) break
        }
        changesToken = token
        return any
    }

    private suspend fun <T : Record> read(
        type: KClass<T>,
        start: Instant,
        end: Instant,
        granted: Set<String>,
        newestFirst: Boolean = false,
        limit: Int = 20_000,
    ): List<T> {
        if (HealthPermission.getReadPermission(type) !in granted) return emptyList()
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = type,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    ascendingOrder = !newestFirst,
                    pageSize = minOf(1000, limit),
                    pageToken = token,
                )
            )
            out += response.records
            token = response.pageToken
        } while (token != null && out.size < limit)
        return out.take(limit)
    }

    suspend fun snapshot(granted: Set<String>): HealthSnapshot {
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val today = LocalDate.now(zone)
        val todayStart = today.atStartOfDay(zone).toInstant()
        val days30 = now.minus(30, ChronoUnit.DAYS)
        val sources = mutableSetOf<String>()

        // Heart rate: last 36 h of samples.
        val hrRecords = read(HeartRateRecord::class, now.minus(36, ChronoUnit.HOURS), now, granted)
        hrRecords.forEach { sources += it.metadata.dataOrigin.packageName }
        val samples = hrRecords.flatMap { r -> r.samples.map { HrPoint(it.time.toEpochMilli(), it.beatsPerMinute.toInt()) } }
            .sortedBy { it.t }
        val latest = samples.lastOrNull()
        // 5-minute averages for today's chart.
        val hrToday = samples.filter { it.t >= todayStart.toEpochMilli() }
            .groupBy { it.t / 300_000 }
            .map { (bucket, pts) -> HrPoint(bucket * 300_000, pts.map { it.bpm }.average().roundToInt()) }

        // Sleep: last 30 days.
        val sleeps = read(SleepSessionRecord::class, days30, now, granted).sortedBy { it.endTime }
        val lastSleepRec = sleeps.lastOrNull()
        val lastSleep = lastSleepRec?.let { s ->
            fun mins(vararg types: Int) = s.stages.filter { it.stage in types }
                .sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }.toInt()
            SleepInfo(
                start = s.startTime.toEpochMilli(),
                end = s.endTime.toEpochMilli(),
                deepMin = mins(SleepSessionRecord.STAGE_TYPE_DEEP),
                remMin = mins(SleepSessionRecord.STAGE_TYPE_REM),
                lightMin = mins(SleepSessionRecord.STAGE_TYPE_LIGHT, SleepSessionRecord.STAGE_TYPE_SLEEPING),
                awakeMin = mins(SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED),
            )
        }
        val sleepHours = sleeps.map { Duration.between(it.startTime, it.endTime).toMinutes() / 60.0 }
        val nights = sleeps.filterIndexed { i, _ -> sleepHours[i] >= 3 }
            .map { it.endTime.atZone(zone).toLocalDate() }.toSet().size
        val sleepAvg = sleepHours.filter { it >= 4 }.takeIf { it.isNotEmpty() }?.average()

        // Resting heart rate: Samsung's own value if it writes one, otherwise estimated from last night.
        val resting = read(RestingHeartRateRecord::class, days30, now, granted).sortedBy { it.time }
        var restingHr: Int? = null
        var restingBaseline: Double? = null
        var restingEstimated = false
        var restingMin: Int? = null
        var restingMax: Int? = null
        if (resting.isNotEmpty()) {
            val last = resting.last()
            if (Duration.between(last.time, now).toDays() <= 3) restingHr = last.beatsPerMinute.toInt()
            restingBaseline = resting.dropLast(1).takeLast(14).map { it.beatsPerMinute.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val recent = resting.takeLast(10).map { it.beatsPerMinute.toInt() }
            restingMin = recent.min(); restingMax = recent.max()
        } else if (lastSleepRec != null) {
            val night = samples.filter { it.t in lastSleepRec.startTime.toEpochMilli()..lastSleepRec.endTime.toEpochMilli() }
                .map { it.bpm }.sorted()
            if (night.size >= 5) {
                restingHr = night[night.size / 10]
                restingEstimated = true
            }
        }

        // HRV (RMSSD): daily averages over 30 days.
        val hrvDaily = read(HeartRateVariabilityRmssdRecord::class, days30, now, granted)
            .groupBy { it.time.atZone(zone).toLocalDate() }
            .toSortedMap()
            .map { (_, v) -> v.map { it.heartRateVariabilityMillis }.average() }
        val hrv = hrvDaily.lastOrNull()
        val hrvBaseline = hrvDaily.dropLast(1).takeLast(14).takeIf { it.isNotEmpty() }?.average()
        val hrvRecent = hrvDaily.takeLast(10)

        // Steps: today, and per day for 30 days (aggregated so overlapping sources aren't double counted).
        val canSteps = HealthPermission.getReadPermission(StepsRecord::class) in granted
        val stepsToday = if (canSteps) runCatching {
            client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(todayStart, now)))[StepsRecord.COUNT_TOTAL]
        }.getOrNull() ?: 0L else 0L
        val stepsDaily = if (canSteps) runCatching {
            client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(today.minusDays(29).atStartOfDay(), LocalDateTime.now(zone)),
                    timeRangeSlicer = Period.ofDays(1),
                )
            ).map { DayValue(it.startTime.toLocalDate().toString(), it.result[StepsRecord.COUNT_TOTAL] ?: 0L) }
        }.getOrDefault(emptyList()) else emptyList()

        // Blood oxygen.
        val spo2 = read(OxygenSaturationRecord::class, now.minus(36, ChronoUnit.HOURS), now, granted).sortedBy { it.time }
        val spo2Night = lastSleepRec?.let { s -> spo2.filter { it.time >= s.startTime && it.time <= s.endTime } }.orEmpty()

        // Body measurements: newest value from the last two years.
        val longAgo = now.minus(730, ChronoUnit.DAYS)
        val weight = read(WeightRecord::class, longAgo, now, granted, newestFirst = true, limit = 1).firstOrNull()
        val height = read(HeightRecord::class, longAgo, now, granted, newestFirst = true, limit = 1).firstOrNull()
        val fat = read(BodyFatRecord::class, longAgo, now, granted, newestFirst = true, limit = 1).firstOrNull()

        // Calories today.
        val active = if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in granted) runCatching {
            client.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), TimeRangeFilter.between(todayStart, now)))[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
        }.getOrNull() else null
        val total = if (HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) in granted) runCatching {
            client.aggregate(AggregateRequest(setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL), TimeRangeFilter.between(todayStart, now)))[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories
        }.getOrNull() else null

        // Workouts: last 14 days.
        val workouts = read(ExerciseSessionRecord::class, now.minus(14, ChronoUnit.DAYS), now, granted)
            .sortedByDescending { it.startTime }
            .take(10)
            .map { Workout(it.title ?: exerciseName(it.exerciseType), it.startTime.toEpochMilli(), Duration.between(it.startTime, it.endTime).toMinutes().toInt()) }

        return HealthSnapshot(
            syncedAt = now.toEpochMilli(),
            latestHr = latest?.bpm,
            latestHrAt = latest?.t,
            hrToday = hrToday,
            restingHr = restingHr,
            restingHrBaseline = restingBaseline,
            restingEstimated = restingEstimated,
            restingMin = restingMin,
            restingMax = restingMax,
            hrv = hrv,
            hrvBaseline = hrvBaseline,
            hrvMin = hrvRecent.minOrNull(),
            hrvMax = hrvRecent.maxOrNull(),
            stepsToday = stepsToday,
            stepsDaily = stepsDaily,
            lastSleep = lastSleep,
            sleepNights30 = nights,
            sleepAvg30 = sleepAvg,
            spo2 = spo2.lastOrNull()?.percentage?.value,
            spo2NightMin = spo2Night.minOfOrNull { it.percentage.value },
            weightKg = weight?.weight?.inKilograms,
            heightM = height?.height?.inMeters,
            bodyFatPct = fat?.percentage?.value,
            activeKcalToday = active,
            totalKcalToday = total,
            workouts = workouts,
            sources = sources.toList(),
        )
    }

    companion object {
        /** Health Connect app package on Android 13 and older (built into the system from Android 14). */
        const val PROVIDER = "com.google.android.apps.healthdata"
        const val SAMSUNG_HEALTH = "com.sec.android.app.shealth"
        const val PERMISSION_BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
        const val PERMISSION_HISTORY = "android.permission.health.READ_HEALTH_DATA_HISTORY"

        val RECORD_TYPES: Set<KClass<out Record>> = setOf(
            HeartRateRecord::class,
            RestingHeartRateRecord::class,
            HeartRateVariabilityRmssdRecord::class,
            StepsRecord::class,
            SleepSessionRecord::class,
            WeightRecord::class,
            HeightRecord::class,
            BodyFatRecord::class,
            OxygenSaturationRecord::class,
            ExerciseSessionRecord::class,
            ActiveCaloriesBurnedRecord::class,
            TotalCaloriesBurnedRecord::class,
        )
        val READ_PERMISSIONS: Set<String> = RECORD_TYPES.map { HealthPermission.getReadPermission(it) }.toSet()
        val ALL_PERMISSIONS: Set<String> = READ_PERMISSIONS + PERMISSION_BACKGROUND + PERMISSION_HISTORY

        fun exerciseName(type: Int): String = when (type) {
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Run"
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Treadmill run"
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Cycling"
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Indoor cycling"
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hike"
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Strength training"
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Weightlifting"
            ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> "Calisthenics"
            ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
            ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING -> "Stretching"
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "Swim"
            else -> "Workout"
        }
    }
}
