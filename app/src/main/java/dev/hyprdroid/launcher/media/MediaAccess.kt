package dev.hyprdroid.launcher.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import dev.hyprdroid.launcher.plugins.TileMediaV2

/**
 * Android lets an app see other apps' media sessions only through notification access, so this listener
 * exists for that permission alone. It overrides no callback: HyprDroid never reads notifications.
 */
class MediaAccessService : NotificationListenerService()

/** Now playing and transport controls for `system.media` modules (owner approval 2026-12-05). */
internal object MediaAccess {
    val ACTIONS = setOf("play", "pause", "next", "previous")

    fun granted(context: Context): Boolean =
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    fun settingsIntent(context: Context) =
        android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString())

    fun snapshot(context: Context): TileMediaV2? {
        val controller = session(context) ?: return null
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.take(100).orEmpty()
        val artist = (metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))
            ?.take(100).orEmpty()
        if (title.isBlank()) return null
        return TileMediaV2(title, artist, controller.playbackState?.state == PlaybackState.STATE_PLAYING)
    }

    fun control(context: Context, action: String) {
        if (action !in ACTIONS) return
        val controls = session(context)?.transportControls ?: return
        when (action) {
            "play" -> controls.play()
            "pause" -> controls.pause()
            "next" -> controls.skipToNext()
            "previous" -> controls.skipToPrevious()
        }
    }

    /** Album art of the active session, scaled down; read by Core only, never passed to a module. */
    fun art(context: Context): android.graphics.Bitmap? {
        val metadata = session(context)?.metadata ?: return null
        val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: return null
        val side = 320
        return if (bitmap.width <= side && bitmap.height <= side) bitmap
        else android.graphics.Bitmap.createScaledBitmap(bitmap, side, side * bitmap.height / bitmap.width.coerceAtLeast(1), true)
    }

    private fun component(context: Context) = ComponentName(context, MediaAccessService::class.java)

    private fun session(context: Context): MediaController? {
        if (!granted(context)) return null
        val sessions = runCatching {
            context.getSystemService(MediaSessionManager::class.java).getActiveSessions(component(context))
        }.getOrNull().orEmpty()
        return sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull()
    }
}
