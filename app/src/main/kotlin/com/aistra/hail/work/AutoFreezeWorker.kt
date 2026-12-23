package com.aistra.hail.work

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.aistra.hail.app.HailData
import com.aistra.hail.utils.HSystem

class AutoFreezeWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (inputData.getBoolean(HailData.ACTION_LOCK, true)
            && HSystem.isInteractive(applicationContext)
        ) return Result.success() // Not stopping the AutoFreezeService here. The worker will run at some point. Then we'll stop the Service
        return if (AutoFreezeTask.run(applicationContext)) Result.success() else Result.failure()
    }
}
