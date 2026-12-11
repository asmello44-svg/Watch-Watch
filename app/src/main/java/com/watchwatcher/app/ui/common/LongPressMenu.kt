package com.watchwatcher.app.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** One entry of a long-press menu. Disabled entries show a state ("Already on your Wanted list"). */
data class MenuAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Wraps a card so a tap opens it and a long press shows [actions] where the finger is, with a
 * small buzz. The card inside shouldn't be clickable itself.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LongPressMenuBox(
    title: String,
    actions: List<MenuAction>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    content: @Composable () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var everOpened by remember { mutableStateOf(false) }
    // Where the menu opens. Set at the long press, from the finger's position and the card's size,
    // which are noted without being watched: a card doesn't rebuild at every touch or resize.
    var menuAt by remember { mutableStateOf(DpOffset.Zero) }
    val noted = remember { Noted() }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    Box(
        modifier
            .onSizeChanged { noted.size = it }
            // Note where the finger went down (without consuming anything) to open the menu there.
            .pointerInput(Unit) {
                awaitEachGesture { noted.pressAt = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
            }
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = if (actions.isEmpty()) null else {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        // A dropdown is placed below its anchor; shift it up to the press point. Its x
                        // offset counts from the anchor's start edge, which is the right edge in
                        // right-to-left languages, while touch positions always count from the left.
                        val x = if (layoutDirection == LayoutDirection.Rtl) noted.size.width - noted.pressAt.x else noted.pressAt.x
                        menuAt = with(density) { DpOffset(x.toDp(), (noted.pressAt.y - noted.size.height).toDp()) }
                        open = true
                        everOpened = true
                    }
                },
                onLongClickLabel = if (actions.isEmpty()) null else "More actions",
            ),
    ) {
        content()
        // The menu is only built once it has been opened: a list of cards carries no hidden menus.
        if (everOpened) Menu(title, actions, expanded = open && LocalTabInView.current, offset = menuAt) { open = false }
    }
}

/** Plain notes about the card, read only when the menu opens. */
private class Noted {
    var pressAt = Offset.Zero
    var size = IntSize.Zero
}

@Composable
private fun Menu(title: String, actions: List<MenuAction>, expanded: Boolean, offset: DpOffset, close: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = close, offset = offset, shape = MaterialTheme.shapes.large) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider()
        actions.forEach { a ->
            val tint = if (a.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            DropdownMenuItem(
                text = { Text(a.label) },
                leadingIcon = { Icon(a.icon, null) },
                enabled = a.enabled,
                onClick = { close(); a.onClick() },
                colors = MenuDefaults.itemColors(textColor = tint, leadingIconColor = tint),
            )
        }
    }
}
