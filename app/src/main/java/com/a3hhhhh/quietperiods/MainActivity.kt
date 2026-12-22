package com.a3hhhhh.quietperiods

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import com.a3hhhhh.quietperiods.schedule.AlarmScheduler
import com.a3hhhhh.quietperiods.schedule.ReconcileWorker
import com.a3hhhhh.quietperiods.ui.AppRoot
import com.a3hhhhh.quietperiods.ui.QuietPeriodsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Arm the periodic safety-net reconciler + apply whatever state should
        // be in effect right now (e.g. we rebooted mid-class). Fire-and-forget.
        ReconcileWorker.enqueuePeriodic(applicationContext)
        AlarmScheduler.reconcileAsync(applicationContext)
        setContent {
            QuietPeriodsTheme {
                Surface {
                    AppRoot()
                }
            }
        }
    }
}
