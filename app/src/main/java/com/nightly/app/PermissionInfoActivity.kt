package com.nightly.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nightly.app.data.AppSettings
import com.nightly.app.ui.components.SubPage
import com.nightly.app.ui.theme.NightlyTheme

/** Android opens this from the Health Connect permission screen, to explain why Nightly asks. */
class PermissionInfoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val paragraphs = listOf(
            "Nightly reads your sleep, heart rate, blood oxygen and breathing rate to work out your sleep score and " +
                "show you how you slept. It never writes to Health Connect.",
            "The results are saved in Nightly's database, so friends you have accepted can compare scores with you. " +
                "Your score is always shared with them. You choose everything else under Privacy.",
            "Your data is not sold and not used for advertising. Deleting your account in Settings removes all of it.",
        )
        setContent {
            NightlyTheme(AppSettings()) {
                SubPage("Your health data", onBack = ::finish) { padding ->
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(padding).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    }
                }
            }
        }
    }
}
