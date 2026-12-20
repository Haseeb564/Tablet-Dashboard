package io.github.haseeb564.dashboard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/**
 * Deliberately empty. Android only shows other apps' music to apps that have notification access,
 * and having that access requires a service like this one. It never looks at a notification, and
 * the manifest asks Android not to send it any.
 */
class MusicAccessService : NotificationListenerService()

fun musicAccessComponent(context: Context) = ComponentName(context, MusicAccessService::class.java)

data class Track(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val canGoBack: Boolean,
    val canSkip: Boolean,
)

sealed interface MusicState {
    data object Loading : MusicState
    data object NeedsAccess : MusicState
    data object Nothing : MusicState
    data class Ready(val track: Track, val session: MediaController?) : MusicState
}

/** What's playing in Spotify or any other music app, with the controls for it. */
@Composable
fun rememberMusicState(): MusicState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var state by remember { mutableStateOf<MusicState>(MusicState.Loading) }
    LaunchedEffect(context, lifecycleOwner) {
        // Starts again on the way back from the settings page where access is granted.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (context.packageName !in NotificationManagerCompat.getEnabledListenerPackages(context)) {
                state = MusicState.NeedsAccess
                return@repeatOnLifecycle
            }
            try {
                musicChanges(context).collect { state = it }
            } catch (_: SecurityException) {
                // Access was taken away between the check above and here.
                state = MusicState.NeedsAccess
            }
        }
    }
    return state
}

/** Emits the current music, then again whenever a song, its state or the playing app changes. */
private fun musicChanges(context: Context): Flow<MusicState> = callbackFlow {
    val manager = context.getSystemService(MediaSessionManager::class.java)
    val component = musicAccessComponent(context)
    var watched = emptyList<MediaController>()

    val songChanges = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            trySend(pickMusic(watched))
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            trySend(pickMusic(watched))
        }
    }

    fun watch(sessions: List<MediaController>) {
        watched.forEach { it.unregisterCallback(songChanges) }
        watched = sessions
        watched.forEach { it.registerCallback(songChanges) }
        trySend(pickMusic(watched))
    }

    val appChanges = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }
    manager.addOnActiveSessionsChangedListener(appChanges, component)
    watch(manager.getActiveSessions(component))

    awaitClose {
        manager.removeOnActiveSessionsChangedListener(appChanges)
        watched.forEach { it.unregisterCallback(songChanges) }
    }
}.conflate()

/** Whatever is playing, or failing that the paused app Android lists first (the latest used). */
private fun pickMusic(sessions: List<MediaController>): MusicState {
    val ready = sessions.mapNotNull { session ->
        session.track()?.let { MusicState.Ready(it, session) }
    }
    return ready.firstOrNull { it.track.playing } ?: ready.firstOrNull() ?: MusicState.Nothing
}

/** Opens the app that's playing. Null if it has no screen to open, such as music sent over Bluetooth. */
fun MediaController.launchIntent(context: Context): Intent? =
    context.packageManager.getLaunchIntentForPackage(packageName)

/** Null for sessions with no song to show, such as phone calls. */
private fun MediaController.track(): Track? {
    val song = metadata ?: return null
    val about = song.description
    val title = song.getString(MediaMetadata.METADATA_KEY_TITLE) ?: about.title?.toString()
    if (title.isNullOrBlank()) return null
    val playback = playbackState
    val actions = playback?.actions ?: 0L
    return Track(
        title = title,
        artist = song.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: song.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: about.subtitle?.toString().orEmpty(),
        art = song.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: song.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: about.iconBitmap,
        playing = playback?.state == PlaybackState.STATE_PLAYING || playback?.state == PlaybackState.STATE_BUFFERING,
        canGoBack = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
        canSkip = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
    )
}
