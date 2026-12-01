package com.rubansavari.healthsync

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rubansavari.healthsync.ui.AppTheme

/** Shown by Health Connect when the user asks how this app uses their data. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("How GW7 Health Sync uses your data", style = MaterialTheme.typography.headlineSmall)
                        Text("The app only reads data from Health Connect: heart rate, resting heart rate, HRV, steps, sleep, blood oxygen, weight, height, body fat, workouts and calories. It never writes or changes anything.")
                        Text("It uses the data to show your dashboard, work out a daily recovery score, adjust today's workout plan and send optional alerts (for example after a short night's sleep).")
                        Text("Everything stays on your phone. The app has no internet permission and sends nothing to any server. A file is only created when you tap Export, and it goes wherever you choose to save it.")
                        Text("You can remove access at any time in Health Connect settings.")
                    }
                }
            }
        }
    }
}
