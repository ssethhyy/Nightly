package com.nightly.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nightly.app.R
import com.nightly.app.data.Standing
import com.nightly.app.domain.ScoreTier
import com.nightly.app.domain.formatDuration
import com.nightly.app.ui.theme.LocalDarkTheme
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Colours for cards that always look like the night sky, whatever the theme is. */
object NightSky {
    val top = Color(0xFF0A0E2A)
    val bottom = Color(0xFF2A2C63)
    val text = Color(0xFFF1F0FF)
    val quiet = Color(0xFFBDBEE6)
    val gold = Color(0xFFFFD66B)
}

private class CardLook(val content: Color, val quiet: Color, val badge: Color, val badgeContent: Color)

/** @param rank position on the board, or null while there is no score */
@Composable
fun StandingCard(standing: Standing, rank: Int?, average: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val score = standing.score
    val tier = score?.let(ScoreTier::of)
    val look = lookOf(tier)
    val detail = when {
        score == null && average -> "No nights to compare yet"
        score == null -> "Still asleep or not synced"
        average -> if (standing.nights == 1) "1 night" else "Average of ${standing.nights} nights"
        standing.asleepSeconds != null -> "${ScoreTier.of(score).label} · ${formatDuration(standing.asleepSeconds)}"
        else -> ScoreTier.of(score).label
    }
    val name = if (standing.isMe) "${standing.name} (you)" else standing.name
    val open = {
        HapticUtil.tap(view)
        onClick()
    }

    Surface(
        onClick = open,
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = buildString {
                    if (rank != null) append("Number $rank, ")
                    append("$name, ")
                    append(if (score != null) "sleep score $score, " else "")
                    append(detail)
                }
                onClick("Show sleep details") {
                    open()
                    true
                }
            },
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Transparent,
        contentColor = look.content,
    ) {
        Box(Modifier.cardEffect(tier, standing.userId)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 84.dp).padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box {
                    Avatar(standing.name, standing.avatarUrl, standing.userId, size = 54.dp)
                    if (rank != null) RankBadge(rank)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = look.quiet, maxLines = 2)
                }
                if (score == null) {
                    SleepingZs(look.content)
                } else {
                    if (rank == 1) {
                        Icon(
                            painterResource(R.drawable.rounded_crown_fill1_24),
                            null,
                            Modifier.size(30.dp).graphicsLayer { rotationZ = -8f },
                            tint = if (tier == ScoreTier.Stellar || LocalDarkTheme.current) {
                                NightSky.gold
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                        )
                    }
                    ScoreBadge(score, look)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.RankBadge(rank: Int) {
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .offset(5.dp, 3.dp)
            .heightIn(min = 22.dp)
            .background(MaterialTheme.colorScheme.inverseSurface, CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$rank",
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}

@Composable
private fun ScoreBadge(score: Int, look: CardLook) {
    val shape = when (ScoreTier.of(score)) {
        ScoreTier.Stellar -> MaterialShapes.Cookie12Sided
        ScoreTier.Great -> MaterialShapes.Cookie9Sided
        ScoreTier.Fair -> MaterialShapes.Cookie6Sided
        ScoreTier.Low -> MaterialShapes.Circle
    }.toShape()
    Box(Modifier.size(62.dp).background(look.badge, shape), contentAlignment = Alignment.Center) {
        Text("$score", style = MaterialTheme.typography.headlineSmallEmphasized, color = look.badgeContent)
    }
}

/** Three letters drifting upwards, for someone who is still asleep. */
@Composable
fun SleepingZs(color: Color, modifier: Modifier = Modifier) {
    val drift by rememberInfiniteTransition("zzz").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(3600, easing = LinearEasing)), "drift",
    )
    Row(
        modifier.size(62.dp).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val styles = listOf(
            MaterialTheme.typography.titleMediumEmphasized,
            MaterialTheme.typography.titleLargeEmphasized,
            MaterialTheme.typography.headlineMediumEmphasized,
        )
        styles.forEachIndexed { i, style ->
            Text(
                "z",
                style = style,
                color = color,
                modifier = Modifier.graphicsLayer {
                    val wave = sin(drift - i * 0.9f)
                    translationY = (12f - i * 11f + wave * 3f) * density
                    rotationZ = -6f + wave * 5f
                    alpha = 0.72f + 0.28f * wave
                },
            )
        }
    }
}

@Composable
private fun lookOf(tier: ScoreTier?): CardLook {
    val c = MaterialTheme.colorScheme
    return when (tier) {
        null -> CardLook(NightSky.text, NightSky.quiet, Color.Transparent, NightSky.text)
        ScoreTier.Stellar -> CardLook(Color.White, Color(0xFFF3E9FF), Color(0xFFFFF4D9), Color(0xFF4A2A00))
        ScoreTier.Great -> CardLook(c.onPrimaryContainer, c.onPrimaryContainer, c.primary, c.onPrimary)
        ScoreTier.Fair -> CardLook(c.onSurface, c.onSurfaceVariant, c.secondaryContainer, c.onSecondaryContainer)
        ScoreTier.Low -> CardLook(c.onSurface, c.onSurfaceVariant, c.surfaceContainerHighest, c.onSurfaceVariant)
    }
}

/**
 * The higher the score, the more alive the card:
 * a moving aurora with sparkles from 90, a slow sheen from 80, a plain card below that.
 * Without a score the card is a starry night.
 */
@Composable
private fun Modifier.cardEffect(tier: ScoreTier?, seed: String): Modifier {
    val c = MaterialTheme.colorScheme
    return when (tier) {
        null -> starryNight(seed)
        ScoreTier.Stellar -> {
            val time = rememberLoop(9000)
            val sparkles = remember(seed) { stars(seed, 16) }
            drawBehind {
                val shift = sin(time.value * 2 * PI).toFloat() * size.width * 0.35f
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFF3B35B5), Color(0xFF7A37AE), Color(0xFFA54A34)),
                        start = Offset(-size.width * 0.2f + shift, 0f),
                        end = Offset(size.width * 1.1f + shift, size.height),
                    ),
                )
                sheen(time.value, 0.20f)
                sparkles.forEach { sparkle(it, time.value) }
            }
        }
        ScoreTier.Great -> {
            val time = rememberLoop(7000)
            drawBehind {
                drawRect(Brush.linearGradient(listOf(c.primaryContainer, c.primaryContainer, c.secondaryContainer)))
                sheen(time.value, 0.10f)
            }
        }
        ScoreTier.Fair -> background(c.surfaceContainerHigh)
        ScoreTier.Low -> background(c.surfaceContainer)
    }
}

/** Night sky with twinkling stars. The same [seed] always gives the same sky. */
@Composable
fun Modifier.starryNight(seed: String, count: Int = 42): Modifier {
    val time = rememberLoop(6000)
    val sky = remember(seed, count) { stars(seed, count) }
    return drawBehind {
        drawRect(Brush.verticalGradient(listOf(NightSky.top, NightSky.bottom)))
        sky.forEach { star ->
            val twinkle = 0.5f + 0.5f * sin((time.value * star.speed + star.phase) * 2 * PI).toFloat()
            drawCircle(
                Color.White.copy(alpha = 0.18f + 0.62f * twinkle * star.brightness),
                radius = star.size * density,
                center = Offset(star.x * size.width, star.y * size.height),
            )
        }
    }
}

/** Runs from 0 to 1 forever. Read only while drawing, so nothing recomposes. */
@Composable
private fun rememberLoop(millis: Int): State<Float> = rememberInfiniteTransition("card").animateFloat(
    0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing), RepeatMode.Restart), "loop",
)

/** @property speed whole number of twinkles per loop, so the loop has no visible seam */
private class Star(val x: Float, val y: Float, val size: Float, val brightness: Float, val phase: Float, val speed: Int)

private fun stars(seed: String, count: Int): List<Star> {
    val random = Random(seed.hashCode())
    return List(count) {
        Star(
            x = random.nextFloat(),
            y = random.nextFloat(),
            size = 0.6f + random.nextFloat() * 1.1f,
            brightness = 0.4f + random.nextFloat() * 0.6f,
            phase = random.nextFloat(),
            speed = random.nextInt(1, 4),
        )
    }
}

private fun DrawScope.sheen(progress: Float, strength: Float) {
    val center = -size.width * 0.5f + progress * size.width * 2.5f
    drawRect(
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = strength), Color.White.copy(alpha = 0f)),
            start = Offset(center - size.width * 0.25f, 0f),
            end = Offset(center + size.width * 0.25f, size.height),
        ),
    )
}

private fun DrawScope.sparkle(star: Star, progress: Float) {
    val pulse = sin((progress * star.speed + star.phase) * 2 * PI).toFloat()
    if (pulse <= 0f) return
    val r = (1.5f + star.size * 2.4f) * pulse * density
    val x = star.x * size.width
    val y = star.y * size.height
    val path = Path().apply {
        moveTo(x, y - r)
        quadraticTo(x, y, x + r, y)
        quadraticTo(x, y, x, y + r)
        quadraticTo(x, y, x - r, y)
        quadraticTo(x, y, x, y - r)
    }
    drawPath(path, Color.White.copy(alpha = 0.75f * pulse * star.brightness))
}
