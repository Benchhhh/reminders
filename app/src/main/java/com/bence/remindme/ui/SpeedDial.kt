package com.bence.remindme.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.roundToInt

/**
 * The add FAB that unfolds upward into two pill actions (new group / new reminder).
 * All motion comes from the Expressive [MaterialTheme.motionScheme] so the chips
 * spring in cascading rather than cross-fading.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpeedDialFab(onNewGroup: () -> Unit, onNewReminder: () -> Unit, onSettings: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme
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

    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(
            visible = open,
            label = "speed-dial-settings",
            enter = slideInVertically(motion.slowSpatialSpec<IntOffset>()) { it } +
                fadeIn(motion.fastEffectsSpec()) +
                scaleIn(motion.fastEffectsSpec(), initialScale = 0.85f),
            exit = fadeOut(motion.fastEffectsSpec()) +
                slideOutVertically(motion.fastSpatialSpec<IntOffset>()) { it },
        ) {
            SpeedDialItem(Icons.Rounded.Settings, "Settings") {
                open = false
                onSettings()
            }
        }
        AnimatedVisibility(
            visible = open,
            label = "speed-dial-group",
            enter = slideInVertically(motion.slowSpatialSpec<IntOffset>()) { it } +
                fadeIn(motion.fastEffectsSpec()) +
                scaleIn(motion.fastEffectsSpec(), initialScale = 0.85f),
            exit = fadeOut(motion.fastEffectsSpec()) +
                slideOutVertically(motion.fastSpatialSpec<IntOffset>()) { it },
        ) {
            SpeedDialItem(Icons.AutoMirrored.Rounded.List, "New group") {
                open = false
                onNewGroup()
            }
        }
        AnimatedVisibility(
            visible = open,
            label = "speed-dial-reminder",
            enter = slideInVertically(motion.fastSpatialSpec<IntOffset>()) { it } +
                fadeIn(motion.fastEffectsSpec()) +
                scaleIn(motion.fastEffectsSpec(), initialScale = 0.85f),
            exit = fadeOut(motion.fastEffectsSpec()) +
                slideOutVertically(motion.fastSpatialSpec<IntOffset>()) { it },
        ) {
            SpeedDialItem(Icons.Rounded.DateRange, "New reminder") {
                open = false
                onNewReminder()
            }
        }
        LargeFloatingActionButton(
            onClick = { open = !open },
            modifier = Modifier.graphicsLayer {
                val s = pressScale * (1f + 0.07f * morph)
                scaleX = s
                scaleY = s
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
}

@Composable
private fun SpeedDialItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
