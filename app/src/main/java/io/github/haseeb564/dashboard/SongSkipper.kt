package io.github.haseeb564.dashboard

import android.content.ContentResolver
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSession
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// How long to wait for the music app before showing what it last reported again, in milliseconds.
private const val PATIENCE = 5_000L

/**
 * Skips between songs, and shows that right away. Spotify takes over a second to report the new song,
 * so until then this shows the next one from its queue.
 */
class SongSkipper {
    internal var skip by mutableStateOf<Skip?>(null)
        private set

    fun next(music: MusicState.Ready) {
        val session = music.session ?: return
        val last = skip
        // Pressed again before the music app caught up, it's the song after the one that's coming.
        val item = session.songAfter(if (last != null) last.queueId else session.playbackState?.activeQueueItemId)
        session.transportControls.skipToNext()
        skip = Skip(
            app = session.packageName,
            from = last?.from.orEmpty() + music.track.song,
            place = music.track.progress?.placeNow() ?: 0,
            to = item?.asTrack(music.track),
            queueId = item?.queueId,
        )
    }

    /** This can also start the same song again, so there's no telling what comes. */
    fun previous(music: MusicState.Ready) {
        val session = music.session ?: return
        session.transportControls.skipToPrevious()
        skip = Skip(session.packageName, setOf(music.track.song), music.track.progress?.placeNow() ?: 0)
    }

    internal fun heard(reported: MusicState) {
        val now = skip ?: return
        if (reported is MusicState.Ready && (reported.session?.packageName != now.app || now.isOver(reported.track))) skip = null
    }

    /** Adds the cover to the song that's coming, and gives up if the music app never reports it. */
    internal suspend fun settle(context: Context) {
        val now = skip ?: return
        val uri = now.to?.artUri
        if (uri != null && now.to.art == null) {
            val art = withContext(Dispatchers.IO) { loadCover(context, uri) }
            if (art != null) {
                skip = now.copy(to = now.to.copy(art = art))
                return
            }
        }
        delay(PATIENCE)
        skip = null
    }

    internal fun shown(reported: MusicState): MusicState {
        if (reported !is MusicState.Ready) return reported
        val now = skip ?: return reported.copy(skipper = this)
        return reported.copy(track = now.to ?: reported.track.copy(leaving = true), skipper = this)
    }
}

/**
 * A skip that the music app hasn't reported yet, away from the songs in [from], [place] milliseconds
 * into the last one. [to] is null when there's no telling what comes.
 */
internal data class Skip(
    val app: String,
    val from: Set<Pair<String, String>>,
    val place: Long,
    val to: Track? = null,
    val queueId: Long? = null,
) {
    fun isOver(reported: Track): Boolean {
        if (reported.song !in from) return true
        // The same song from the start. When another one is coming, that's only its place arriving before its name.
        val restarted = reported.progress != null && reported.progress.position < place
        return restarted && (to == null || to.song in from)
    }
}

@Composable
internal fun rememberSkips(reported: MusicState): MusicState {
    val context = LocalContext.current
    val skipper = remember { SongSkipper() }
    LaunchedEffect(reported) { skipper.heard(reported) }
    LaunchedEffect(skipper.skip) { skipper.settle(context) }
    return skipper.shown(reported)
}

private fun Progress.placeNow(): Long = (fractionAt(SystemClock.elapsedRealtime()) * duration).toLong()

private fun MediaController.songAfter(queueId: Long?): MediaSession.QueueItem? {
    val songs = queue ?: return null
    val at = songs.indexOfFirst { it.queueId == queueId }
    return if (at < 0) null else songs.getOrNull(at + 1)
}

/** The queue has no length or buttons for a song, so those stay as they are until it's reported. */
private fun MediaSession.QueueItem.asTrack(last: Track): Track? {
    val title = description.title?.toString()
    if (title.isNullOrBlank()) return null
    return last.copy(
        title = title,
        artist = description.subtitle?.toString().orEmpty(),
        art = description.iconBitmap,
        artUri = description.iconUri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT },
        progress = last.progress?.copy(position = 0, speed = 0f),
        canSeek = false,
        coming = true,
        leaving = false,
    )
}
