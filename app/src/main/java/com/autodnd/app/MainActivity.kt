package com.autodnd.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.autodnd.app.schedule.AlarmScheduler
import com.autodnd.app.schedule.ReconcileWorker
import com.autodnd.app.ui.AppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Arm the periodic safety-net reconciler + apply whatever state should
        // be in effect right now (e.g. we rebooted mid-class). Fire-and-forget.
        ReconcileWorker.enqueuePeriodic(applicationContext)
        AlarmScheduler.reconcileAsync(applicationContext)
        setContent {
            MaterialTheme {
                Surface {
                    AppRoot()
                }
            }
        }
    }
}
