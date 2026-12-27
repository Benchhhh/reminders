package com.material.reminder.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.material.reminder.RemindMeApplication
import com.material.reminder.ui.ListDot
import com.material.reminder.ui.RemindMeTheme

/**
 * Widget settings screen. Launched by the launcher right after the widget is picked
 * (finishing with RESULT_OK commits the placement) and again from a placed widget's
 * long-press popup ("Settings") for editing. Every choice saves and refreshes the
 * home-screen widget on the spot; the button closes the screen.
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras
            ?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        // Cancel unless the user confirms, so backing out leaves no half-configured instance.
        setResult(RESULT_CANCELED)
        setContent {
            RemindMeTheme {
                // Explicit M3 background: the platform window background does not carry the
                // dynamic palette, so without this the page floats on the plain window tint.
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    WidgetConfigScreen(appWidgetId, onConfirm = { finish() })
                }
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(appWidgetId: Int, onConfirm: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { WidgetData.prefs(context) }
    var mode by remember { mutableStateOf(WidgetData.modeOf(prefs, appWidgetId)) }
    var density by remember { mutableStateOf(WidgetData.densityOf(prefs, appWidgetId)) }
    var listId by remember { mutableStateOf(WidgetData.listOf(prefs, appWidgetId)) }

    // Every choice is saved and repainted on the spot, including while the instance is
    // still being placed. Two repaint paths run together:
    //  - requestPlacement: the WorkManager ladder (10s/60s/180s/600s). A just-placed
    //    instance only becomes updatable once the launcher commits the cell, which the
    //    config process cannot see — the ladder covers that window.
    //  - request: the ordinary update broadcast. Editing a PLACED widget (long-press
    //    → Settings) needs an immediate repaint; the placement ladder's 10-second first
    //    attempt is the entire coverage there, which reads as a dead UI.
    fun apply(m: WidgetMode, d: WidgetDensity, l: Long) {
        WidgetData.save(prefs, appWidgetId, m, d, l)
        WidgetRefresh.request(context)
        WidgetRefresh.requestPlacement(context, appWidgetId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // Keep clear of the status bar/cutout so the title never clips into the shade.
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Widget settings", style = MaterialTheme.typography.headlineSmall)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Show", style = MaterialTheme.typography.titleSmall)
            PillRow(
                options = listOf(
                    WidgetMode.TODAY to "Today",
                    WidgetMode.UPCOMING to "Upcoming",
                    WidgetMode.TODO to "To Do",
                    WidgetMode.LIST to "List",
                ),
                selected = mode,
                onSelect = { mode = it; apply(it, density, listId) },
            )
        }

        if (mode == WidgetMode.LIST) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("List", style = MaterialTheme.typography.titleSmall)
                val app = context.applicationContext as RemindMeApplication
                val lists by app.repository.observeLists().collectAsState(initial = emptyList())
                if (lists.isEmpty()) {
                    Text("No lists yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    // A saved list can be deleted while the instance keeps its settings;
                    // adopt the first list outside composition — writing state during
                    // composition is a recomposition-loop hazard.
                    val valid = lists.any { it.id == listId }
                    LaunchedEffect(lists, listId) {
                        if (!valid) listId = lists.first().id
                    }
                    val chosen = if (valid) listId else lists.first().id
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        lists.forEach { l ->
                            Pill(
                                selected = l.id == chosen,
                                onClick = { listId = l.id; apply(mode, density, l.id) },
                                label = l.name,
                                leading = { ListDot(l.colorIndex) },
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Row style", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StyleCard(
                    label = "Comfort",
                    selected = density == WidgetDensity.COMFORT,
                    onClick = { density = WidgetDensity.COMFORT; apply(mode, density, listId) },
                    modifier = Modifier.weight(1f),
                ) { ComfortPreview() }
                StyleCard(
                    label = "Compact",
                    selected = density == WidgetDensity.COMPACT,
                    onClick = { density = WidgetDensity.COMPACT; apply(mode, density, listId) },
                    modifier = Modifier.weight(1f),
                ) { CompactPreview() }
            }
            Text(
                if (density == WidgetDensity.COMFORT) "Rows can use two lines, with the due time below the title."
                else "Rows stay on one line, so the widget fits more tasks.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Button(
            onClick = {
                WidgetData.save(prefs, appWidgetId, mode, density, listId)
                WidgetRefresh.request(context)
                WidgetRefresh.requestPlacement(context, appWidgetId)
                val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                (context as? Activity)?.apply {
                    setResult(Activity.RESULT_OK, result)
                    onConfirm()
                } ?: onConfirm()
            },
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
        ) {
            Text("Done", style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** One horizontally scrollable row of large pill buttons. */
@Composable
private fun <T> PillRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        options.forEach { (value, label) ->
            Pill(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = label,
            )
        }
    }
}

/** Big fully-rounded option button; optionally with a leading icon (list dot). */
@Composable
private fun Pill(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    leading: (@Composable () -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surface,
        border = if (selected) null
        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            leading?.invoke()
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Tappable option card showing a miniature of the row style it selects. */
@Composable
private fun StyleCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(116.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
            )
            preview()
        }
    }
}

/** Fake checkbox circle shared by the row-style previews. */
@Composable
private fun PreviewCheck() {
    Box(
        Modifier
            .size(16.dp)
            .border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
    )
}

@Composable
private fun ComfortPreview() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PreviewCheck()
        Column {
            Text(
                "Pay electricity bill",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Fri Dec 25",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CompactPreview() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PreviewCheck()
        Text(
            "Pay electricity bill",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "Dec 25",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
