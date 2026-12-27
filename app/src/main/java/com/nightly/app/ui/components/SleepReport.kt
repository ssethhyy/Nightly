package com.nightly.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nightly.app.R
import com.nightly.app.data.NightScore
import com.nightly.app.data.PrivacySettings
import com.nightly.app.domain.Insight
import com.nightly.app.domain.InsightTone
import com.nightly.app.domain.Restlessness
import com.nightly.app.domain.ScoreSource
import com.nightly.app.domain.ScoreTier
import com.nightly.app.domain.SleepNight
import com.nightly.app.domain.Tip
import com.nightly.app.domain.TipKind
import com.nightly.app.domain.formatDuration
import com.nightly.app.ui.theme.HeroScoreStyle
import java.time.format.TextStyle

@Composable
fun ScoreHero(sleep: SleepNight, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tier = ScoreTier.of(sleep.score)
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val progress by animateFloatAsState(
        if (started) sleep.score / 100f else 0f,
        MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "score",
    )
    val stroke = with(LocalDensity.current) { Stroke(14.dp.toPx(), cap = StrokeCap.Round) }
    Column(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = "Sleep score ${sleep.score} out of 100, ${tier.label}"
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularWavyProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.size(236.dp),
                color = if (tier == ScoreTier.Stellar) scheme.tertiary else scheme.primary,
                trackColor = scheme.surfaceContainerHighest,
                stroke = stroke,
                trackStroke = stroke,
                amplitude = { 1f },
                wavelength = 44.dp,
                waveSpeed = 10.dp,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${sleep.score}", style = HeroScoreStyle, color = scheme.onSurface)
                Text(tier.label, style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onSurfaceVariant)
            }
        }
        Text(
            if (sleep.scoreSource == ScoreSource.Garmin) "Score from Garmin" else "Score estimated by Nightly",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

private class Metric(@DrawableRes val icon: Int, val label: String, val value: String)

/**
 * Everything about one night. Used for your own page and for friends, so both look the same.
 * What a friend has hidden is named in one line at the end instead of leaving gaps.
 */
@Composable
fun SleepReport(sleep: SleepNight, history: List<NightScore>, shares: PrivacySettings, modifier: Modifier = Modifier) {
    val metrics = buildList {
        sleep.asleepSeconds?.let { add(Metric(R.drawable.rounded_bedtime_24, "Time asleep", formatDuration(it))) }
        if (sleep.startedAt != null && sleep.endedAt != null) {
            val times = "${clockTime(sleep.startedAt, sleep.offset)} – ${clockTime(sleep.endedAt, sleep.offset)}"
            add(Metric(R.drawable.rounded_schedule_24, "Asleep and awake", times))
        }
        sleep.restlessness?.let {
            val text = when (it) {
                Restlessness.Calm -> "Calm"
                Restlessness.Some -> "Some"
                Restlessness.Restless -> "Restless"
            }
            add(Metric(R.drawable.rounded_air_24, "Restlessness", text))
        }
        sleep.awakeCount?.let {
            add(Metric(R.drawable.rounded_visibility_24, "Times awake", "$it"))
        }
        sleep.avgHeartRate?.let {
            add(Metric(R.drawable.rounded_favorite_24, "Average heart rate", "${Math.round(it)} bpm"))
        }
        sleep.avgSpo2?.let {
            add(Metric(R.drawable.rounded_water_drop_24, "Blood oxygen", "${Math.round(it)}%"))
        }
        sleep.avgRespiration?.let {
            add(Metric(R.drawable.rounded_self_improvement_24, "Breaths per minute", "${Math.round(it)}"))
        }
    }

    Column(modifier.fillMaxWidth()) {
        if (sleep.stages.isNotEmpty()) {
            SectionTitle("Sleep stages")
            SleepTimeline(sleep)
        }
        if (sleep.hasStageTotals) {
            if (sleep.stages.isEmpty()) SectionTitle("Sleep stages")
            StageBreakdown(sleep, Modifier.padding(top = if (sleep.stages.isEmpty()) 0.dp else 8.dp))
        }
        if (metrics.isNotEmpty()) {
            SectionTitle("Details")
            RoundedCardContainer(spacing = 4.dp) {
                // Two columns are too narrow for large text.
                metrics.chunked(if (LocalDensity.current.fontScale > 1.4f) 1 else 2).forEach { pair ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { MetricTile(it, Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
            }
        }
        if (history.size > 1) {
            SectionTitle("Past week")
            HistoryChart(history)
        }
        val hidden = buildList {
            if (!shares.duration) add("time asleep")
            if (!shares.schedule) add("bedtime")
            if (!shares.stages) add("sleep stages")
            if (!shares.restlessness) add("restlessness")
            if (!shares.vitals) add("vitals")
            if (!shares.history) add("past nights")
        }
        if (hidden.isNotEmpty()) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painterResource(R.drawable.rounded_visibility_off_24),
                    null,
                    Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Not shared: ${hidden.joinToString(", ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MetricTile(metric: Metric, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.background(scheme.surfaceContainer).heightIn(min = 104.dp).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(painterResource(metric.icon), null, Modifier.size(22.dp), tint = scheme.primary)
        Text(metric.value, style = MaterialTheme.typography.titleLargeEmphasized)
        Text(metric.label, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

@Composable
private fun HistoryChart(history: List<NightScore>) {
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val dayStyle = if (LocalDensity.current.fontScale > 1.4f) TextStyle.NARROW else TextStyle.SHORT
    var selected by rememberSaveable(history.size) { mutableIntStateOf(history.lastIndex) }
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, scheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            history.forEachIndexed { index, night ->
                val active = index == selected
                val day = night.night.dayOfWeek.getDisplayName(dayStyle, locale)
                val fullDay = night.night.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
                Column(
                    Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.small)
                        .clickable(role = Role.Button) {
                            HapticUtil.tick(view)
                            selected = index
                        }
                        .clearAndSetSemantics { contentDescription = "$fullDay, score ${night.score}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (active) "${night.score}" else "",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                    )
                    Box(Modifier.height(96.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                .size(20.dp, (96 * night.score / 100).coerceAtLeast(8).dp)
                                .background(if (active) scheme.primary else scheme.primary.copy(alpha = 0.35f), CircleShape),
                        )
                    }
                    Text(
                        day,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) scheme.onSurface else scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun InsightCards(insights: List<Insight>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    RoundedCardContainer(modifier) {
        insights.forEachIndexed { index, insight ->
            val lead = index == 0
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (lead) scheme.primaryContainer else scheme.surfaceContainer)
                    .padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val content = if (lead) scheme.onPrimaryContainer else scheme.onSurface
                Icon(
                    painterResource(
                        when (insight.tone) {
                            InsightTone.Good -> R.drawable.rounded_trending_up_24
                            InsightTone.Neutral -> R.drawable.rounded_bedtime_24
                            InsightTone.Attention -> R.drawable.rounded_info_24
                        },
                    ),
                    null,
                    Modifier.size(24.dp),
                    tint = content,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        insight.title,
                        style = if (lead) {
                            MaterialTheme.typography.titleLargeEmphasized
                        } else {
                            MaterialTheme.typography.titleMedium
                        },
                        color = content,
                    )
                    Text(
                        insight.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (lead) content else scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun TipList(tips: List<Tip>, modifier: Modifier = Modifier) {
    RoundedCardContainer(modifier) {
        tips.forEach { tip ->
            ListRow(
                title = tip.title,
                description = tip.body,
                leading = {
                    ShapedIcon(
                        when (tip.kind) {
                            TipKind.Bedtime -> R.drawable.rounded_bedtime_24
                            TipKind.Caffeine -> R.drawable.rounded_local_cafe_24
                            TipKind.Temperature -> R.drawable.rounded_thermostat_24
                            TipKind.Screens -> R.drawable.rounded_phone_android_24
                            TipKind.WindDown -> R.drawable.rounded_self_improvement_24
                            TipKind.Morning -> R.drawable.rounded_wb_sunny_24
                            TipKind.Alcohol -> R.drawable.rounded_nightlife_24
                            TipKind.Schedule -> R.drawable.rounded_alarm_24
                        },
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                },
            )
        }
    }
}
