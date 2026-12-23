package com.aistra.hail.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aistra.hail.services.AutoFreezeService
import com.aistra.hail.work.AutoFreezeTask
import com.aistra.hail.work.HWork

class ScreenOffReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SCREEN_OFF -> {
                HWork.setAutoFreeze(true)
                AutoFreezeService.instanceOrNull?.scheduleDelayedAutoFreeze()
            }

            Intent.ACTION_SCREEN_ON -> {
                AutoFreezeTask.lockedForegroundPkg = null
                HWork.cancelAutoFreezeAlarm()
                AutoFreezeService.instanceOrNull?.cancelDelayedAutoFreeze()
            }
        }
    }
}