package io.github.haseeb564.dashboard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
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
    val progress: Progress?,
    val canSeek: Boolean = false,
    /** Buttons the music app adds itself, such as shuffle. */
    val extras: List<PlaybackState.CustomAction> = emptyList(),
)

/**
 * How far into the song it was at [measuredAt], in milliseconds. Music apps only report this when
 * something changes, so in between it's worked out from the [speed], which is 0 while paused.
 */
data class Progress(val position: Long, val measuredAt: Long, val speed: Float, val duration: Long) {
    /** From 0 at the start of the song to 1 at the end. [now] and [measuredAt] count from when the tablet started. */
    fun fractionAt(now: Long): Float =
        ((position + (now - measuredAt) * speed) / duration).coerceIn(0f, 1f)
}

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
                musicChanges(context).collect {
                    state = it
                    if (it is MusicState.Ready) it.session?.let { session -> saveLastMusicApp(context, session) }
                }
            } catch (_: SecurityException) {
                // Access was taken away between the check above and here.
                state = MusicState.NeedsAccess
            }
        }
    }
    return state
}

/** How far the song is, from 0 to 1, moving along each second while it plays. */
@Composable
fun rememberSongFraction(progress: Progress): Float {
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember(progress) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(progress, lifecycleOwner) {
        if (progress.speed == 0f) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                delay(1000)
            }
        }
    }
    return progress.fractionAt(now)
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

data class MusicApp(val name: String, val intent: Intent)

/** Null if it's not installed or has no screen to open, such as music sent over Bluetooth. */
fun musicApp(context: Context, packageName: String): MusicApp? {
    val apps = context.packageManager
    val intent = apps.getLaunchIntentForPackage(packageName) ?: return null
    return MusicApp(intent.resolveActivityInfo(apps, 0)?.loadLabel(apps)?.toString() ?: "your music app", intent)
}

/** The app to open when nothing is playing: the last one used, or else the tablet's own choice. */
fun musicAppToOpen(context: Context): MusicApp? {
    val apps = context.packageManager
    val last = musicPreferences(context).getString(LAST_MUSIC_APP, null)
    last?.let { musicApp(context, it) }?.let { return it }
    val anyMusicApp = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return if (anyMusicApp.resolveActivity(apps) == null) null else MusicApp("your music app", anyMusicApp)
}

private const val LAST_MUSIC_APP = "last_app"

private fun musicPreferences(context: Context) = context.getSharedPreferences("music", Context.MODE_PRIVATE)

private fun saveLastMusicApp(context: Context, session: MediaController) {
    val saved = musicPreferences(context)
    val app = session.packageName
    if (saved.getString(LAST_MUSIC_APP, null) == app || musicApp(context, app) == null) return
    saved.edit { putString(LAST_MUSIC_APP, app) }
}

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
        progress = playback?.progressOf(song),
        canSeek = actions and PlaybackState.ACTION_SEEK_TO != 0L,
        extras = playback?.customActions.orEmpty(),
    )
}

/** Null when the length or place isn't known, such as for live radio. */
private fun PlaybackState.progressOf(song: MediaMetadata): Progress? {
    val duration = song.getLong(MediaMetadata.METADATA_KEY_DURATION)
    if (duration <= 0 || position < 0) return null
    val moving = state == PlaybackState.STATE_PLAYING && lastPositionUpdateTime > 0
    return Progress(position, lastPositionUpdateTime, if (moving) playbackSpeed else 0f, duration)
}
