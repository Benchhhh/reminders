package com.bence.remindme.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The add FAB that unfolds upward into two pill actions (new group / new reminder).
 * All motion comes from the Expressive [MaterialTheme.motionScheme] so the chips
 * spring in cascading rather than cross-fading.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpeedDialFab(onNewGroup: () -> Unit, onNewReminder: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme

    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
        LargeFloatingActionButton(onClick = { open = !open }) {
            val rotation by animateFloatAsState(
                targetValue = if (open) 90f else 0f,
                animationSpec = motion.fastEffectsSpec(),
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
        tonalElevation = 3.dp,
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
