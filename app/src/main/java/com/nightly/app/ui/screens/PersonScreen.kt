package com.nightly.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nightly.app.R
import com.nightly.app.ui.PersonState
import com.nightly.app.ui.components.Avatar
import com.nightly.app.ui.components.HapticUtil
import com.nightly.app.ui.components.NightSky
import com.nightly.app.ui.components.NoticeCard
import com.nightly.app.ui.components.ScoreHero
import com.nightly.app.ui.components.SleepReport
import com.nightly.app.ui.components.progressiveEdgeBlur
import com.nightly.app.ui.components.starryNight
import java.time.format.DateTimeFormatter

/** @param name and [avatarUrl] are known from the leaderboard, so the header is there from the first frame */
@Composable
fun PersonScreen(
    userId: String,
    name: String,
    avatarUrl: String?,
    state: PersonState,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Surface(Modifier.fillMaxSize(), color = scheme.surface) {
        Box {
            Column(
                Modifier
                    .fillMaxSize()
                    .progressiveEdgeBlur(0.dp, navigationBar * 1.2f, scheme.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = navigationBar + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge.copy(
                        topStart = androidx.compose.foundation.shape.CornerSize(0),
                        topEnd = androidx.compose.foundation.shape.CornerSize(0),
                    ),
                    contentColor = NightSky.text,
                ) {
                    Column(
                        Modifier
                            .starryNight(userId, 80)
                            .padding(top = statusBar + 40.dp, bottom = 28.dp, start = 24.dp, end = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Avatar(name, avatarUrl, userId, size = 128.dp, shape = MaterialShapes.Cookie9Sided.toShape())
                        Text(
                            name,
                            Modifier.padding(top = 12.dp).semantics { heading() },
                            style = MaterialTheme.typography.headlineLargeEmphasized,
                            textAlign = TextAlign.Center,
                        )
                        state.person?.sleep?.let {
                            Text(
                                it.night.format(DateTimeFormatter.ofPattern("EEEE d MMMM")),
                                style = MaterialTheme.typography.titleMedium,
                                color = NightSky.quiet,
                            )
                        }
                    }
                }
                Column(
                    Modifier.widthIn(max = 640.dp).padding(horizontal = 16.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val person = state.person
                    val sleep = person?.sleep
                    when {
                        state.error != null -> NoticeCard(
                            R.drawable.rounded_cloud_off_24, "Could not load", state.error,
                            isError = true, action = "Try again", onAction = onRetry,
                        )
                        person == null -> ContainedLoadingIndicator(Modifier.padding(vertical = 64.dp))
                        sleep == null -> NoSleepYet(
                            userId,
                            "No score yet",
                            if (person.isMe) {
                                "Your sleep from last night has not been synced."
                            } else {
                                "${person.name} is still asleep, or has not synced yet."
                            },
                        )
                        else -> {
                            ScoreHero(sleep)
                            SleepReport(sleep, person.history, person.shares)
                        }
                    }
                }
            }
            IconButton(
                onClick = {
                    HapticUtil.tap(view)
                    onBack()
                },
                modifier = Modifier.padding(start = 12.dp, top = statusBar + 8.dp),
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(),
            ) { Icon(painterResource(R.drawable.rounded_arrow_back_24), "Back") }
        }
    }
}
