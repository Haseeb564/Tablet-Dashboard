package io.github.haseeb564.dashboard

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.session.MediaController
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal val TileColor = Color(0xFF1C1C1E)
internal val TrackColor = Color(0xFF3A3A3C)
internal val Dim = Color(0xFF8E8E93)
internal val Disabled = Color(0xFF48484A)
internal val Green = Color(0xFF30D158)
private val Faint = Color(0xFF636366)
private val Red = Color(0xFFFF453A)

private val TileGap = 16.dp

// With only a few tiles, they stay this size rather than stretching to fill the space.
private val TileMaxHeight = 220.dp

/** The whole dashboard. As a screen saver, [onClose] closes it. */
@Composable
fun DashboardScreen(onClose: (() -> Unit)? = null) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings = store.settings
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // The night brightness being tried out in the settings.
    var trying by remember { mutableStateOf<Float?>(null) }

    val now = rememberMinuteClock()
    val battery = rememberBatteryState()
    // Tiles that are turned off don't look anything up, so without the weather, nothing is sent.
    val tiles = settings.tiles
    val weather = if (TileKind.Weather in tiles) rememberWeatherState() else WeatherState.Loading
    val calendar = if (TileKind.Calendar in tiles) rememberCalendarState() else CalendarState.Loading
    val music = if (TileKind.Music in tiles) rememberMusicState() else MusicState.Loading
    val night = if (settings.nightMode) rememberIsNight() else false

    // Android already keeps the screen on for a screen saver.
    if (onClose == null) KeepScreenOnWhile(battery.pluggedIn)
    DimScreenAtNight(night || trying != null, trying ?: settings.nightBrightness)
    NightLook(night || trying != null) {
        if (showSettings) {
            BackHandler { showSettings = false }
            SettingsScreen(
                store,
                onTry = { trying = it },
                onTried = {
                    trying?.let { store.save(store.settings.copy(nightBrightness = it)) }
                    trying = null
                },
                onClose = { showSettings = false },
            )
        } else {
            Dashboard(
                now, battery, weather, calendar, music, tiles, onClose,
                // A screen saver can be used without unlocking the tablet, so only the app has settings.
                onSettings = if (onClose == null) ({ showSettings = true }) else null,
            )
        }
    }
}

@Composable
internal fun Dashboard(
    now: LocalDateTime,
    battery: BatteryState,
    weather: WeatherState,
    calendar: CalendarState,
    music: MusicState,
    tiles: List<TileKind> = TileKind.entries,
    onClose: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
) {
    // Move everything a few pixels each minute so nothing sits on the same pixels for hours (burn-in).
    val shiftX = (now.minute % 5 - 2) * 3
    val shiftY = (now.minute / 5 % 3 - 1) * 3
    // As a screen saver, tapping the clock closes it.
    val clock = if (onClose == null) {
        Modifier
    } else {
        Modifier.clickable(
            interactionSource = null,
            indication = null,
            onClickLabel = "Close the screen saver",
            onClick = onClose,
        )
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding()
            .padding(32.dp)
            .offset(shiftX.dp, shiftY.dp),
    ) {
        // Upright, the width limits the clock, so the tiles can have up to three fifths of the height.
        val tilesHeight = minOf((maxHeight - 32.dp) * 0.6f, (TileMaxHeight + TileGap) * tiles.size - TileGap)
        if (tiles.isEmpty()) {
            ClockPanel(now, clock.fillMaxSize())
        } else if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                ClockPanel(now, clock.weight(3f).fillMaxHeight())
                SidePanel(tiles, now, battery, weather, calendar, music, Modifier.weight(2f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(32.dp)) {
                ClockPanel(now, clock.weight(1f).fillMaxWidth())
                SidePanel(tiles, now, battery, weather, calendar, music, Modifier.height(tilesHeight).fillMaxWidth())
            }
        }
        if (onSettings != null) {
            // The button is bigger than its icon, so shift it to line the icon up with the date.
            RoundButton(R.drawable.ic_settings, "Settings", Modifier.offset((-10).dp, (-10).dp), tint = Faint, onClick = onSettings)
        }
    }
}

@Composable
private fun ClockPanel(now: LocalDateTime, modifier: Modifier) {
    val context = LocalContext.current
    // Observable, so the date redraws in the new language if the tablet's language changes.
    val locale = LocalLocale.current.platformLocale
    val timePattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    val time = now.format(DateTimeFormatter.ofPattern(timePattern, locale))
    // e.g. "Sunday, December 20", in whatever order the tablet's language puts it.
    val datePattern = DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd")
    val date = now.format(DateTimeFormatter.ofPattern(datePattern, locale))

    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        // Size the time to fill its part of the screen, whatever the tablet.
        val timeSize = with(LocalDensity.current) { minOf(maxWidth * 0.34f, maxHeight * 0.6f).toSp() }
        Column {
            Text(
                text = time,
                color = Color.White,
                fontSize = timeSize,
                lineHeight = timeSize,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                // Equal-width digits, so the time doesn't shift sideways as it changes.
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            Text(
                text = date,
                color = Dim,
                fontSize = timeSize * 0.16f,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SidePanel(
    tiles: List<TileKind>,
    now: LocalDateTime,
    battery: BatteryState,
    weather: WeatherState,
    calendar: CalendarState,
    music: MusicState,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(TileGap, Alignment.CenterVertically)) {
        val size = Modifier.fillMaxWidth().weight(1f, fill = false).height(TileMaxHeight)
        for (tile in tiles) {
            key(tile) {
                when (tile) {
                    TileKind.Battery -> BatteryTile(battery, size)
                    TileKind.Weather -> WeatherTile(weather, size)
                    TileKind.Calendar -> CalendarTile(calendar, now.toLocalDate(), size)
                    TileKind.Music -> MusicTile(music, size)
                }
            }
        }
    }
}

@Composable
private fun Tile(
    modifier: Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .background(TileColor)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick) else Modifier)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
        content = content,
    )
}

@Composable
private fun BatteryTile(battery: BatteryState, modifier: Modifier) {
    val barColor = when {
        battery.charging || battery.full -> Green
        battery.percent <= 20 -> Red
        else -> Color.White
    }
    val status = when {
        battery.full -> "Charged"
        battery.charging -> "Charging"
        battery.pluggedIn -> "Plugged in"
        else -> "On battery"
    }
    Tile(modifier) {
        Row {
            Text(
                text = "${battery.percent}%",
                color = Color.White,
                fontSize = 36.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(12.dp))
            Text(status, color = Dim, fontSize = 18.sp, modifier = Modifier.alignByBaseline())
        }
        Spacer(Modifier.height(10.dp))
        Bar(battery.percent / 100f, barColor, Modifier.height(8.dp))
    }
}

/** A rounded bar, filled from the left up to [fraction]. */
@Composable
private fun Bar(fraction: Float, color: Color, modifier: Modifier) {
    Box(modifier.fillMaxWidth().clip(CircleShape).background(TrackColor)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(CircleShape).background(color))
    }
}

@Composable
private fun WeatherTile(state: WeatherState, modifier: Modifier) {
    val context = LocalContext.current
    when (state) {
        WeatherState.Loading -> MessageTile("Weather", "Loading…", modifier)
        WeatherState.NeedsPermission -> PermissionTile(
            permission = WEATHER_PERMISSION,
            title = "Weather",
            ask = "Tap to allow approximate location",
            modifier = modifier,
        )
        WeatherState.NoLocation -> MessageTile("Can't find location", "Tap to check location settings", modifier) {
            context.open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
        WeatherState.NoConnection -> MessageTile("Weather", "No connection. Trying again…", modifier)
        is WeatherState.Ready -> WeatherNowTile(state.weather, modifier)
    }
}

@Composable
private fun WeatherNowTile(weather: Weather, modifier: Modifier) {
    Tile(modifier) {
        Row {
            Text(weather.icon, fontSize = 32.sp, modifier = Modifier.alignByBaseline())
            Spacer(Modifier.width(12.dp))
            Text(
                text = "${weather.temperature}°",
                color = Color.White,
                fontSize = 36.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = weather.description,
                color = Dim,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Spacer(Modifier.height(6.dp))
        val rain = weather.rainChance?.let { "   💧 $it%" }.orEmpty()
        Text(
            text = "High ${weather.high}°   Low ${weather.low}°$rain",
            color = Dim,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        // Open-Meteo is free to use as long as this link sits next to its data.
        Text(
            text = buildAnnotatedString {
                // Without its own style, the link would be the theme's purple, which is hard to read here.
                val style = TextLinkStyles(SpanStyle(color = Dim))
                withLink(LinkAnnotation.Url("https://open-meteo.com/", style)) { append("Weather data by Open-Meteo.com") }
            },
            fontSize = 11.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun CalendarTile(state: CalendarState, today: LocalDate, modifier: Modifier) {
    val context = LocalContext.current
    when (state) {
        CalendarState.Loading -> MessageTile("Calendar", "Loading…", modifier)
        CalendarState.NeedsPermission -> PermissionTile(
            permission = CALENDAR_PERMISSION,
            title = "Calendar",
            ask = "Tap to show your events",
            modifier = modifier,
        )
        is CalendarState.Ready -> if (state.current == null && state.next == null) {
            MessageTile("Calendar", "Nothing coming up", modifier) { context.openCalendarApp() }
        } else {
            Tile(modifier, onClick = { context.openCalendarApp() }, onClickLabel = "Open your calendar") {
                state.current?.let { EventRow(it, "Now · " + it.endText(context, today)) }
                if (state.current != null && state.next != null) Spacer(Modifier.height(6.dp))
                state.next?.let { EventRow(it, "Next · " + it.startText(context, today)) }
            }
        }
    }
}

@Composable
private fun EventRow(event: CalendarEvent, time: String) {
    Row(Modifier.height(IntrinsicSize.Min)) {
        // The event's colour from the calendar app. Some are stored see-through, so make it solid.
        Box(
            Modifier
                .width(4.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(Color(event.color).copy(alpha = 1f)),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = event.title,
                color = Color.White,
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(time, color = Dim, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Asks for a permission when tapped, or leads to settings once Android stops asking. */
@Composable
private fun PermissionTile(permission: String, title: String, ask: String, modifier: Modifier) {
    val context = LocalContext.current
    if (LocalActivityResultRegistryOwner.current == null) {
        // Android can't ask while this is a screen saver, so let the app do it.
        MessageTile(title, "Tap to open the app and allow this", modifier) {
            context.startActivity(Intent(context, MainActivity::class.java))
        }
        return
    }
    val activity = LocalActivity.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        blocked = !granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }
    if (blocked) {
        MessageTile("$title needs your permission", "Tap to allow it in settings", modifier) {
            val app = Uri.fromParts("package", context.packageName, null)
            context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
        }
    } else {
        MessageTile(title, ask, modifier) { request.launch(permission) }
    }
}

@Composable
private fun MusicTile(state: MusicState, modifier: Modifier) {
    val context = LocalContext.current
    when (state) {
        MusicState.Loading -> MessageTile("Music", "Loading…", modifier)
        MusicState.NeedsAccess -> MessageTile("Music", "Tap, then turn on access for Dashboard", modifier) {
            context.openMusicAccessSettings()
        }
        MusicState.Nothing -> {
            val app = remember { musicAppToOpen(context) }
            if (app == null) {
                MessageTile("Music", "Nothing playing", modifier)
            } else {
                MessageTile("Nothing playing", "Tap to open ${app.name}", modifier) { context.open(app.intent) }
            }
        }
        is MusicState.Ready -> NowPlayingTile(state.track, state.session, modifier)
    }
}

@Composable
private fun NowPlayingTile(track: Track, session: MediaController?, modifier: Modifier) {
    val context = LocalContext.current
    val controls = session?.transportControls
    val app = remember(session?.packageName) { session?.launchIntent(context) }
    Tile(modifier, onClick = app?.let { { context.open(it) } }, onClickLabel = "Open the music app") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AlbumArt(track.art)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = track.title,
                    color = Color.White,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    color = Dim,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // The buttons are bigger than their icons, so shift them to line up with the text.
                Row(
                    Modifier
                        .offset(x = (-12).dp)
                        // Just missing a button, or pressing a greyed-out one, shouldn't open the music app.
                        .pointerInput(Unit) { detectTapGestures { } },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RoundButton(R.drawable.ic_previous, "Previous", enabled = track.canGoBack) { controls?.skipToPrevious() }
                    if (track.playing) {
                        RoundButton(R.drawable.ic_pause, "Pause") { controls?.pause() }
                    } else {
                        RoundButton(R.drawable.ic_play, "Play") { controls?.play() }
                    }
                    RoundButton(R.drawable.ic_next, "Next", enabled = track.canSkip) { controls?.skipToNext() }
                }
            }
        }
        track.progress?.let { SongBar(it) }
    }
}

@Composable
private fun ColumnScope.SongBar(progress: Progress) {
    // The weight lets this gap shrink on small tablets, so the bar still fits.
    Spacer(Modifier.weight(1f, fill = false).height(10.dp))
    Bar(rememberSongFraction(progress), Color.White, Modifier.height(4.dp))
}

@Composable
private fun AlbumArt(art: Bitmap?) {
    val shape = Modifier.size(88.dp).clip(RoundedCornerShape(12.dp)).background(TrackColor)
    if (art != null) {
        Image(
            bitmap = remember(art) { art.asImageBitmap() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = shape,
        )
    } else {
        Box(shape, contentAlignment = Alignment.Center) { Text("♪", color = Dim, fontSize = 36.sp) }
    }
}

@Composable
internal fun RoundButton(
    @DrawableRes icon: Int,
    name: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = name,
            tint = if (enabled) tint else Disabled,
            modifier = Modifier.size(28.dp),
        )
    }
}

/** Opens the switch for this app where Android allows it, or else the list of apps to find it in. */
private fun Context.openMusicAccessSettings() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val direct = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            musicAccessComponent(this).flattenToString(),
        )
        if (open(direct)) return
    }
    open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}

private fun Context.openCalendarApp() {
    val calendar = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
    // Without NEW_TASK it opens inside this app, and the Dashboard icon would then show the calendar.
    open(calendar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** False if this tablet has no such app or settings page. */
private fun Context.open(intent: Intent): Boolean =
    try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

@Composable
private fun MessageTile(title: String, message: String, modifier: Modifier, onClick: (() -> Unit)? = null) {
    Tile(modifier, onClick) {
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Text(message, color = Dim, fontSize = 15.sp)
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun DashboardPreview() {
    Dashboard(
        now = LocalDateTime.of(2026, 12, 20, 10, 42),
        battery = BatteryState(76, charging = true, full = false, pluggedIn = true),
        weather = WeatherState.Ready(Weather(24, high = 28, low = 19, rainChance = 20, code = 2, isDay = true)),
        calendar = CalendarState.Ready(
            current = CalendarEvent(
                "Team meeting", LocalDateTime.of(2026, 12, 20, 10, 30), LocalDateTime.of(2026, 12, 20, 11, 30), false, 0xFF0A84FF.toInt(),
            ),
            next = CalendarEvent(
                "Dentist", LocalDateTime.of(2026, 12, 21, 9, 0), LocalDateTime.of(2026, 12, 21, 10, 0), false, 0xFFFF9F0A.toInt(),
            ),
        ),
        music = MusicState.Ready(
            Track(
                "Song title", "Artist", art = null, playing = true, canGoBack = true, canSkip = true,
                progress = Progress(position = 80_000, measuredAt = 0, speed = 0f, duration = 200_000),
            ),
            session = null,
        ),
    )
}
