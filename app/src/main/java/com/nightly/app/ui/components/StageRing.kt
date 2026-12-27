package com.nightly.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.nightly.app.domain.SleepNight
import com.nightly.app.domain.SleepStage
import com.nightly.app.domain.formatDuration
import com.nightly.app.ui.theme.LocalStageColors
import kotlin.math.atan2
import kotlin.math.hypot

private val RingOrder = listOf(SleepStage.Awake, SleepStage.Light, SleepStage.Rem, SleepStage.Deep)
private val RingSize = 228.dp
private val RingStroke = 24.dp
private val RingGap = 4.dp

/**
 * Divides a full turn by [values]. None gets less than [least] degrees, because a pill with round ends needs
 * some length to be seen. What that takes comes off the bigger ones.
 */
internal fun ringAngles(values: List<Int>, least: Float): List<Float> {
    var small = emptySet<Int>()
    while (true) {
        val room = 360f - small.size * least
        val rest = values.filterIndexed { index, _ -> index !in small }.sum().coerceAtLeast(1)
        val angles = values.mapIndexed { index, value -> if (index in small) least else room * value / rest }
        val more = angles.indices.filter { it !in small && angles[it] < least }
        if (more.isEmpty()) return angles
        small = small + more
    }
}

/** The total for each stage as pills around a ring, whatever order they came in. Tap one to read it. */
@Composable
internal fun StageRing(sleep: SleepNight, modifier: Modifier = Modifier) {
    val totals = RingOrder.mapNotNull { stage -> sleep.secondsIn(stage)?.takeIf { it > 0 }?.let { stage to it } }
    if (totals.isEmpty()) return
    val view = LocalView.current
    val colors = LocalStageColors.current
    val scheme = MaterialTheme.colorScheme
    var selected by remember(sleep) { mutableStateOf<SleepStage?>(null) }
    // Round ends stick out by half the thickness of the ring.
    val radius = (RingSize - RingStroke) / 2
    val cap = Math.toDegrees((RingStroke / 2 / radius).toDouble()).toFloat()
    val gap = Math.toDegrees((RingGap / radius).toDouble()).toFloat()
    val angles = ringAngles(totals.map { it.second }, 2 * cap + gap + 1f)
    val starts = angles.runningFold(0f) { sum, angle -> sum + angle }
    val asleep = sleep.asleepSeconds ?: totals.filter { it.first != SleepStage.Awake }.sumOf { it.second }
    val summary = totals.joinToString(", ") { (stage, seconds) -> "${stage.label} ${formatDuration(seconds)}" }

    Box(
        modifier.fillMaxWidth().padding(vertical = 12.dp).clearAndSetSemantics {
            contentDescription = "Sleep stages as a ring. $summary"
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier.size(RingSize).pointerInput(sleep) {
                detectTapGestures { at ->
                    val x = at.x - size.width / 2f
                    val y = at.y - size.height / 2f
                    // From the top, clockwise.
                    val angle = (Math.toDegrees(atan2(y, x).toDouble()).toFloat() + 450f) % 360f
                    val onRing = hypot(x, y) > size.width / 2f - (RingStroke * 2).toPx()
                    val hit = totals.indices.lastOrNull { angle >= starts[it] }?.let { totals[it].first }
                    selected = hit.takeIf { onRing && it != selected }
                    HapticUtil.tick(view)
                }
            },
        ) {
            val stroke = RingStroke.toPx()
            totals.forEachIndexed { index, (stage, _) ->
                drawArc(
                    colors[stage].copy(alpha = if (selected != null && selected != stage) 0.4f else 1f),
                    startAngle = starts[index] - 90f + cap + gap / 2,
                    sweepAngle = angles[index] - 2 * cap - gap,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val stage = selected
            Text(
                formatDuration(if (stage == null) asleep else totals.first { it.first == stage }.second),
                style = MaterialTheme.typography.headlineMediumEmphasized,
            )
            Text(
                stage?.label ?: "asleep",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}
