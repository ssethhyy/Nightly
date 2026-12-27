package com.nightly.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nightly.app.R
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

private val RowHeight = 46.dp
private val BlockHeight = 24.dp
private val LinkWidth = 2.dp

/** Watches sometimes leave a few seconds between stages, or report one stage in several pieces. */
internal fun List<StageSegment>.joined(): List<StageSegment> = fold(mutableListOf()) { done, next ->
    val last = done.lastOrNull()
    when {
        last == null || next.start - last.end > 60 -> done += next
        last.stage == next.stage -> done[done.lastIndex] = last.copy(end = maxOf(last.end, next.end))
        else -> {
            done[done.lastIndex] = last.copy(end = next.start)
            done += next
        }
    }
    done
}

/**
 * How the night went: as a timeline, or as a ring with the total for each stage.
 * @param openSources where to turn the timeline on, for your own nights
 */
@Composable
fun SleepStages(sleep: SleepNight, modifier: Modifier = Modifier, openSources: (() -> Unit)? = null) {
    val view = LocalView.current
    val hasTimeline = sleep.stages.isNotEmpty()
    // Garmin only gives totals. Until Health Connect adds the timeline, the ring has more to show.
    var wantsRing by rememberSaveable(hasTimeline) { mutableStateOf(!hasTimeline) }
    val ring = sleep.hasStageTotals && wantsRing
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
            Box(Modifier.padding(16.dp)) {
                AnimatedContent(
                    ring,
                    transitionSpec = {
                        (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith fadeOut() using SizeTransform(clip = false)
                    },
                    label = "stages",
                ) {
                    when {
                        it -> StageRing(sleep)
                        hasTimeline -> SleepTimeline(sleep)
                        else -> NoTimeline(openSources)
                    }
                }
                if (sleep.hasStageTotals) {
                    FilledTonalIconButton(
                        onClick = {
                            HapticUtil.tap(view)
                            wantsRing = !wantsRing
                        },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.align(Alignment.TopEnd),
                    ) {
                        if (ring) {
                            Icon(painterResource(R.drawable.rounded_view_timeline_24), "Show as timeline")
                        } else {
                            Icon(painterResource(R.drawable.rounded_donut_large_24), "Show as ring")
                        }
                    }
                }
            }
        }
        if (sleep.hasStageTotals) StageBreakdown(sleep, showBar = !ring)
    }
}

/** Says why there is no timeline, instead of leaving out the button for it. */
@Composable
private fun NoTimeline(openSources: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(end = 56.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("No timeline for this night", style = MaterialTheme.typography.titleMedium)
        Text(
            if (openSources == null) {
                "Garmin only shared the total for each stage."
            } else {
                "Garmin only shares the total for each stage. To get the timeline, turn on Health Connect in the " +
                    "Garmin Connect app, then connect it to Nightly too."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (openSources != null) HapticButton("Set it up", openSources, Modifier.padding(top = 8.dp))
    }
}

/**
 * The night from left to right, one lane per stage. A line leads up or down to the next stage at every change.
 * Touch or drag along it to read a single stretch.
 */
@Composable
private fun SleepTimeline(sleep: SleepNight, modifier: Modifier = Modifier) {
    val segments = remember(sleep.stages) { sleep.stages.joined() }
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
    // Only the start and the end fit with large text.
    val times = if (LocalDensity.current.fontScale > 1.4f) 2 else 4
    var selected by remember(segments) { mutableStateOf<StageSegment?>(null) }
    val summary = SleepStage.entries.joinToString(", ") { stage ->
        "${stage.label} ${formatDuration(segments.filter { it.stage == stage }.sumOf { it.seconds }.toInt())}"
    }

    Column(modifier.fillMaxWidth()) {
        val shown = selected
        Row(
            // Leaves room for the button in the corner.
            Modifier.heightIn(min = 40.dp).padding(end = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                val block = BlockHeight.toPx()
                val link = LinkWidth.toPx()
                fun x(time: Long) = (time - from) / (to - from).toFloat() * size.width
                fun top(stage: SleepStage) = stage.ordinal * lane + (lane - block) / 2
                fun bottom(stage: SleepStage) = top(stage) + block
                fun shade(segment: StageSegment) =
                    colors[segment.stage].copy(alpha = if (selected != null && selected != segment) 0.4f else 1f)

                SleepStage.entries.forEach {
                    drawLine(
                        scheme.outlineVariant.copy(alpha = 0.5f),
                        Offset(0f, bottom(it)),
                        Offset(size.width, bottom(it)),
                        1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx())),
                    )
                }
                segments.forEachIndexed { index, segment ->
                    val before = segments.getOrNull(index - 1)?.takeIf { it.end == segment.start }?.stage
                    val after = segments.getOrNull(index + 1)?.takeIf { it.start == segment.end }?.stage
                    // Blocks reach half a line further where they are joined, so both ends of the line are covered.
                    val left = x(segment.start) - if (before != null) link / 2 else 0f
                    val right = (x(segment.end) + if (after != null) link / 2 else 0f).coerceAtLeast(left + link)
                    val radius = CornerRadius(minOf((right - left) / 2, 7.dp.toPx()))
                    // A corner is square where a line leaves it. Lanes further down have a higher ordinal.
                    fun corner(next: SleepStage?, down: Boolean) =
                        if (next != null && (next > segment.stage) == down) CornerRadius.Zero else radius
                    val shape = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left, top(segment.stage), right, bottom(segment.stage),
                                topLeftCornerRadius = corner(before, down = false),
                                topRightCornerRadius = corner(after, down = false),
                                bottomRightCornerRadius = corner(after, down = true),
                                bottomLeftCornerRadius = corner(before, down = true),
                            ),
                        )
                    }
                    drawPath(shape, shade(segment))
                    if (after != null) {
                        val next = segments[index + 1]
                        val down = after > segment.stage
                        val start = if (down) bottom(segment.stage) else top(segment.stage)
                        val end = if (down) top(after) else bottom(after)
                        val at = x(segment.end)
                        drawLine(
                            Brush.verticalGradient(
                                if (down) listOf(shade(segment), shade(next)) else listOf(shade(next), shade(segment)),
                                startY = minOf(start, end),
                                endY = maxOf(start, end),
                            ),
                            Offset(at, start),
                            Offset(at, end),
                            link,
                        )
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().padding(start = labelWidth, top = 6.dp).height(6.dp)) {
            val line = 1.5.dp.toPx()
            drawLine(scheme.outlineVariant, Offset(0f, line / 2), Offset(size.width, line / 2), line)
            repeat(times) {
                val at = (size.width * it / (times - 1)).coerceIn(line / 2, size.width - line / 2)
                drawLine(scheme.outlineVariant, Offset(at, 0f), Offset(at, size.height), line)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = labelWidth, top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            List(times) { from + (to - from) * it / (times - 1) }.forEach {
                Text(
                    timeLabel(it),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** How the night was divided up: every stage by name, under one stacked bar unless the ring is there already. */
@Composable
private fun StageBreakdown(sleep: SleepNight, showBar: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalStageColors.current
    val scheme = MaterialTheme.colorScheme
    val order = listOf(SleepStage.Deep, SleepStage.Light, SleepStage.Rem, SleepStage.Awake)
    val totals = order.mapNotNull { stage -> sleep.secondsIn(stage)?.let { stage to it } }
    val sum = totals.sumOf { it.second }
    if (sum == 0) return

    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, scheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showBar) Row(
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
