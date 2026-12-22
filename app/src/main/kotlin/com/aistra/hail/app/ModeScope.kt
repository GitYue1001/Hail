package com.aistra.hail.app

/** Pure helpers for per-app working-mode scoping, free of Android dependencies. */
object ModeScope {
    const val ALL = "all"

    /** Returns the freeze action of a working mode, or null when no mode is selected. */
    fun actionOf(mode: String): String? = when {
        mode == HailData.MODE_DEFAULT -> null
        mode.endsWith(HailData.STOP) -> HailData.STOP
        mode.endsWith(HailData.DISABLE) -> HailData.DISABLE
        mode.endsWith(HailData.HIDE) -> HailData.HIDE
        mode.endsWith(HailData.SUSPEND) -> HailData.SUSPEND
        else -> null
    }

    fun isVisible(modeScope: String, currentAction: String?): Boolean =
        currentAction == null || modeScope == ALL || modeScope == currentAction
}
