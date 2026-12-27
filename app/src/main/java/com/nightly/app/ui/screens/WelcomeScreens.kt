package com.nightly.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nightly.app.R
import com.nightly.app.data.AppSettings
import com.nightly.app.ui.AccountViewModel
import com.nightly.app.ui.components.HapticButton
import com.nightly.app.ui.components.NightSky
import com.nightly.app.ui.components.starryNight

@Composable
fun SignInScreen(busy: Boolean, error: String?, onSignIn: () -> Unit) {
    Surface(Modifier.fillMaxSize(), contentColor = NightSky.text) {
        Column(
            Modifier.starryNight("nightly", 160).safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(148.dp).background(NightSky.gold, MaterialShapes.Cookie12Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.rounded_bedtime_fill1_24), null, Modifier.size(76.dp), NightSky.top)
            }
            Text(
                "Nightly",
                Modifier.padding(top = 28.dp).semantics { heading() },
                style = MaterialTheme.typography.displayLargeEmphasized,
            )
            Text(
                "See which of your friends slept best last night.",
                Modifier.padding(top = 8.dp).widthIn(max = 320.dp),
                style = MaterialTheme.typography.titleLarge,
                color = NightSky.quiet,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.weight(1f))
            if (error != null) {
                Text(
                    error,
                    Modifier.padding(bottom = 16.dp),
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    color = androidx.compose.ui.graphics.Color(0xFFFFB4AB),
                    textAlign = TextAlign.Center,
                )
            }
            HapticButton(
                if (busy) "Signing in" else "Continue with Google",
                onSignIn,
                Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                enabled = !busy,
                container = NightSky.text,
                content = NightSky.top,
            )
        }
    }
}

private const val STEPS = 2

/** Two short steps after the first sign-in: where sleep comes from, and what friends can see. */
@Composable
fun OnboardingScreen(viewModel: AccountViewModel, settings: AppSettings, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val motion = MaterialTheme.motionScheme
    var step by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(viewModel) {
        viewModel.load()
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }
    BackHandler(step > 0) { step-- }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.systemBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            LinearWavyProgressIndicator(
                progress = { (step + 1f) / STEPS },
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
            AnimatedContent(
                step,
                Modifier.weight(1f).widthIn(max = 640.dp),
                transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(motion.defaultSpatialSpec()) { it / 3 * direction } + fadeIn()) togetherWith
                        (slideOutHorizontally(motion.defaultSpatialSpec()) { -it / 3 * direction } + fadeOut())
                },
                label = "step",
            ) { current ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                ) {
                    Text(
                        if (current == 0) "Where does your sleep come from?" else "What can friends see?",
                        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).semantics { heading() },
                        style = MaterialTheme.typography.headlineLargeEmphasized,
                    )
                    if (current == 0) {
                        SourceOptions(viewModel, state, settings)
                    } else {
                        PrivacyOptions(state.privacy, viewModel::setPrivacy)
                    }
                }
            }
            SnackbarHost(snackbar)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) TextButton({ step-- }) { Text("Back") } else Spacer(Modifier.size(1.dp))
                HapticButton(
                    if (step == STEPS - 1) "Start" else "Continue",
                    { if (step == STEPS - 1) onDone() else step++ },
                    icon = R.drawable.rounded_arrow_forward_24,
                )
            }
        }
    }
}
