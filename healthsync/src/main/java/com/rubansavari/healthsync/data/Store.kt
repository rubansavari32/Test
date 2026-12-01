package com.rubansavari.healthsync.data

import android.content.Context
import kotlinx.serialization.json.Json

/** Keeps the latest snapshot and the user's settings on the device only. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("healthsync", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): HealthSnapshot? =
        prefs.getString(KEY_SNAPSHOT, null)?.let { runCatching { json.decodeFromString(HealthSnapshot.serializer(), it) }.getOrNull() }

    fun save(snapshot: HealthSnapshot) {
        prefs.edit().putString(KEY_SNAPSHOT, json.encodeToString(HealthSnapshot.serializer(), snapshot)).apply()
    }

    fun settings() = Settings(
        age = prefs.getInt("age", 30),
        stepGoal = prefs.getInt("stepGoal", 10_000),
        alerts = prefs.getBoolean("alerts", true),
        autoSync = prefs.getBoolean("autoSync", true),
    )

    fun saveSettings(s: Settings) {
        prefs.edit()
            .putInt("age", s.age)
            .putInt("stepGoal", s.stepGoal)
            .putBoolean("alerts", s.alerts)
            .putBoolean("autoSync", s.autoSync)
            .apply()
    }

    /** Returns true the first time it is called for [key] on a given day, so each alert fires at most once a day. */
    fun firstTimeToday(key: String, day: String): Boolean {
        val k = "alert_$key"
        if (prefs.getString(k, null) == day) return false
        prefs.edit().putString(k, day).apply()
        return true
    }

    private companion object {
        const val KEY_SNAPSHOT = "snapshot"
    }
}
