package io.github.haseeb564.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

// In milliseconds. The text fades out and back in while the cover changes.
private const val COVER_FADE = 1_200
private const val TEXT_FADE = 300

/** Fades the next song's cover in over the last one. */
@Composable
internal fun CoverFade(track: Track, modifier: Modifier, content: @Composable (CoverArt) -> Unit) {
    val latest = CoverArt(track.art, track.artUri)
    var shown by remember { mutableStateOf(latest) }
    LaunchedEffect(latest) {
        // Some covers come just after the song, so don't show an empty one in between.
        if (latest.small == null) delay(1_000)
        shown = latest
    }
    AnimatedContent(
        targetState = shown,
        modifier = modifier,
        transitionSpec = {
            // The last cover stays until it's fully covered. If both faded at once, the screen would dip to black.
            fadeIn(tween(COVER_FADE)) togetherWith fadeOut(tween(COVER_FADE / 2, delayMillis = COVER_FADE))
        },
        contentKey = { it.full ?: it.small },
        label = "cover",
    ) { content(it) }
}

/** Dims a song that's being skipped, so it's clear that the button worked. */
@Composable
internal fun songAlpha(track: Track): State<Float> = animateFloatAsState(
    targetValue = if (track.leaving) 0.35f else 1f,
    // Many apps answer at once, and dimming for a moment before the next song would look like a flicker.
    animationSpec = tween(TEXT_FADE, delayMillis = if (track.leaving) 200 else 0),
    label = "skipped song",
)

/** Fades the last song's text out, then the next one's in. */
@Composable
internal fun SongText(track: Track, content: @Composable (title: String, artist: String) -> Unit) {
    val dim = songAlpha(track)
    AnimatedContent(
        modifier = Modifier.graphicsLayer { alpha = dim.value },
        targetState = track.song,
        transitionSpec = {
            fadeIn(tween(TEXT_FADE * 2, delayMillis = TEXT_FADE)) togetherWith fadeOut(tween(TEXT_FADE)) using
                // A longer title can need a second line, so what's below moves gently too.
                SizeTransform(clip = false) { _, _ -> tween(TEXT_FADE * 2) }
        },
        label = "song",
    ) { (title, artist) -> Column { content(title, artist) } }
}
