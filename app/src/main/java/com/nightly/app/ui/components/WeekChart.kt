package com.nightly.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.nightly.app.data.NightScore
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.roundToInt

private val BarsHeight = 120.dp
private const val LAST = 6

/** The seven nights up to [lastNight], oldest first. A night without sleep has no score. */
internal fun weekOf(history: List<NightScore>, lastNight: LocalDate): List<Pair<LocalDate, Int?>> =
    (LAST downTo 0).map { back ->
        val night = lastNight.minusDays(back.toLong())
        night to history.firstOrNull { it.night == night }?.score
    }

/** The sleep score for each night of the past week. Tap a night to read it. */
@Composable
fun WeekChart(history: List<NightScore>, lastNight: LocalDate, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    // Solid, so the lines behind the bars do not show through.
    val resting = lerp(scheme.surfaceContainer, scheme.primary, 0.4f)
    val locale = LocalConfiguration.current.locales[0]
    val dayStyle = if (LocalDensity.current.fontScale > 1.4f) TextStyle.NARROW else TextStyle.SHORT
    val week = weekOf(history, lastNight)
    val scores = week.mapNotNull { it.second }
    val average = scores.average().takeIf { scores.size > 1 }?.roundToInt()
    var selected by rememberSaveable(lastNight.toString()) { mutableIntStateOf(LAST) }

    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, scheme.surfaceContainer) {
        Column(Modifier.padding(16.dp)) {
            val (night, score) = week[selected]
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween, Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(
                        night.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale)),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(score?.toString() ?: "No sleep", style = MaterialTheme.typography.headlineSmallEmphasized)
                }
                if (average != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Average", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                        Text("$average", style = MaterialTheme.typography.headlineSmallEmphasized)
                    }
                }
            }
            Box(Modifier.padding(top = 16.dp)) {
                Canvas(Modifier.fillMaxWidth().height(BarsHeight)) {
                    val line = 1.dp.toPx()
                    listOf(0f, 0.5f, 1f).forEach { share ->
                        val y = (size.height * (1 - share)).coerceIn(line / 2, size.height - line / 2)
                        drawLine(scheme.outlineVariant.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), line)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    week.forEachIndexed { index, (date, value) ->
                        val active = index == selected
                        val fullDay = date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.small)
                                .clickable(role = Role.Button) {
                                    HapticUtil.tick(view)
                                    selected = index
                                }
                                .clearAndSetSemantics {
                                    contentDescription = if (value == null) "$fullDay, no sleep" else "$fullDay, score $value"
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.height(BarsHeight), contentAlignment = Alignment.BottomCenter) {
                                if (value != null) {
                                    Box(
                                        Modifier
                                            .size(26.dp, (BarsHeight * (value / 100f)).coerceAtLeast(8.dp))
                                            .background(if (active) scheme.primary else resting, CircleShape),
                                    )
                                }
                            }
                            Text(
                                date.dayOfWeek.getDisplayName(dayStyle, locale),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) scheme.onSurface else scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (average != null) {
                    // Over the bars, so it is easy to see which nights were above it.
                    Canvas(Modifier.fillMaxWidth().height(BarsHeight)) {
                        val y = size.height * (1 - average / 100f)
                        drawLine(
                            scheme.tertiary,
                            Offset(0f, y),
                            Offset(size.width, y),
                            2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                        )
                    }
                }
            }
        }
    }
}
