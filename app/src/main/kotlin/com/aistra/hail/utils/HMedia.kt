package com.aistra.hail.utils

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.core.content.getSystemService
import com.aistra.hail.services.AutoFreezeService

object HMedia {
    fun activePlaybackPackages(context: Context): Set<String> {
        val manager = context.getSystemService<MediaSessionManager>() ?: return emptySet()
        val component = ComponentName(context, AutoFreezeService::class.java)
        val controllers = runCatching { manager.getActiveSessions(component) }.getOrDefault(emptyList())
        return controllers.filter(::isPlaying).mapNotNull(MediaController::getPackageName).toSet()
    }

    private fun isPlaying(controller: MediaController): Boolean {
        val state = controller.playbackState?.state ?: return false
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }
}
