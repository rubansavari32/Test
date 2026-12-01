package com.rubansavari.healthsync

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rubansavari.healthsync.data.HealthRepo
import com.rubansavari.healthsync.data.HealthSnapshot
import com.rubansavari.healthsync.data.Settings
import com.rubansavari.healthsync.data.Store
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant

data class UiState(
    val sdkStatus: Int? = null,
    val granted: Set<String> = emptySet(),
    val snapshot: HealthSnapshot? = null,
    val settings: Settings = Settings(),
    val loading: Boolean = false,
    val error: String? = null,
    val live: Boolean = false,
) {
    val hasAnyRead: Boolean get() = granted.any { it in HealthRepo.READ_PERMISSIONS }
    val hasBackground: Boolean get() = HealthRepo.PERMISSION_BACKGROUND in granted
    val missing: Int get() = HealthRepo.READ_PERMISSIONS.count { it !in granted }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = HealthRepo(app)
    private val store = Store(app)

    var ui by mutableStateOf(UiState(snapshot = store.load(), settings = store.settings()))
        private set

    private var liveJob: Job? = null

    fun checkStatus() {
        viewModelScope.launch {
            val status = repo.sdkStatus()
            val granted = if (status == HealthConnectClient.SDK_AVAILABLE) runCatching { repo.granted() }.getOrDefault(emptySet()) else emptySet()
            ui = ui.copy(sdkStatus = status, granted = granted)
            if (ui.hasAnyRead) refresh()
        }
    }

    fun onPermissionsResult(granted: Set<String>) {
        checkStatus()
        if (HealthRepo.PERMISSION_BACKGROUND in granted && ui.settings.autoSync) SyncWorker.schedule(getApplication())
    }

    fun refresh() {
        if (ui.loading || !ui.hasAnyRead) return
        viewModelScope.launch {
            ui = ui.copy(loading = true, error = null)
            try {
                val snap = repo.snapshot(ui.granted)
                store.save(snap)
                ui = ui.copy(snapshot = snap, loading = false)
            } catch (e: Exception) {
                ui = ui.copy(loading = false, error = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /**
     * While the app is on screen: check Health Connect for new data every 30 s and re-read when
     * something arrives, plus a full re-read every 5 min.
     */
    fun startLive() {
        if (liveJob?.isActive == true) return
        liveJob = viewModelScope.launch {
            ui = ui.copy(live = true)
            var ticks = 0
            while (isActive) {
                delay(30_000)
                ticks++
                if (!ui.hasAnyRead) continue
                val changed = runCatching { repo.hasChanges(ui.granted) }.getOrDefault(false)
                if (changed || ticks % 10 == 0) refresh()
            }
        }
    }

    fun stopLive() {
        liveJob?.cancel()
        liveJob = null
        ui = ui.copy(live = false)
    }

    fun saveSettings(s: Settings) {
        store.saveSettings(s)
        ui = ui.copy(settings = s)
        if (s.autoSync && ui.hasBackground) SyncWorker.schedule(getApplication()) else SyncWorker.cancel(getApplication())
    }

    /** JSON in the format the workout web page's Import button understands. */
    fun exportJson(): String {
        val s = ui.snapshot ?: return "{}"
        val o = JSONObject()
        o.put("gw7sync", 1)
        val restLo = s.restingMin ?: s.restingHr
        val restHi = s.restingMax ?: s.restingHr
        if (restLo != null) o.put("rhrMin", restLo)
        if (restHi != null) o.put("rhrMax", restHi)
        s.hrvMin?.let { o.put("hrvMin", it.toInt()) }
        s.hrvMax?.let { o.put("hrvMax", it.toInt()) }
        s.steps30Avg?.let { o.put("steps", it); o.put("stepsLbl", "30 days"); o.put("stepsPrev", 0) }
        s.weightKg?.let { o.put("weight", Math.round(it * 10) / 10.0) }
        s.heightM?.let { o.put("height", Math.round(it * 100)) }
        s.bodyFatPct?.let { o.put("fat", Math.round(it * 10) / 10.0) }
        s.sleepAvg30?.let { o.put("sleep", Math.round(it * 10) / 10.0) }
        o.put("nights", s.sleepNights30)
        o.put("age", ui.settings.age)
        o.put("asOf", Instant.ofEpochMilli(s.syncedAt).toString())
        o.put("src", "GW7 Health Sync app")
        return o.toString(2)
    }
}
