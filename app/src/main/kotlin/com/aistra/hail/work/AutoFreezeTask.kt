package com.aistra.hail.work

import android.content.Context
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.app.AppInfo
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.HailData
import com.aistra.hail.services.AutoFreezeService
import com.aistra.hail.utils.HMedia
import com.aistra.hail.utils.HLog
import com.aistra.hail.utils.HSystem

object AutoFreezeTask {
    /** Foreground app captured at screen-off, protected when "skip foreground app" is enabled. */
    var lockedForegroundPkg: String? = null

    /** Returns false only when the freeze operation was denied. */
    fun run(context: Context): Boolean {
        if (HailData.skipWhileCharging && HSystem.isCharging(context)) {
            HLog.i("AutoFreeze", "skipped: charging")
            return true
        }
        val checkedList = HailData.visibleCheckedList
        val playingPackages = HMedia.activePlaybackPackages(context)
        val skipReasons = checkedList.mapNotNull { skipReason(context, it, playingPackages) }
        val toFreeze = checkedList.filter { skipReason(context, it, playingPackages) == null }
        val result = AppManager.setListFrozen(true, *toFreeze.toTypedArray())
        HLog.i(
            "AutoFreeze", "run checked=${checkedList.size} toFreeze=${toFreeze.size} " +
                    "result=$result skipReasons=$skipReasons"
        )
        return if (result == null) {
            false
        } else {
            app.setAutoFreezeService()
            true
        }
    }

    private fun skipReason(
        context: Context,
        appInfo: AppInfo,
        playingPackages: Set<String>
    ): String? = when {
        AppManager.isAppFrozen(appInfo.packageName) -> "frozen"
        appInfo.whitelisted -> "whitelisted"
        HailData.skipForegroundApp && appInfo.packageName == lockedForegroundPkg -> "foreground"
        HailData.skipNotifyingApp && AutoFreezeService.instanceOrNull?.activeNotifications?.any {
            it.packageName == appInfo.packageName
        } == true -> "notifying"
        appInfo.packageName in playingPackages -> "playing"

        else -> null
    }
}
