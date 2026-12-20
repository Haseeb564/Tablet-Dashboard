package io.github.haseeb564.dashboard

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.media.session.MediaController
import android.media.session.PlaybackState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.delay
import java.time.LocalDateTime

// See-through white, so it picks up some of the cover's colour behind it.
private val Soft = Color.White.copy(alpha = 0.65f)
private val Softer = Color.White.copy(alpha = 0.2f)

/** The song with its whole cover, a bar to move through it, and the music app's own extra buttons. */
@Composable
internal fun PlayerScreen(
    now: LocalDateTime,
    hours24: Boolean,
    music: MusicState.Ready,
    app: MusicApp?,
    onClose: () -> Unit,
) {
    val track = music.track
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CoverFade(track, Modifier.fillMaxSize().blur(48.dp)) { Backdrop(it.small) }
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp).shiftEachMinute(now)) {
            val top = @Composable { TopRow(now, hours24, onClose) }
            val controls = @Composable { Controls(music, app) }
            if (maxWidth > maxHeight) {
                val coverSize = minOf(maxHeight, maxWidth * 0.45f)
                Row(Modifier.fillMaxSize(), Arrangement.spacedBy(48.dp), Alignment.CenterVertically) {
                    Cover(track, Modifier.size(coverSize))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        top()
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { controls() }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), Arrangement.spacedBy(32.dp)) {
                    top()
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Cover(track, Modifier.aspectRatio(1f))
                    }
                    controls()
                }
            }
        }
    }
}

/** The cover's colours, darkened behind everything. */
@Composable
private fun Backdrop(art: Bitmap?) {
    if (art == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    // Stretching a tiny copy already blurs it, which is all Android 11 and older can do.
    val colours = remember(art) { art.scale(24, 24).asImageBitmap() }
    // Dark enough to read the small text even over a white cover.
    Image(
        bitmap = colours,
        contentDescription = null,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
        colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.7f), BlendMode.SrcAtop),
        filterQuality = FilterQuality.High,
    )
}

@Composable
private fun Cover(track: Track, modifier: Modifier) {
    val dim = songAlpha(track)
    CoverFade(track, modifier.graphicsLayer { alpha = dim.value }) { AlbumArt(rememberCover(it), RoundedCornerShape(24.dp), 120.sp, Modifier.fillMaxSize()) }
}

@Composable
private fun TopRow(now: LocalDateTime, hours24: Boolean, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = now.clockText(hours24, LocalLocale.current.platformLocale),
            color = Color.White,
            fontSize = 32.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        RoundButton(R.drawable.ic_close, "Back to the dashboard", onClick = onClose)
    }
}

@Composable
private fun Controls(music: MusicState.Ready, app: MusicApp?) {
    val (track, session, skipper) = music
    val context = LocalContext.current
    val controls = session?.transportControls
    Column(Modifier.fillMaxWidth()) {
        SongText(track) { title, artist ->
            Text(
                text = title,
                color = Color.White,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(artist, color = Soft, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(16.dp))
        track.progress?.let { SeekBar(it, track.canSeek, lengthKnown = !track.coming) { place -> controls?.seekTo(place) } }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            RoundButton(R.drawable.ic_previous, "Previous", size = 72.dp, enabled = track.canGoBack) { skipper?.previous(music) }
            if (track.playing) {
                RoundButton(R.drawable.ic_pause, "Pause", size = 96.dp) { controls?.pause() }
            } else {
                RoundButton(R.drawable.ic_play, "Play", size = 96.dp) { controls?.play() }
            }
            RoundButton(R.drawable.ic_next, "Next", size = 72.dp, enabled = track.canSkip) { skipper?.next(music) }
        }
        Spacer(Modifier.height(16.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            for (button in track.extras) {
                ExtraButton(button, session?.packageName ?: context.packageName) {
                    controls?.sendCustomAction(button, button.extras)
                }
            }
            if (app != null) Pill("Open ${app.name}") { context.open(app.intent) }
        }
    }
}

/** Where the song is, with the time gone and the time left. Dragging it moves through the song. */
@Composable
private fun SeekBar(progress: Progress, canSeek: Boolean, lengthKnown: Boolean, onSeek: (Long) -> Unit) {
    // Where it was dragged to, until the music app says it's there.
    var dragged by remember { mutableStateOf<Float?>(null) }
    var holding by remember { mutableStateOf(false) }
    LaunchedEffect(progress) {
        // Some apps report their place every second, which shouldn't interrupt a drag.
        if (!holding) dragged = null
    }
    LaunchedEffect(dragged, holding) {
        if (dragged != null && !holding) {
            // The app never answered, so go back to where the song really is.
            delay(3_000)
            dragged = null
        }
    }
    val playing = rememberSongFraction(progress)
    val fraction = dragged ?: playing
    val slider = rememberSliderState(fraction)
    SideEffect { slider.value = fraction }
    Slider(
        state = slider,
        onValueChange = {
            holding = true
            dragged = it
        },
        onValueChangeFinished = {
            holding = false
            dragged?.let { onSeek((it * progress.duration).toLong()) }
        },
        enabled = canSeek,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = Color.White,
            inactiveTrackColor = Softer,
            disabledThumbColor = Color.White,
            disabledActiveTrackColor = Color.White,
            disabledInactiveTrackColor = Softer,
        ),
        modifier = Modifier.semantics { contentDescription = "Place in the song" },
    )
    val gone = (fraction * progress.duration).toLong()
    val style = TextStyle(color = Soft, fontSize = 15.sp, fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(songTime(gone), style = style)
        if (lengthKnown) Text("-" + songTime(progress.duration - gone), style = style)
    }
}

/** Minutes and seconds, such as "3:05", with hours for long podcasts. */
internal fun songTime(millis: Long): String {
    val seconds = millis / 1000
    val (h, m, s) = Triple(seconds / 3600, seconds / 60 % 60, seconds % 60)
    fun twoDigits(number: Long) = number.toString().padStart(2, '0')
    return if (h > 0) "$h:${twoDigits(m)}:${twoDigits(s)}" else "$m:${twoDigits(s)}"
}

/** A button the music app offers itself, such as shuffle or like, with its own name and icon. */
@Composable
private fun ExtraButton(button: PlaybackState.CustomAction, app: String, onClick: () -> Unit) {
    val context = LocalContext.current
    val name = button.name.toString()
    val icon = remember(app, button.icon) { iconFrom(context, app, button.icon) }
    if (icon != null) RoundButton(BitmapPainter(icon), name, size = 56.dp, onClick = onClick) else Pill(name, onClick)
}

private fun iconFrom(context: Context, app: String, icon: Int): ImageBitmap? =
    try {
        val resources = context.packageManager.getResourcesForApplication(app)
        ResourcesCompat.getDrawable(resources, icon, null)?.toBitmap(96, 96)?.asImageBitmap()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: Resources.NotFoundException) {
        null
    }

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(Softer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 16.sp, maxLines = 1)
    }
}
