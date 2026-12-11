package com.material.reminder.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.material.reminder.MainActivity
import com.material.reminder.RemindMeApplication
import com.material.reminder.ui.repeatSuffix
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Glance home-screen widget: next few pending reminders, tap opens the app. */
class ReminderWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = (context.applicationContext as RemindMeApplication).repository
        val upcoming = repo.upcomingSnapshot(MAX_ROWS)
        val labels = upcoming.map { r ->
            val at = r.nextTriggerAt ?: return@map r.title
            "${format(at)}  ${r.title}" + repeatSuffix(r.repeat, r.repeatAnchor)
        }

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .clickable(actionStartActivity<MainActivity>()),
            ) {
                Text(
                    "RemindMe",
                    style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                )
                if (labels.isEmpty()) {
                    Text("Nothing coming up", style = TextStyle(fontSize = 12.sp))
                } else {
                    labels.forEach { Text(it, maxLines = 1, style = TextStyle(fontSize = 12.sp)) }
                }
            }
        }
    }

    private fun format(millis: Long): String = DateTimeFormatter
        .ofPattern("EEE HH:mm")
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

    companion object {
        private const val MAX_ROWS = 4

        /** Repaint every placed instance. */
        suspend fun updateAll(context: Context) {
            val manager = GlanceAppWidgetManager(context)
            manager.getGlanceIds(ReminderWidget::class.java)
                .forEach { ReminderWidget().update(context, it) }
        }
    }
}

class ReminderWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReminderWidget()
}
