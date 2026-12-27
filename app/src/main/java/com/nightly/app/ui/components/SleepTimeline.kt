package com.nightly.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nightly.app.domain.SleepNight
import com.nightly.app.domain.SleepStage
import com.nightly.app.domain.StageSegment
import com.nightly.app.domain.formatDuration
import com.nightly.app.ui.theme.LocalStageColors
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

val SleepStage.label: String
    get() = when (this) {
        SleepStage.Awake -> "Awake"
        SleepStage.Rem -> "REM"
        SleepStage.Light -> "Light"
        SleepStage.Deep -> "Deep"
    }

private val Clock = DateTimeFormatter.ofPattern("HH:mm")

fun clockTime(time: Instant, offset: ZoneOffset): String = time.atOffset(offset).format(Clock)

private val RowHeight = 38.dp

/** The night from left to right, one lane per stage. Touch or drag along it to read a single stretch. */
@Composable
fun SleepTimeline(sleep: SleepNight, modifier: Modifier = Modifier) {
    val segments = sleep.stages
    if (segments.isEmpty()) return
    val from = segments.first().start
    val to = segments.last().end
    // With a hidden bedtime the timeline counts from falling asleep instead of showing the clock.
    val showClock = sleep.startedAt != null
    fun timeLabel(seconds: Long): String =
        if (showClock) clockTime(Instant.ofEpochSecond(seconds), sleep.offset) else formatDuration((seconds - from).toInt())

    val view = LocalView.current
    val colors = LocalStageColors.current
    val scheme = MaterialTheme.colorScheme
    // Based on the size of the label text, because Android enlarges small text more than large text.
    val labelWidth = with(LocalDensity.current) { 12.sp.toDp() } * 4.4f
    var selected by remember(segments) { mutableStateOf<StageSegment?>(null) }
    val summary = SleepStage.entries.joinToString(", ") { stage ->
        "${stage.label} ${formatDuration(segments.filter { it.stage == stage }.sumOf { it.seconds }.toInt())}"
    }

    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, scheme.surfaceContainer) {
        Column(Modifier.padding(16.dp)) {
            val shown = selected
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shown != null) Box(Modifier.size(12.dp).background(colors[shown.stage], CircleShape))
                Text(
                    if (shown == null) {
                        "Drag across to explore your night".takeIf { showClock } ?: "Hours since falling asleep"
                    } else {
                        "${shown.stage.label} for ${formatDuration(shown.seconds.toInt())}, " +
                            "${timeLabel(shown.start)} to ${timeLabel(shown.end)}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (shown == null) scheme.onSurfaceVariant else scheme.onSurface,
                )
            }
            Row(Modifier.padding(top = 14.dp)) {
                Column(Modifier.width(labelWidth)) {
                    SleepStage.entries.forEach { stage ->
                        Box(Modifier.height(RowHeight), contentAlignment = Alignment.CenterStart) {
                            Text(
                                stage.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Canvas(
                    Modifier
                        .weight(1f)
                        .height(RowHeight * SleepStage.entries.size)
                        .semantics { contentDescription = "Sleep stages over the night. $summary" }
                        .pointerInput(segments) {
                            fun select(x: Float) {
                                val time = from + (x / size.width).coerceIn(0f, 1f) * (to - from)
                                val hit = segments.firstOrNull { time <= it.end } ?: segments.last()
                                if (hit != selected) {
                                    selected = hit
                                    HapticUtil.tick(view)
                                }
                            }
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                // Only a sideways drag is taken, so the page still scrolls from here.
                                val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                if (drag != null) {
                                    select(drag.position.x)
                                    horizontalDrag(drag.id) { change ->
                                        select(change.position.x)
                                        change.consume()
                                    }
                                } else if (currentEvent.changes.none { it.pressed || it.isConsumed }) {
                                    select(down.position.x)
                                }
                            }
                        },
                ) {
                    val lane = RowHeight.toPx()
                    val bar = 20.dp.toPx()
                    fun x(time: Long) = (time - from) / (to - from).toFloat() * size.width
                    fun y(stage: SleepStage) = stage.ordinal * lane + lane / 2

                    SleepStage.entries.forEach {
                        drawLine(
                            scheme.outlineVariant.copy(alpha = 0.5f),
                            Offset(0f, y(it)),
                            Offset(size.width, y(it)),
                            1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx())),
                        )
                    }
                    segments.zipWithNext { a, b ->
                        if (a.stage != b.stage) {
                            drawLine(
                                scheme.outlineVariant,
                                Offset(x(b.start), y(a.stage)),
                                Offset(x(b.start), y(b.stage)),
                                2.dp.toPx(),
                            )
                        }
                    }
                    segments.forEach { s ->
                        val dimmed = selected != null && selected != s
                        val width = (x(s.end) - x(s.start)).coerceAtLeast(3.dp.toPx())
                        val radius = minOf(width / 2, 8.dp.toPx())
                        drawRoundRect(
                            colors[s.stage].copy(alpha = if (dimmed) 0.4f else 1f),
                            Offset(x(s.start), y(s.stage) - bar / 2),
                            Size(width, bar),
                            CornerRadius(radius),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = labelWidth, top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf(from, (from + to) / 2, to).forEach {
                    Text(
                        timeLabel(it),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** How the night was divided up: one stacked bar, with every stage named underneath. */
@Composable
fun StageBreakdown(sleep: SleepNight, modifier: Modifier = Modifier) {
    val colors = LocalStageColors.current
    val scheme = MaterialTheme.colorScheme
    val order = listOf(SleepStage.Deep, SleepStage.Light, SleepStage.Rem, SleepStage.Awake)
    val totals = order.mapNotNull { stage -> sleep.secondsIn(stage)?.let { stage to it } }
    val sum = totals.sumOf { it.second }
    if (sum == 0) return

    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, scheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(10.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                totals.filter { it.second > 0 }.forEach { (stage, seconds) ->
                    Box(Modifier.weight(seconds.toFloat()).height(20.dp).background(colors[stage], RoundedCornerShape(4.dp)))
                }
            }
            totals.forEach { (stage, seconds) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(12.dp).background(colors[stage], CircleShape))
                    Text(stage.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    // A share of time asleep, the same number the summary uses.
                    val share = sleep.shareOf(stage).takeIf { stage != SleepStage.Awake }
                    Text(
                        share?.let { "${Math.round(it * 100)}%" }.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(formatDuration(seconds), style = MaterialTheme.typography.titleMediumEmphasized)
                }
            }
        }
    }
}
