package com.material.reminder.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * What the tick on a row's checkbox means: a plain completion ([Complete]), or a
 * Completed row moving to Deleted ([MoveToDeleted]) — the same filled square the
 * Deleted section's checkbox draws, so the gesture reads as "this row moves".
 */
enum class RowCheckState { Complete, MoveToDeleted }

/**
 * Expressive checkbox: a big rounded box that springs into a filled circle while the
 * checkmark strokes itself in, with a bounce on every toggle. Keeps [Role.Checkbox]
 * semantics so accessibility is unchanged from the stock [androidx.compose.material3.Checkbox].
 */
@Composable
fun RoundCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    state: RowCheckState = RowCheckState.Complete,
) {
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = 800f),
        label = "checkbox-check-draw",
    )
    val corner by animateDpAsState(
        targetValue = if (!checked) 8.dp
        else if (state == RowCheckState.MoveToDeleted) 6.dp
        else 14.dp,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = 800f),
        label = "checkbox-corner-morph",
    )
    val fillColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = 800f),
        label = "checkbox-fill",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = 800f),
        label = "checkbox-border",
    )

    // One-shot squash on each toggle (not on first composition).
    val bounce = remember { Animatable(1f) }
    var hasToggled by remember { mutableStateOf(false) }
    LaunchedEffect(checked) {
        if (hasToggled) {
            bounce.snapTo(0.8f)
            bounce.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 650f))
        } else {
            hasToggled = true
        }
    }

    val checkColor = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = Modifier
            // 48dp = Material/WCAG minimum touch target; this is the primary
            // complete-reminder control, so it gets the full box.
            .size(48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                }
                // The check draws OVER the shape children. drawWithCache builds the
                // path + dash length once per size instead of allocating a fresh
                // Path/PathMeasure every frame (GC pressure when several checkboxes
                // animate in one list).
                .drawWithCache {
                    // Material check proportions, optically centred in the disc: the
                    // stroke bbox sits dead-centre and both arms have equal reach class
                    // (1:2.1), so neither end crowds the rounded corner it points at.
                    val path = Path().apply {
                        moveTo(size.width * 0.20f, size.height * 0.52f)
                        lineTo(size.width * 0.40f, size.height * 0.69f)
                        lineTo(size.width * 0.80f, size.height * 0.31f)
                    }
                    val length = PathMeasure().apply { setPath(path, false) }.length
                    val strokeW = size.width * 0.09f
                    onDrawWithContent {
                        drawContent()
                        // The move-to-Deleted tick draws no checkmark: its filled square IS
                        // the mark (the Deleted section's own check is exactly that shape).
                        if (progress > 0f && state != RowCheckState.MoveToDeleted) {
                            drawPath(
                                path = path,
                                color = checkColor,
                                style = Stroke(
                                    width = strokeW,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                    // Dash-phase trick: the check "draws itself" as progress goes 0→1.
                                    pathEffect = PathEffect.dashPathEffect(
                                        floatArrayOf(length, length),
                                        (length * (1f - progress)).coerceAtLeast(0f),
                                    ),
                                ),
                            )
                        }
                    }
                },
        ) {
            val shape = RoundedCornerShape(corner)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(fillColor, shape)
                    .border(2.dp, borderColor, shape),
            )
        }
    }
}
