package com.aistra.hail.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.app.HailApi
import com.aistra.hail.app.HailData
import com.aistra.hail.receiver.AutoFreezeAlarmReceiver
import com.aistra.hail.utils.HLog
import com.aistra.hail.utils.HSystem
import java.util.concurrent.TimeUnit

object HWork {
    fun cancelWork(name: String) =
        WorkManager.getInstance(app).cancelUniqueWork(name)

    fun setDeferredFrozen(packageName: String, frozen: Boolean = true, minutes: Long) {
        WorkManager.getInstance(app).enqueueUniqueWork(
            packageName,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<FrozenWorker>().setInputData(
                workDataOf(
                    HailData.KEY_PACKAGE to packageName,
                    HailData.KEY_FROZEN to frozen
                )
            ).setInitialDelay(minutes, TimeUnit.MINUTES).build()
        )
    }

    fun setAutoFreeze(screenOff: Boolean) {
        if (screenOff) {
            AutoFreezeTask.lockedForegroundPkg =
                if (HailData.skipForegroundApp) HSystem.foregroundPackage(app) else null
            // WorkManager's delayed work can be deferred past screen-on by Doze/OEM battery limits,
            // where AutoFreezeWorker would skip it. An idle-allowing alarm runs in a receiver directly.
            val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val delayMs = HailData.autoFreezeDelay * 60_000L
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            if (exact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, autoFreezePendingIntent()
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, autoFreezePendingIntent()
                )
            }
            HLog.i(
                "AutoFreeze", "scheduled delay=${delayMs}ms exact=$exact " +
                        "fg=${AutoFreezeTask.lockedForegroundPkg}"
            )
        } else {
            WorkManager.getInstance(app).enqueueUniqueWork(
                HailApi.ACTION_FREEZE_ALL,
                ExistingWorkPolicy.REPLACE,  // in case the old task has not been executed...
                OneTimeWorkRequestBuilder<AutoFreezeWorker>()
                    .setInputData(workDataOf(HailData.ACTION_LOCK to false))
                    .build()
            )
        }
    }

    fun cancelAutoFreezeAlarm() {
        (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(autoFreezePendingIntent())
    }

    private fun autoFreezePendingIntent() = PendingIntent.getBroadcast(
        app, 0, Intent(app, AutoFreezeAlarmReceiver::class.java).setAction(AutoFreezeAlarmReceiver.ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
