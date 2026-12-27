package com.material.reminder.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingActionButtonMenuScope
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.material.reminder.ui.list.AddSegment
import kotlin.math.roundToInt

/**
 * The add button paired with the Material 3 Expressive [FloatingActionButtonMenu]:
 * all three actions share one system-driven staggered spring entrance, so motion
 * stays identical between them. The button itself keeps its pre-menu character at a
 * constant size: a soft squircle at rest spring-morphs into a circle of the same
 * size, the Add/Close glyph rotates 90°, and neither state re-tints the container.
 * The menu adds its own 16 dp horizontal + 16 dp under-the-button insets on top of
 * the scaffold's, which float the button out of the search pill's line; an offset
 * cancels them (calibrated at 3.0 density against uiautomator bounds). Right-handed:
 * x +16 dp puts the button's RIGHT edge on the pill's right edge. Left-handed:
 * x −16 dp mirrors it — the button's LEFT edge on the pill's LEFT line (16 dp inset),
 * not on the bare bezel: flush-to-edge read as "off the screen". y +16 dp
 * drops the slot so its bottom sits on the same line as the pill's bottom (16 dp
 * above the content bottom).
 * offset, not negative padding: animating negative padding is a hard crash.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpeedDialFab(
    onNewGroup: () -> Unit,
    onNewReminder: () -> Unit,
    onSettings: () -> Unit,
    leftHanded: Boolean = false,
    /** Hoisted: inline mode's + segment toggles this same dial from inside the bar. */
    expanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
    /** False in inline mode: keeps the 96 dp button SLOT (menu geometry unchanged)
     *  but paints nothing — the bar's + segment is the visible control. */
    buttonVisible: Boolean = true,
    /** Wide (tablet/desktop) layouts: the visible button is the compact 48 dp
     *  circle — same size, tonal pair, morph and press as the list pages' inline
     *  add segment — instead of the 96 dp large FAB. The ±16 dp phone offsets would
     *  push the small button flush to the screen edge, so compact keeps the
     *  scaffold's own 16 dp inset. */
    compactButton: Boolean = false,
) {
    val open = expanded
    FloatingActionButtonMenu(
        expanded = open,
        horizontalAlignment = if (leftHanded) Alignment.Start else Alignment.End,
        modifier = Modifier.offset(
            x = if (compactButton) 0.dp else if (leftHanded) (-16).dp else 16.dp,
            y = 16.dp,
        ),
        button = {
            if (!buttonVisible) {
                // Empty, click-through slot: the menu stacks buttonHeight + 16 dp above
                // the slot bottom, so the HEIGHT doubles as the menu-gap dial. The +
                // segment's line is 52 dp (→17 dp visible air); 46 dp pulls the items
                // a further third of that gap down, snug above the bar. Width stays
                // 96 dp: the end-alignment calibration rides on it.
                Spacer(Modifier.size(width = 96.dp, height = 46.dp))
            } else if (compactButton) {
                // The compact dial trigger IS the inline segment: Add↔Close glyph,
                // 90° rotation, 0.96 press — identical character to the list pages'
                // add button (AddSegment), just driving the same speed dial.
                AddSegment(
                    open = open,
                    onClick = { onExpandedChange(!open) },
                    modifier = Modifier.size(48.dp),
                )
            } else {
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val morph by animateFloatAsState(
                targetValue = if (open) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                label = "fab-shape-morph",
            )
            val pressScale by animateFloatAsState(
                targetValue = if (pressed) 0.88f else 1f,
                animationSpec = spring(dampingRatio = 0.6f),
                label = "fab-press-scale",
            )
            LargeFloatingActionButton(
                onClick = { onExpandedChange(!open) },
                modifier = Modifier.graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
                // Shape morph: soft squircle at rest → full circle when the dial is open,
                // on a bouncy spring; pressing the FAB squashes it slightly.
                shape = RoundedCornerShape(percent = (28 + 22 * morph).roundToInt().coerceIn(20, 50)),
                interactionSource = interactionSource,
            ) {
                val rotation by animateFloatAsState(
                    targetValue = if (open) 90f else 0f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                    label = "fab-icon-rotation",
                )
                Icon(
                    imageVector = if (open) Icons.Rounded.Close else Icons.Rounded.Add,
                    contentDescription = if (open) "Close" else "Add",
                    modifier = Modifier.graphicsLayer { rotationZ = rotation },
                )
            }
            }
        },
    ) {
        FabEdgeItem("Settings", Icons.Rounded.Settings, leftHanded) {
            onExpandedChange(false)
            onSettings()
        }
        FabEdgeItem("New list", Icons.AutoMirrored.Rounded.List, leftHanded) {
            onExpandedChange(false)
            onNewGroup()
        }
        FabEdgeItem("New reminder", Icons.Rounded.DateRange, leftHanded) {
            onExpandedChange(false)
            onNewReminder()
        }
    }
}

/**
 * Menu item with the glyph pushed to the screen-edge side of the pill, so all three
 * icons form one column aligned to the edge the dial sits on — the stock item puts
 * the icon first (leading), where it drifts with each label's length. The component
 * hard-codes [icon][label] order, so the leading slot is left empty and the whole
 * mirrored row rides in the label slot; stagger and width expansion stay untouched.
 */
@Composable
private fun FloatingActionButtonMenuScope.FabEdgeItem(
    label: String,
    glyph: androidx.compose.ui.graphics.vector.ImageVector,
    leftHanded: Boolean,
    onClick: () -> Unit,
) {
    FloatingActionButtonMenuItem(
        onClick = onClick,
        icon = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (leftHanded) {
                    Icon(glyph, null)
                    Spacer(Modifier.width(20.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(label, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(20.dp))
                    Icon(glyph, null)
                }
            }
        },
    )
}
