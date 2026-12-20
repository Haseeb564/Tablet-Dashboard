package io.github.haseeb564.dashboard

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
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
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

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
    /** Where the music app shares the cover at full size, if it does. */
    val artUri: Uri? = null,
    /** Its button was pressed, but the music app hasn't said yet that it's playing. */
    val coming: Boolean = false,
    /** Another song was asked for, and there's no telling which one that will be. */
    val leaving: Boolean = false,
) {
    /** What makes it a different song. */
    val song get() = title to artist
}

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
    data class Ready(val track: Track, val session: MediaController?, val skipper: SongSkipper? = null) : MusicState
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
                musicChanges(context).collect { sessions ->
                    val old = state
                    // A new song can come with dozens of changes at once, so keep them from holding up the screen.
                    val new = withContext(Dispatchers.Default) { pickMusic(sessions).keepingCover(old) }
                    state = new
                    if (new is MusicState.Ready) new.session?.let { session -> saveLastMusicApp(context, session) }
                }
            } catch (_: SecurityException) {
                // Access was taken away between the check above and here.
                state = MusicState.NeedsAccess
            }
        }
    }
    return rememberSkips(state)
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

/**
 * Android hands over a new copy of the cover with every change, even a pause. This keeps the old copy
 * if it's the same picture, so the cover only counts as changed when it really has.
 */
internal fun MusicState.keepingCover(old: MusicState): MusicState {
    if (this !is MusicState.Ready || old !is MusicState.Ready) return this
    val cover = old.track.art ?: return this
    return if (track.art?.sameAs(cover) == true) copy(track = track.copy(art = cover)) else this
}

/** A cover as it comes with the song, and where the music app shares it at full size. */
data class CoverArt(val small: Bitmap?, val full: Uri?)

/**
 * The song's cover at full size. Android shrinks the one that comes with the song, so that's only
 * used until the full one has loaded, or if the music app doesn't share it.
 */
@Composable
fun rememberCover(art: CoverArt): Bitmap? {
    val context = LocalContext.current
    var full by remember(art.full) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(context, art.full) {
        val uri = art.full ?: return@LaunchedEffect
        // Just after the song changes, the music app may still be fetching it.
        repeat(3) {
            full = withContext(Dispatchers.IO) { loadCover(context, uri) }
            if (full != null) return@LaunchedEffect
            delay(1_000)
        }
    }
    return full ?: art.small
}

internal fun loadCover(context: Context, uri: Uri): Bitmap? =
    try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        val options = BitmapFactory.Options().apply { inSampleSize = coverSampleSize(size.outWidth, size.outHeight) }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (_: Exception) {
        // This runs the music app's code, which can fail in any way.
        null
    }

/** How many times smaller to load a cover so it's at most 2048 pixels, which is plenty for a tablet. */
internal fun coverSampleSize(width: Int, height: Int): Int {
    var sample = 1
    while (maxOf(width, height) / sample > 2048) sample *= 2
    return sample
}

/** Emits the apps with music, then again whenever a song, its state or the apps change. */
private fun musicChanges(context: Context): Flow<List<MediaController>> = callbackFlow {
    val manager = context.getSystemService(MediaSessionManager::class.java)
    val component = musicAccessComponent(context)
    var watched = emptyList<MediaController>()

    val songChanges = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            trySend(watched)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            trySend(watched)
        }
    }

    fun watch(sessions: List<MediaController>) {
        watched.forEach { it.unregisterCallback(songChanges) }
        watched = sessions
        watched.forEach { it.registerCallback(songChanges) }
        trySend(watched)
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
        // Only from the music app itself. Some give a web address, but covers shouldn't need the internet.
        artUri = listOfNotNull(
            song.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.toUri(),
            song.getString(MediaMetadata.METADATA_KEY_ART_URI)?.toUri(),
            about.iconUri,
        ).firstOrNull { it.scheme == ContentResolver.SCHEME_CONTENT },
    )
}

/** Null when the length or place isn't known, such as for live radio. */
private fun PlaybackState.progressOf(song: MediaMetadata): Progress? {
    val duration = song.getLong(MediaMetadata.METADATA_KEY_DURATION)
    if (duration <= 0 || position < 0) return null
    val moving = state == PlaybackState.STATE_PLAYING && lastPositionUpdateTime > 0
    return Progress(position, lastPositionUpdateTime, if (moving) playbackSpeed else 0f, duration)
}
