package io.github.haseeb564.dashboard

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val TileColor = Color(0xFF1C1C1E)
private val TrackColor = Color(0xFF3A3A3C)
private val Dim = Color(0xFF8E8E93)
private val Dimmer = Color(0xFF48484A)
private val Green = Color(0xFF30D158)
private val Red = Color(0xFFFF453A)

@Composable
fun DashboardScreen() {
    val now = rememberMinuteClock()
    val battery = rememberBatteryState()
    KeepScreenOnWhile(battery.pluggedIn)
    Dashboard(now, battery)
}

@Composable
private fun Dashboard(now: LocalDateTime, battery: BatteryState) {
    // Move everything a few pixels each minute so nothing sits on the same pixels for hours (burn-in).
    val shiftX = (now.minute % 5 - 2) * 3
    val shiftY = (now.minute / 5 % 3 - 1) * 3

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding()
            .padding(32.dp)
            .offset(shiftX.dp, shiftY.dp),
    ) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                ClockPanel(now, Modifier.weight(3f).fillMaxHeight())
                SidePanel(battery, Modifier.weight(2f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(32.dp)) {
                ClockPanel(now, Modifier.weight(1f).fillMaxWidth())
                SidePanel(battery, Modifier.weight(1f).fillMaxWidth())
            }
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
private fun SidePanel(battery: BatteryState, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val tile = Modifier.fillMaxWidth().weight(1f)
        BatteryTile(battery, tile)
        PlaceholderTile("Weather", tile)
        PlaceholderTile("Calendar", tile)
        PlaceholderTile("Music", tile)
    }
}

@Composable
private fun Tile(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .background(TileColor)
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
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(TrackColor),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(battery.percent / 100f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor),
            )
        }
    }
}

@Composable
private fun PlaceholderTile(title: String, modifier: Modifier) {
    Tile(modifier) {
        Text(title, color = Dim, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Text("Coming next", color = Dimmer, fontSize = 15.sp)
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun DashboardPreview() {
    Dashboard(
        now = LocalDateTime.of(2026, 12, 20, 10, 42),
        battery = BatteryState(76, charging = true, full = false, pluggedIn = true),
    )
}
