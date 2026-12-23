package com.aistra.hail.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aistra.hail.services.AutoFreezeService
import com.aistra.hail.utils.HLog
import com.aistra.hail.utils.HSystem
import com.aistra.hail.work.AutoFreezeTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AutoFreezeAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val interactive = HSystem.isInteractive(context)
        HLog.i("AutoFreeze", "alarm fired interactive=$interactive")
        if (interactive) return
        AutoFreezeService.instanceOrNull?.cancelDelayedAutoFreeze()
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AutoFreezeTask.run(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION = "com.aistra.hail.action.AUTO_FREEZE_ALARM"
    }
}
