package com.nightly.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

data class ToolbarItem(
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
    val label: String,
    val badge: String? = null,
)

data class ToolbarFab(@DrawableRes val icon: Int, val label: String, val busy: Boolean = false, val onClick: () -> Unit)

/**
 * The floating navigation bar, with a button beside it that changes with the page. The selected page opens up to
 * show its name. The room for that is the same for every page, so the bar and the button stay where they are.
 */
@Composable
fun NightlyFloatingToolbar(
    items: List<ToolbarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    fab: ToolbarFab,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    // Labels are dropped at large font sizes, where they would not fit.
    val showLabel = LocalDensity.current.fontScale <= 1.25f
    val labelStyle = MaterialTheme.typography.labelLargeEmphasized
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelRoom = if (showLabel) {
        val widest = remember(items.map { it.label }, labelStyle, density) {
            with(density) { items.maxOf { measurer.measure(it.label, labelStyle, maxLines = 1).size.width }.toDp() }
        }
        // Narrow phones have this much left after the margins, the icons and the button.
        (widest + LabelGap + 4.dp).coerceAtMost(LocalWindowInfo.current.containerDpSize.width - 264.dp)
    } else {
        0.dp
    }
    val openness = items.indices.map { index ->
        animateFloatAsState(if (index == selectedIndex) 1f else 0f, motion.defaultSpatialSpec(), label = "open")
    }

    HorizontalFloatingToolbar(
        expanded = true,
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(
                onClick = {
                    HapticUtil.tap(view)
                    fab.onClick()
                },
                containerColor = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
            ) {
                AnimatedContent(
                    targetState = if (fab.busy) null else fab.icon,
                    transitionSpec = {
                        (fadeIn() + scaleIn(motion.fastSpatialSpec(), 0.5f)) togetherWith (fadeOut() + scaleOut())
                    },
                    label = "fab",
                ) { icon ->
                    if (icon == null) {
                        LoadingIndicator(Modifier.size(36.dp), color = colors.onTertiaryContainer)
                    } else {
                        Icon(painterResource(icon), fab.label, Modifier.size(26.dp))
                    }
                }
            }
        },
        modifier = modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(
            toolbarContainerColor = colors.primaryContainer,
            toolbarContentColor = colors.onPrimaryContainer,
        ),
    ) {
        Layout(
            modifier = Modifier
                .width(ItemSize * items.size + ItemGap * (items.size - 1) + labelRoom)
                .height(ItemSize)
                .selectableGroup(),
            content = {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val container by animateColorAsState(
                        if (selected) colors.primary else colors.primaryContainer,
                        motion.defaultEffectsSpec(),
                        label = "container",
                    )
                    val content by animateColorAsState(
                        if (selected) colors.onPrimary else colors.onPrimaryContainer,
                        motion.defaultEffectsSpec(),
                        label = "content",
                    )
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(container)
                            .selectable(selected, role = Role.Tab) {
                                HapticUtil.tap(view)
                                onSelect(index)
                            }
                            .semantics { contentDescription = listOfNotNull(item.label, item.badge).joinToString(", ") },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Box {
                            Icon(
                                painterResource(if (selected) item.selectedIcon else item.icon),
                                null,
                                Modifier.size(24.dp),
                                tint = content,
                            )
                            if (item.badge != null) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(3.dp, (-3).dp)
                                        .size(10.dp)
                                        .background(colors.error, CircleShape),
                                )
                            }
                        }
                        if (showLabel) {
                            Text(
                                item.label,
                                Modifier
                                    .clearAndSetSemantics {}
                                    .openTo { openness[index].value.coerceIn(0f, 1f) }
                                    .padding(start = LabelGap),
                                style = labelStyle,
                                color = content,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val gap = ItemGap.roundToPx()
            val closed = ItemSize.roundToPx()
            val spare = constraints.maxWidth - closed * measurables.size - gap * (measurables.size - 1)
            // The springs can overshoot. Sharing out a fixed amount keeps that from changing the size of the bar.
            val shares = openness.map { it.value.coerceAtLeast(0f) }
            val sum = shares.sum().coerceAtLeast(0.001f)
            var used = 0f
            val edges = shares.map { share ->
                val start = used
                used += spare * share / sum
                start.roundToInt() to used.roundToInt()
            }
            val placeables = measurables.mapIndexed { index, measurable ->
                measurable.measure(Constraints.fixed(closed + edges[index].second - edges[index].first, closed))
            }
            layout(constraints.maxWidth, closed) {
                placeables.forEachIndexed { index, placeable ->
                    placeable.placeRelative((closed + gap) * index + edges[index].first, 0)
                }
            }
        }
    }
}

private val ItemSize = 48.dp
private val ItemGap = 4.dp
private val LabelGap = 8.dp

/** Takes up only part of its width and fades along with it. */
private fun Modifier.openTo(fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val open = fraction()
    layout((placeable.width * open).roundToInt(), placeable.height) {
        placeable.placeRelativeWithLayer(0, 0) { alpha = open }
    }
}
