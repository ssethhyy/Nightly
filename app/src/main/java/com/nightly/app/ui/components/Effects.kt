package com.nightly.app.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nightly.app.ui.theme.LocalBlurEnabled
import org.intellij.lang.annotations.Language

/**
 * Blurs content as it scrolls under the status bar and behind the floating toolbar.
 * A soft scrim of [scrim] sits on top, which also carries the effect where blur is not available.
 */
@Composable
fun Modifier.progressiveEdgeBlur(top: Dp, bottom: Dp, scrim: Color, maxRadius: Dp = 24.dp): Modifier {
    val blurred = if (LocalBlurEnabled.current) {
        this.blur {
            val height = size.height
            if (height > top + bottom) {
                blurRadiusSpec = BlurRadiusSpec.verticalGradient(
                    buildList {
                        add(BlurStop(0f, if (top > 0.dp) maxRadius else 0.dp))
                        add(BlurStop(top / height, 0.dp))
                        add(BlurStop(1f - bottom / height, 0.dp))
                        add(BlurStop(1f, if (bottom > 0.dp) maxRadius else 0.dp))
                    },
                )
            }
        }
    } else {
        this
    }
    return blurred.drawWithContent {
        drawContent()
        val topPx = top.toPx()
        val bottomPx = bottom.toPx()
        if (topPx > 0f) {
            drawRect(
                Brush.verticalGradient(listOf(scrim.copy(alpha = 0.85f), scrim.copy(alpha = 0f)), 0f, topPx),
                size = Size(size.width, topPx),
            )
        }
        if (bottomPx > 0f) {
            drawRect(
                Brush.verticalGradient(
                    listOf(scrim.copy(alpha = 0f), scrim.copy(alpha = 0.85f)),
                    size.height - bottomPx,
                    size.height,
                ),
                topLeft = Offset(0f, size.height - bottomPx),
                size = Size(size.width, bottomPx),
            )
        }
    }
}

@Language("AGSL")
private const val RIPPLE_SHADER = """
    uniform shader inputShader;
    uniform float2 uOrigin;
    uniform float uTime;
    uniform float uAmplitude;
    uniform float uFrequency;
    uniform float uDecay;
    uniform float uSpeed;

    half4 main(float2 pos) {
        float2 away = pos - uOrigin;
        float distance = max(length(away), 0.001);
        float time = max(0.0, uTime - distance / uSpeed);
        float wave1 = uAmplitude * sin(uFrequency * time) * exp(-uDecay * time);
        float subTime = max(0.0, time - 0.22);
        float wave2 = uAmplitude * 0.55 * sin(uFrequency * 1.15 * subTime) * exp(-uDecay * 0.8 * subTime);
        float wave = wave1 + wave2;
        float highlight = 0.12 * wave / max(1.0, uAmplitude);
        half4 color = inputShader.eval(pos + wave * away / distance);
        return color + half4(highlight, highlight, highlight, 0.0) * color.a;
    }
"""

private const val RIPPLE_SECONDS = 1.8f

/** Sends one liquid wave up from the toolbar button each time [trigger] goes up. Android 13 and newer. */
fun Modifier.liquidRipple(trigger: Int): Modifier = composed {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@composed Modifier
    val time = remember { Animatable(0f) }
    val shader = remember { RuntimeShader(RIPPLE_SHADER) }
    val density = LocalDensity.current.density
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            time.snapTo(0f)
            time.animateTo(RIPPLE_SECONDS, tween((RIPPLE_SECONDS * 1000).toInt(), easing = LinearEasing))
            time.snapTo(0f)
        }
    }
    Modifier.graphicsLayer {
        val now = time.value
        renderEffect = if (now > 0f && now < RIPPLE_SECONDS) {
            shader.setFloatUniform("uOrigin", size.width * 0.82f, size.height - 72f * density)
            shader.setFloatUniform("uTime", now)
            shader.setFloatUniform("uAmplitude", 16f * density)
            shader.setFloatUniform("uFrequency", 12f)
            shader.setFloatUniform("uDecay", 5f)
            shader.setFloatUniform("uSpeed", 1100f * density)
            RenderEffect.createRuntimeShaderEffect(shader, "inputShader").asComposeRenderEffect()
        } else {
            null
        }
    }
}
