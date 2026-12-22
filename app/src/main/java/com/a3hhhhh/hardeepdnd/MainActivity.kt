package com.a3hhhhh.hardeepdnd

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import com.a3hhhhh.hardeepdnd.schedule.AlarmScheduler
import com.a3hhhhh.hardeepdnd.schedule.ReconcileWorker
import com.a3hhhhh.hardeepdnd.ui.AppRoot
import com.a3hhhhh.hardeepdnd.ui.HardeepDndTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Arm the periodic safety-net reconciler + apply whatever state should
        // be in effect right now (e.g. we rebooted mid-class). Fire-and-forget.
        ReconcileWorker.enqueuePeriodic(applicationContext)
        AlarmScheduler.reconcileAsync(applicationContext)
        setContent {
            HardeepDndTheme {
                Surface {
                    AppRoot()
                }
            }
        }
    }
}
