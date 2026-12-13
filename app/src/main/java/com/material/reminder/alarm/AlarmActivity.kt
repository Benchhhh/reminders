package com.material.reminder.alarm

import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.material.reminder.RemindMeApplication
import com.material.reminder.data.Reminder
import com.material.reminder.notifications.Notifier
import com.material.reminder.notifications.ReminderReceiver
import com.material.reminder.ui.RemindMeTheme

/**
 * Full-screen urgent alarm — the Clock-app experience: launched by the urgent
 * notification's full-screen intent, it wakes the screen and shows over the
 * keyguard (manifest showWhenLocked/turnScreenOn), rings the default alarm
 * loop on the alarm stream, and offers Stop / Mark as complete.
 *
 * The system only launches full-screen intents for the user-granted
 * alarm-clock app (Android 14+ role, Settings → "Alarm clock app"). Without
 * the role this activity is simply never started and the heads-up path stands.
 */
class AlarmActivity : ComponentActivity() {

    private var ringtone: MediaPlayer? = null
    private var reminderId = -1L
    private var choseAction = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        reminderId = intent.getLongExtra(ReminderReceiver.EXTRA_ID, -1L)
        if (reminderId < 0) {
            finish()
            return
        }
        // Back behaves like the Clock app's dismiss: silence and fall through to
        // the persistent live notification — never a silent vanish.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = stopToLive()
            },
        )
        setContent { AlarmContent() }
        startRing()
    }

    @Composable
    private fun AlarmContent() {
        val app = application as RemindMeApplication
        RemindMeTheme {
            var reminder by remember { mutableStateOf<Reminder?>(null) }
            LaunchedEffect(Unit) {
                val r = app.repository.reminderById(reminderId)
                if (r == null || r.done) finish() else reminder = r
            }
            val r = reminder ?: return@RemindMeTheme
            Surface(color = MaterialTheme.colorScheme.inverseSurface) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        r.title,
                        style = MaterialTheme.typography.displaySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                    )
                    if (r.notes.isNotBlank()) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            r.notes,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                        )
                    }
                    Spacer(Modifier.height(44.dp))
                    // One connected button group, full width: X stops (falls
                    // through to the live notification), the RoundCheckbox-style
                    // check completes the reminder.
                    ButtonGroup(
                        overflowIndicator = {},
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        customItem(
                            buttonGroupContent = {
                                Button(
                                    onClick = { stopToLive() },
                                    modifier = Modifier.weight(1f).height(72.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Stop",
                                        modifier = Modifier.size(40.dp),
                                    )
                                }
                            },
                            menuContent = {},
                        )
                        customItem(
                            buttonGroupContent = {
                                FilledTonalButton(
                                    onClick = { complete() },
                                    modifier = Modifier.weight(1f).height(72.dp),
                                ) {
                                    AlarmCheck()
                                }
                            },
                            menuContent = {},
                        )
                    }
                }
            }
        }
    }

    /** The SAME check stroke as ui.RoundCheckbox, drawn statically at alarm size. */
    @Composable
    private fun AlarmCheck() {
        val color = MaterialTheme.colorScheme.onSecondaryContainer
        Box(
            Modifier
                .size(48.dp)
                .drawWithCache {
                    val path = Path().apply {
                        moveTo(size.width * 0.20f, size.height * 0.52f)
                        lineTo(size.width * 0.40f, size.height * 0.69f)
                        lineTo(size.width * 0.80f, size.height * 0.31f)
                    }
                    onDrawWithContent {
                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(
                                width = size.width * 0.09f,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                },
        )
    }

    /** Complete through the SAME receiver path as the live notification button. */
    private fun complete() {
        choseAction = true
        fire(ReminderReceiver.ACTION_URGENT_COMPLETE)
        finish()
    }

    /** Silence, cancel the fire card, hand off to the persistent live notification. */
    private fun stopToLive() {
        choseAction = true
        Notifier.dismiss(this, reminderId)
        fire(ReminderReceiver.ACTION_URGENT_DISMISSED)
        finish()
    }

    private fun fire(action: String) {
        sendBroadcast(
            Intent(this, ReminderReceiver::class.java)
                .setAction(action)
                .putExtra(ReminderReceiver.EXTRA_ID, reminderId),
        )
    }

    private fun startRing() {
        if (ringtone != null) return
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: return
        runCatching {
            ringtone = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(this@AlarmActivity, uri)
                isLooping = true
                prepare()
                start()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!choseAction) runCatching { ringtone?.start() }
    }

    override fun onStop() {
        super.onStop()
        // Covered, not chosen: pause; returning to the alarm resumes the ring.
        if (!choseAction) runCatching { ringtone?.pause() }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { ringtone?.stop() }
        ringtone?.release()
        ringtone = null
    }
}
