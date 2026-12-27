package com.nightly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.math.absoluteValue

private val AvatarColors = listOf(
    Color(0xFFFFD8E4) to Color(0xFF6B1136),
    Color(0xFFD3E4FF) to Color(0xFF0B3A6E),
    Color(0xFFC9F0D8) to Color(0xFF0B4A2B),
    Color(0xFFFFE0B8) to Color(0xFF5E3300),
    Color(0xFFE4DEFF) to Color(0xFF3B2A86),
    Color(0xFFBDEDF0) to Color(0xFF00474C),
)

/** Google links to a tiny version of the picture. The size at the end of the address can be changed. */
internal fun sharpPicture(url: String): String =
    if ("googleusercontent.com/" in url) url.replace(Regex("=s\\d+-c$"), "=s512-c") else url

/** Profile picture, or the first letter of the name on a colour that always belongs to that person. */
@Composable
fun Avatar(
    name: String,
    url: String?,
    colorKey: String,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    shape: Shape = CircleShape,
) {
    val (container, content) = AvatarColors[colorKey.hashCode().absoluteValue % AvatarColors.size]
    Box(modifier.size(size).clip(shape).background(container), contentAlignment = Alignment.Center) {
        Text(
            name.trim().take(1).uppercase(),
            style = when {
                size >= 96.dp -> MaterialTheme.typography.displayMediumEmphasized
                size >= 48.dp -> MaterialTheme.typography.titleLargeEmphasized
                else -> MaterialTheme.typography.titleMediumEmphasized
            },
            color = content,
        )
        if (url != null) {
            // Drawn over the letter, so the letter stays when the picture cannot be loaded.
            AsyncImage(sharpPicture(url), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
