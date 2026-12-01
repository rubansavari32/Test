package com.rubansavari.healthsync.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import com.rubansavari.healthsync.MainViewModel
import com.rubansavari.healthsync.UiState
import com.rubansavari.healthsync.data.HealthSnapshot
import com.rubansavari.healthsync.data.Readiness
import com.rubansavari.healthsync.data.Settings
import com.rubansavari.healthsync.data.readiness
import com.rubansavari.healthsync.data.todaysPlan
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    vm: MainViewModel,
    onConnect: () -> Unit,
    onInstallHealthConnect: () -> Unit,
    onOpenHealthConnect: () -> Unit,
    onOpenSamsungHealth: () -> Unit,
    onExport: () -> Unit,
) {
    val ui = vm.ui
    var showSettings by remember { mutableStateOf(false) }
    // Ticks every 30 s so "x min ago" labels stay current.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        PullToRefreshBox(
            isRefreshing = ui.loading,
            onRefresh = { vm.refresh() },
            modifier = Modifier.fillMaxSize().systemBarsPadding(),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item { Header(ui, now, onSettings = { showSettings = true }) }
                item { SetupSection(ui, onConnect, onInstallHealthConnect, onOpenHealthConnect, onOpenSamsungHealth) }
                ui.error?.let { err -> item { InfoCard("⚠️ Couldn't read Health Connect", err, Warn) } }
                val s = ui.snapshot
                if (s != null) {
                    val r = readiness(s)
                    item { ReadinessCard(r) }
                    item { HeartCard(s, ui.settings, now) }
                    item { StatGrid(s, ui.settings) }
                    item { StepsCard(s, ui.settings) }
                    item { SleepCard(s) }
                    item { PlanCard(r, ui.settings) }
                    if (s.workouts.isNotEmpty()) item { WorkoutsCard(s) }
                    item { ExportCard(onExport) }
                    if (s.sources.isNotEmpty()) {
                        item { Text("Data from: " + s.sources.joinToString { sourceName(it) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                item {
                    Text(
                        "Not medical advice. Stop exercising if you feel chest pain, dizziness or sharp pain.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
                    )
                }
            }
        }
    }
    if (showSettings) SettingsDialog(ui.settings, onDismiss = { showSettings = false }, onSave = { vm.saveSettings(it); showSettings = false })
}

/* ---------------- building blocks ---------------- */

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
    ) { Column(Modifier.padding(18.dp)) { content() } }
}

@Composable
private fun CardTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
}

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun InfoCard(title: String, body: String, accent: Color, content: @Composable () -> Unit = {}) {
    Card {
        Text(title, fontWeight = FontWeight.Bold, color = accent)
        Spacer(Modifier.height(4.dp))
        Muted(body)
        content()
    }
}

private fun ago(t: Long?, now: Long): String {
    if (t == null) return "—"
    val m = ((now - t) / 60_000).coerceAtLeast(0)
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 48 * 60 -> "${m / 60} h ago"
        else -> "${m / 1440} days ago"
    }
}

private fun sourceName(pkg: String) = when (pkg) {
    "com.sec.android.app.shealth" -> "Samsung Health"
    "com.google.android.apps.fitness" -> "Google Fit"
    else -> pkg
}

/* ---------------- header + setup ---------------- */

@Composable
private fun Header(ui: UiState, now: Long, onSettings: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "live")
    val alpha by pulse.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(Coral, Pink, Purple)))
            .padding(20.dp)
    ) {
        Column {
            Text(
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")).uppercase(),
                color = Color.White.copy(alpha = .85f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
            )
            Text("GW7 Health Sync", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ui.live && ui.hasAnyRead) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White.copy(alpha = alpha)))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    when {
                        ui.loading -> "Syncing…"
                        ui.snapshot != null -> "Synced ${ago(ui.snapshot.syncedAt, now)}" + if (ui.hasBackground && ui.settings.autoSync) " · auto-sync on" else ""
                        else -> "Not synced yet"
                    },
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
        TextButton(onClick = onSettings, modifier = Modifier.align(Alignment.TopEnd)) { Text("⚙️", fontSize = 20.sp) }
    }
}

@Composable
private fun SetupSection(
    ui: UiState,
    onConnect: () -> Unit,
    onInstall: () -> Unit,
    onOpenHc: () -> Unit,
    onOpenSamsung: () -> Unit,
) {
    when (ui.sdkStatus) {
        null -> {}
        HealthConnectClient.SDK_UNAVAILABLE ->
            InfoCard("Health Connect isn't supported", "This phone can't run Health Connect, so the app can't read your watch data.", Warn)
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
            InfoCard("Install Health Connect", "Health Connect is the Android service Samsung Health shares your watch data through. Install or update it to continue.", Blue) {
                Spacer(Modifier.height(12.dp)); Button(onClick = onInstall) { Text("Get Health Connect") }
            }
        else -> {
            if (!ui.hasAnyRead) {
                InfoCard("Connect your watch data", "Two quick steps:\n1. In Samsung Health → ⋮ → Settings → Health Connect, allow Samsung Health to share all data.\n2. Tap Connect and allow this app to read it.", Coral) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onConnect) { Text("Connect") }
                        OutlinedButton(onClick = onOpenSamsung) { Text("Open Samsung Health") }
                    }
                }
            } else if (ui.missing > 0 || !ui.hasBackground) {
                InfoCard(
                    "Allow more access",
                    buildString {
                        if (ui.missing > 0) append("${ui.missing} data types aren't allowed yet, so some cards will be empty. ")
                        if (!ui.hasBackground) append("Allow \"access data in the background\" to turn on auto-sync and alerts while the app is closed.")
                    },
                    Warn,
                ) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onConnect) { Text("Allow") }
                        OutlinedButton(onClick = onOpenHc) { Text("Health Connect settings") }
                    }
                }
            } else if (ui.snapshot != null && ui.snapshot.latestHr == null && ui.snapshot.stepsToday == 0L) {
                InfoCard("No watch data yet", "Health Connect is connected but empty. Check that Samsung Health is sharing to Health Connect (Samsung Health → ⋮ → Settings → Health Connect).", Blue) {
                    Spacer(Modifier.height(12.dp)); OutlinedButton(onClick = onOpenSamsung) { Text("Open Samsung Health") }
                }
            }
        }
    }
}

/* ---------------- readiness ---------------- */

@Composable
private fun ReadinessCard(r: Readiness) {
    val color = when (r.level) { 2 -> Good; 1 -> Warn; else -> Pink }
    val target = (r.score ?: 0) / 100f
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val sweep by animateFloatAsState(if (started) target else 0f, tween(1400, easing = FastOutSlowInEasing), label = "ring")
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    val inset = 7.dp.toPx()
                    val sz = Size(size.width - inset * 2, size.height - inset * 2)
                    drawArc(track, -90f, 360f, false, Offset(inset, inset), sz, style = stroke)
                    drawArc(color, -90f, 360f * sweep, false, Offset(inset, inset), sz, style = stroke)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(r.score?.let { (it * sweep / target.coerceAtLeast(.01f)).roundToInt().coerceAtMost(it).toString() } ?: "—", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("readiness", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(r.label, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = color)
                Spacer(Modifier.height(4.dp))
                Muted(r.advice)
            }
        }
        if (r.parts.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            r.parts.forEach { (name, v) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(name, fontSize = 13.sp, modifier = Modifier.width(90.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Bar(v / 100f, if (v >= 70) Good else if (v >= 50) Warn else Pink, Modifier.weight(1f))
                    Text("$v", fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp).padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val f by animateFloatAsState(if (started) fraction.coerceIn(0f, 1f) else 0f, tween(1200), label = "bar")
    Box(modifier.height(8.dp).clip(RoundedCornerShape(99.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Box(Modifier.fillMaxWidth(f).height(8.dp).clip(RoundedCornerShape(99.dp)).background(color))
    }
}

/* ---------------- heart ---------------- */

private fun zone(bpm: Int, max: Int): Pair<String, Color> {
    val p = bpm.toDouble() / max
    return when {
        p < .6 -> "Zone 1 · light" to Color(0xFF8E9AB0)
        p < .7 -> "Zone 2 · fat-burn" to Blue
        p < .8 -> "Zone 3 · aerobic" to Good
        p < .9 -> "Zone 4 · hard" to Warn
        else -> "Zone 5 · max" to Pink
    }
}

@Composable
private fun HeartCard(s: HealthSnapshot, settings: Settings, now: Long) {
    val bpm = s.latestHr
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            key(bpm) {
                val beat = rememberInfiniteTransition(label = "beat")
                val period = if (bpm != null && bpm > 0) (60_000 / bpm).coerceIn(250, 2000) else 1000
                val sc by beat.animateFloat(
                    initialValue = 1f, targetValue = 1f,
                    animationSpec = infiniteRepeatable(keyframes {
                        durationMillis = period
                        1f at 0
                        1.18f at (period * 0.12f).toInt()
                        0.96f at (period * 0.24f).toInt()
                        1.06f at (period * 0.36f).toInt()
                        1f at (period * 0.6f).toInt()
                    }),
                    label = "scale",
                )
                Text("❤️", fontSize = 46.sp, modifier = Modifier.scale(if (bpm != null) sc else 1f))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(bpm?.toString() ?: "--", fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 44.sp)
                    Text(" bpm", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                }
                if (bpm != null) {
                    val (z, c) = zone(bpm, settings.maxHr)
                    Text(z, color = c, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Muted("Latest heart rate · ${ago(s.latestHrAt, now)}")
            }
        }
        if (s.hrToday.size >= 2) {
            Spacer(Modifier.height(14.dp))
            Sparkline(s.hrToday.map { it.bpm }, settings.maxHr)
            val vals = s.hrToday.map { it.bpm }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Muted("Today  min ${vals.min()}")
                Muted("avg ${vals.average().roundToInt()}")
                Muted("max ${vals.max()}")
            }
        }
    }
}

@Composable
private fun Sparkline(values: List<Int>, maxHr: Int) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(values) { started = true }
    val reveal by animateFloatAsState(if (started) 1f else 0f, tween(1500), label = "reveal")
    val band = Blue.copy(alpha = .12f)
    Canvas(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        val lo = (values.min() - 10).coerceAtMost((maxHr * .55).toInt())
        val hi = (values.max() + 10).coerceAtLeast((maxHr * .75).toInt())
        fun y(v: Double) = size.height - 6.dp.toPx() - ((v - lo) / (hi - lo)).toFloat() * (size.height - 12.dp.toPx())
        // Zone 2 band.
        val top = y(maxHr * .7); val bottom = y(maxHr * .6)
        drawRect(band, Offset(0f, top), Size(size.width, bottom - top))
        val n = values.size
        val count = (n * reveal).toInt().coerceAtLeast(2).coerceAtMost(n)
        val path = Path()
        for (i in 0 until count) {
            val x = i / (n - 1f) * size.width
            val yy = y(values[i].toDouble())
            if (i == 0) path.moveTo(x, yy) else path.lineTo(x, yy)
        }
        drawPath(path, Pink, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val lx = (count - 1) / (n - 1f) * size.width
        drawCircle(Pink, 4.dp.toPx(), Offset(lx, y(values[count - 1].toDouble())))
    }
}

/* ---------------- stats ---------------- */

@Composable
private fun StatGrid(s: HealthSnapshot, settings: Settings) {
    val tiles = buildList {
        add(Triple("Resting HR", s.restingHr?.let { "$it bpm" } ?: "—",
            when {
                s.restingHr == null -> "No data" to Color.Gray
                s.restingEstimated -> "Estimated from sleep" to Blue
                s.restingHrBaseline != null && s.restingHr - s.restingHrBaseline >= 6 -> "Above usual (${s.restingHrBaseline.roundToInt()})" to Warn
                else -> "Normal for you" to Good
            }))
        add(Triple("HRV", s.hrv?.let { "${it.roundToInt()} ms" } ?: "—",
            when {
                s.hrv == null -> "No data" to Color.Gray
                s.hrvBaseline != null && s.hrv < s.hrvBaseline * .85 -> "Below usual (${s.hrvBaseline.roundToInt()})" to Warn
                else -> "Healthy" to Good
            }))
        add(Triple("Blood oxygen", s.spo2?.let { "${it.roundToInt()}%" } ?: "—",
            when {
                s.spo2 == null -> "No data" to Color.Gray
                (s.spo2NightMin ?: 100.0) < 88 -> "Dipped to ${s.spo2NightMin!!.roundToInt()}% overnight" to Warn
                else -> "Normal" to Good
            }))
        val kcal = s.activeKcalToday ?: s.totalKcalToday
        add(Triple(if (s.activeKcalToday != null) "Active calories" else "Calories", kcal?.let { "${it.roundToInt()} kcal" } ?: "—", "Today" to Blue))
        add(Triple("Weight", s.weightKg?.let { "%.1f kg".format(it) } ?: "—",
            s.heightM?.let { h -> s.weightKg?.let { w -> val bmi = w / (h * h); "BMI %.1f".format(bmi) to (if (bmi in 18.5..25.0) Good else Warn) } } ?: ("" to Color.Gray)))
        add(Triple("Body fat", s.bodyFatPct?.let { "%.1f%%".format(it) } ?: "—", if (s.bodyFatPct == null) "No data" to Color.Gray else "Latest scan" to Blue))
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, value, tag) ->
                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.padding(14.dp)) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            if (tag.first.isNotEmpty()) Text(tag.first, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = tag.second)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepsCard(s: HealthSnapshot, settings: Settings) {
    val last7 = s.stepsDaily.takeLast(7)
    Card {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("%,d".format(s.stepsToday), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
            Text("  / %,d steps".format(settings.stepGoal), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Bar(s.stepsToday / settings.stepGoal.toFloat(), if (s.stepsToday >= settings.stepGoal) Good else Coral)
        s.steps30Avg?.let { Muted("30-day average: %,d a day".format(it), Modifier.padding(top = 6.dp)) }
        if (last7.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            val maxV = maxOf(settings.stepGoal.toLong(), last7.maxOf { it.value })
            var started by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { started = true }
            val grow by animateFloatAsState(if (started) 1f else 0f, tween(1100), label = "grow")
            Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                last7.forEach { d ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val frac = (d.value.toFloat() / maxV) * grow
                        Box(
                            Modifier.fillMaxWidth().height((86 * frac).dp.coerceAtLeast(3.dp))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(if (d.value >= settings.stepGoal) Good else Coral.copy(alpha = .75f))
                        )
                        val day = runCatching { LocalDate.parse(d.day).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }.getOrDefault("")
                        Text(day, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepCard(s: HealthSnapshot) {
    val sl = s.lastSleep
    Card {
        CardTitle("🌙 Sleep")
        if (sl == null) {
            Muted("No sleep recorded in the last 30 days. Wear your watch to bed so it can track sleep and recovery.")
            return@Card
        }
        val fmt = DateTimeFormatter.ofPattern("EEE HH:mm")
        val zone = ZoneId.systemDefault()
        Row(verticalAlignment = Alignment.Bottom) {
            Text("%.1f".format(sl.hours), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
            Text(" h", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
            Spacer(Modifier.width(10.dp))
            Muted(Instant.ofEpochMilli(sl.start).atZone(zone).format(fmt) + " → " + Instant.ofEpochMilli(sl.end).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")), Modifier.padding(bottom = 8.dp))
        }
        val stages = listOf(
            Triple("Deep", sl.deepMin, Purple), Triple("REM", sl.remMin, Blue),
            Triple("Light", sl.lightMin, Color(0xFF8FD3FF)), Triple("Awake", sl.awakeMin, Warn),
        ).filter { it.second > 0 }
        if (stages.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(99.dp))) {
                stages.forEach { (_, m, c) -> Box(Modifier.weight(m.toFloat()).fillMaxSize().background(c)) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                stages.forEach { (n, m, c) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(4.dp))
                        Text("$n ${m / 60}h${"%02d".format(m % 60)}", fontSize = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val avg = s.sleepAvg30?.let { "average %.1f h on full nights".format(it) } ?: "no full nights yet"
        Muted("Last 30 days: ${s.sleepNights30} nights tracked, $avg.")
        if (s.sleepNights30 < 20) Muted("Tip: wear the watch every night for better recovery tracking.", Modifier.padding(top = 4.dp))
    }
}

/* ---------------- plan + workouts ---------------- */

@Composable
private fun PlanCard(r: Readiness, settings: Settings) {
    val plan = todaysPlan(r, settings.maxHr)
    Card {
        CardTitle("💪 Today's workout")
        Text(plan.title, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Coral)
        Muted("About ${plan.minutes} min · adjusted to your readiness")
        Spacer(Modifier.height(10.dp))
        plan.items.forEachIndexed { i, item ->
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Coral.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Coral)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(item.name, fontWeight = FontWeight.SemiBold)
                    Text(item.detail, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun WorkoutsCard(s: HealthSnapshot) {
    val fmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")
    val zone = ZoneId.systemDefault()
    Card {
        CardTitle("🏃 Recent workouts")
        s.workouts.forEach { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(w.name, fontWeight = FontWeight.SemiBold)
                    Text(Instant.ofEpochMilli(w.start).atZone(zone).format(fmt), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${w.minutes} min", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ExportCard(onExport: () -> Unit) {
    Card {
        CardTitle("🌐 Workout web page")
        Muted("Save your latest numbers as a file, then tap Import on the workout page to update its stats.")
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onExport) { Text("Export gw7-sync.json") }
    }
}

/* ---------------- settings ---------------- */

@Composable
private fun SettingsDialog(current: Settings, onDismiss: () -> Unit, onSave: (Settings) -> Unit) {
    var age by remember { mutableStateOf(current.age.toString()) }
    var goal by remember { mutableStateOf(current.stepGoal.toString()) }
    var alerts by remember { mutableStateOf(current.alerts) }
    var auto by remember { mutableStateOf(current.autoSync) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(age, { age = it.filter(Char::isDigit).take(3) }, label = { Text("Age (for heart-rate zones)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(goal, { goal = it.filter(Char::isDigit).take(6) }, label = { Text("Daily step goal") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Auto-sync"); Muted("Every 15 min in the background") }
                    Switch(auto, { auto = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Health alerts"); Muted("Low recovery, high resting HR, short sleep") }
                    Switch(alerts, { alerts = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(Settings(
                    age = age.toIntOrNull()?.coerceIn(10, 100) ?: current.age,
                    stepGoal = goal.toIntOrNull()?.coerceIn(1000, 100_000) ?: current.stepGoal,
                    alerts = alerts, autoSync = auto,
                ))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
