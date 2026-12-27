package com.nightly.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

data class ToolbarItem(
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
    val label: String,
    val badge: String? = null,
)

data class ToolbarFab(@DrawableRes val icon: Int, val label: String, val busy: Boolean = false, val onClick: () -> Unit)

/**
 * The floating navigation bar, with a button beside it that changes with the page. Every page has the same
 * amount of room, so the bar stays where it is when the page changes.
 *
 * @param position the page on screen, with a fraction while it is being swiped
 */
@Composable
fun NightlyFloatingToolbar(
    items: List<ToolbarItem>,
    position: () -> Float,
    onSelect: (Int) -> Unit,
    fab: ToolbarFab,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    // Labels are dropped at large font sizes, where they would not fit.
    val showLabel = LocalDensity.current.fontScale <= 1.25f
    val selectedIndex by remember(position) { derivedStateOf { position().roundToInt() } }
    // What is left on narrow phones after the margins, the bar's own padding and the button.
    val slot = ((LocalWindowInfo.current.containerDpSize.width - 120.dp) / items.size).coerceIn(48.dp, 92.dp)
    // With a label, the pill sits behind the icon only, so a long label is never cut off by its round ends.
    val pill = if (showLabel) DpSize(56.dp, 30.dp) else DpSize(slot, 48.dp)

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
        Box {
            // Follows the finger. It is the only thing in the bar that moves.
            Box(
                Modifier
                    .offset { IntOffset((slot.toPx() * position() + (slot - pill.width).toPx() / 2).roundToInt(), 0) }
                    .size(pill)
                    .background(colors.primary, CircleShape),
            )
            Row(Modifier.selectableGroup()) {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val content by animateColorAsState(
                        if (selected) colors.onPrimary else colors.onPrimaryContainer,
                        motion.fastEffectsSpec(),
                        label = "content",
                    )
                    Column(
                        modifier = Modifier
                            .size(slot, 48.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .selectable(selected, role = Role.Tab) {
                                HapticUtil.tap(view)
                                onSelect(index)
                            }
                            .semantics { contentDescription = listOfNotNull(item.label, item.badge).joinToString(", ") },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.height(pill.height), contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(if (selected) item.selectedIcon else item.icon),
                                null,
                                Modifier.size(24.dp),
                                tint = content,
                            )
                            if (item.badge != null) {
                                Box(
                                    Modifier
                                        .align(Alignment.Center)
                                        .offset(11.dp, (-9).dp)
                                        .size(10.dp)
                                        .background(colors.error, CircleShape),
                                )
                            }
                        }
                        if (showLabel) {
                            Text(
                                item.label,
                                Modifier.padding(top = 1.dp),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
                                color = colors.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
