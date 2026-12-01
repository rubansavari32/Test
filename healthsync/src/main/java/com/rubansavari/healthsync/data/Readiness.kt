package com.rubansavari.healthsync.data

import kotlin.math.roundToInt

/** 2 = ready to train hard, 1 = moderate, 0 = recovery day. */
data class Readiness(
    val score: Int?,
    val level: Int,
    val label: String,
    val advice: String,
    val parts: List<Pair<String, Int>>,
)

private fun clamp(v: Double) = v.coerceIn(0.0, 100.0).roundToInt()

/**
 * A simple recovery score from what the watch measured: overnight HRV and resting heart rate
 * compared with your own recent baseline, plus last night's sleep. Not a medical measure.
 */
fun readiness(s: HealthSnapshot): Readiness {
    val parts = mutableListOf<Pair<String, Int>>()
    if (s.hrv != null && s.hrvBaseline != null && s.hrvBaseline > 0) {
        parts += "HRV" to clamp(60 + (s.hrv / s.hrvBaseline - 1) * 150)
    }
    if (s.restingHr != null && s.restingHrBaseline != null) {
        parts += "Resting HR" to clamp(75 - (s.restingHr - s.restingHrBaseline) * 8)
    }
    val sleep = s.lastSleep?.takeIf { System.currentTimeMillis() - it.end < 20 * 3_600_000L }
    if (sleep != null) parts += "Sleep" to clamp(sleep.hours / 8.0 * 100)

    if (parts.isEmpty()) {
        return Readiness(null, 1, "Not enough data yet", "Wear your watch overnight so it can measure sleep and HRV. Until then, train at a moderate effort.", parts)
    }
    val score = parts.map { it.second }.average().roundToInt()
    return when {
        score >= 75 -> Readiness(score, 2, "Ready to train", "Your body has recovered well. Go for the full session.", parts)
        score >= 55 -> Readiness(score, 1, "Train moderately", "Recovery is OK. Do the session at a comfortable effort and skip the last round if you feel flat.", parts)
        else -> Readiness(score, 0, "Recovery day", "Your body is still recovering. Swap strength for an easy walk, stretching and an early night.", parts)
    }
}

data class PlanItem(val name: String, val detail: String)
data class Plan(val title: String, val minutes: Int, val items: List<PlanItem>)

fun todaysPlan(r: Readiness, maxHr: Int): Plan {
    val z2Low = (maxHr * 0.6).roundToInt()
    val z2High = (maxHr * 0.7).roundToInt()
    val warmup = PlanItem("Warm-up · 5 min", "March in place, arm circles, slow squats, leg swings")
    val circuit = listOf(
        PlanItem("Squats", "12 reps, 3 sec down"),
        PlanItem("Push-ups", "6–10 reps (hands on a bench to make them easier)"),
        PlanItem("Reverse lunges", "8 per leg"),
        PlanItem("Pike push-ups", "6–8 reps"),
        PlanItem("Glute bridges", "15 reps, 2 sec hold"),
        PlanItem("Backpack rows", "10 reps"),
        PlanItem("Plank", "30 sec"),
    )
    val cooldown = PlanItem("Cool-down · 5 min", "Quad, hamstring, chest stretches + slow breathing (4 sec in, 6 sec out)")
    return when (r.level) {
        2 -> Plan("Full-body strength · 3 rounds", 40,
            listOf(warmup) + circuit + PlanItem("Zone 2 walk · 10 min", "$z2Low–$z2High bpm") + cooldown)
        1 -> Plan("Full-body strength · 2 rounds", 30,
            listOf(warmup) + circuit + PlanItem("Easy walk · 10 min", "Keep it under $z2High bpm") + cooldown)
        else -> Plan("Active recovery", 30, listOf(
            PlanItem("Easy walk · 20 min", "Conversational pace, under $z2Low bpm"),
            PlanItem("Mobility · 5 min", "Hip circles, cat-cow, thoracic rotations"),
            PlanItem("Breathing · 5 min", "4 sec in, 6 sec out to bring stress down"),
        ))
    }
}
