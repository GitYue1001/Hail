package com.aistra.hail.services

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import com.aistra.hail.R
import com.aistra.hail.app.HailApi
import com.aistra.hail.app.HailData
import com.aistra.hail.receiver.ScreenOffReceiver
import com.aistra.hail.utils.HLog
import com.aistra.hail.work.AutoFreezeTask

class AutoFreezeService : NotificationListenerService() {
    private val channelID = javaClass.simpleName
    private val lockReceiver by lazy { ScreenOffReceiver() }
    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private val delayedTask = Runnable {
        releaseDelayedTask()
        HLog.i("AutoFreeze", "service timer fired")
        AutoFreezeTask.run(this)
    }

    /** OEM ROMs may defer AlarmManager alarms for hours; the foreground service timer is primary. */
    fun scheduleDelayedAutoFreeze() {
        handler.removeCallbacks(delayedTask)
        releaseDelayedTask()
        val delayMs = HailData.autoFreezeDelay * 60_000L
        wakeLock = getSystemService<PowerManager>()?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "Hail:autoFreeze"
        )?.apply { acquire(delayMs + 60_000L) }
        handler.postDelayed(delayedTask, delayMs)
        HLog.i("AutoFreeze", "service timer scheduled delay=${delayMs}ms")
    }

    fun cancelDelayedAutoFreeze() {
        handler.removeCallbacks(delayedTask)
        releaseDelayedTask()
    }

    private fun releaseDelayedTask() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        val freezeAuto = PendingIntent.getActivity(
            applicationContext, 0, Intent(HailApi.ACTION_FREEZE_AUTO), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelID)
            .setContentTitle(getString(R.string.auto_freeze_notification_title))
            .setSmallIcon(R.drawable.ic_round_frozen)
            .addAction(R.drawable.ic_round_frozen, getString(R.string.auto_freeze), freezeAuto)
        if (HailData.visibleCheckedList.any { it.whitelisted }) {
            val freezeNonWhitelisted = PendingIntent.getActivity(
                applicationContext,
                0,
                Intent(HailApi.ACTION_FREEZE_NON_WHITELISTED),
                PendingIntent.FLAG_IMMUTABLE
            )
            notification.addAction(
                R.drawable.ic_round_frozen,
                getString(R.string.action_freeze_non_whitelisted),
                freezeNonWhitelisted
            )
        }
        startForeground(100, notification.build())
        return START_STICKY
    }

    private fun createNotificationChannel() {
        val name = getString(R.string.auto_freeze)
        val importance = NotificationManagerCompat.IMPORTANCE_LOW
        val channel = NotificationChannelCompat.Builder(channelID, importance).setName(name).build()
        // Register the channel with the system
        NotificationManagerCompat.from(this).createNotificationChannel(channel)
    }

    override fun onCreate() {
        super.onCreate()
        instanceOrNull = this
        registerScreenReceiver()
    }

    private fun registerScreenReceiver() {
        registerReceiver(lockReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelDelayedAutoFreeze()
        unregisterReceiver(lockReceiver)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    companion object {
        var instanceOrNull: AutoFreezeService? = null
            private set
    }
}