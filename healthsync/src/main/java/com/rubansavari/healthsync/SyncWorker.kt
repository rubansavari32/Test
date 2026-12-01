package com.rubansavari.healthsync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rubansavari.healthsync.data.HealthRepo
import com.rubansavari.healthsync.data.HealthSnapshot
import com.rubansavari.healthsync.data.Store
import com.rubansavari.healthsync.data.readiness
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Background auto-sync: re-reads Health Connect every 15 minutes and raises alerts when something looks off. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repo = HealthRepo(applicationContext)
        if (repo.sdkStatus() != HealthConnectClient.SDK_AVAILABLE) return Result.success()
        return try {
            val granted = repo.granted()
            // Without the background permission Health Connect refuses reads while the app is closed.
            if (HealthRepo.PERMISSION_BACKGROUND !in granted) return Result.success()
            val store = Store(applicationContext)
            val snapshot = repo.snapshot(granted)
            store.save(snapshot)
            if (store.settings().alerts) Alerts.check(applicationContext, snapshot, store)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val NAME = "gw7-auto-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}

object Alerts {
    private const val CHANNEL = "health_alerts"

    fun check(context: Context, s: HealthSnapshot, store: Store) {
        val day = LocalDate.now().toString()
        val r = readiness(s)
        if (r.score != null && r.score < 50 && store.firstTimeToday("readiness", day)) {
            notify(context, 1, "Low recovery today (${r.score}/100)", r.advice)
        }
        val rhr = s.restingHr
        val base = s.restingHrBaseline
        if (rhr != null && base != null && rhr - base >= 8 && store.firstTimeToday("rhr", day)) {
            notify(context, 2, "Resting heart rate is up", "$rhr bpm vs your usual ${base.toInt()} bpm. This can mean stress, poor sleep or getting ill. Take it easy today.")
        }
        val sleep = s.lastSleep
        if (sleep != null && sleep.hours < 5 && System.currentTimeMillis() - sleep.end < 12 * 3_600_000L && store.firstTimeToday("sleep", day)) {
            notify(context, 3, "Short sleep last night", "Only %.1f h. Keep today's workout light and aim for bed before midnight.".format(sleep.hours))
        }
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Health alerts", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }
}
