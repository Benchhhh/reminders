package com.bence.remindme

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bence.remindme.ui.RemindMeApp
import com.bence.remindme.ui.RemindMeTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RemindMeTheme {
                RemindMeApp(app = application as RemindMeApplication)
            }
        }
    }
}
