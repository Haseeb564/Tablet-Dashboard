package io.github.haseeb564.dashboard

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// These names are saved on the tablet, so renaming one goes back to the standard choice.
enum class ClockStyle { Digital, Analogue }
enum class HourFormat { Tablet, TwentyFour, AmPm }

fun HourFormat.is24Hour(context: Context): Boolean = when (this) {
    HourFormat.Tablet -> DateFormat.is24HourFormat(context)
    HourFormat.TwentyFour -> true
    HourFormat.AmPm -> false
}

/** The time as text, such as "22:48" or "10:48 pm". */
internal fun LocalDateTime.clockText(hours24: Boolean, locale: Locale): String =
    format(DateTimeFormatter.ofPattern(if (hours24) "HH:mm" else "h:mm a", locale))

/** The time and date, as big as fits. */
@Composable
internal fun ClockPanel(now: LocalDateTime, settings: Settings, modifier: Modifier) {
    val hours24 = settings.hours.is24Hour(LocalContext.current)
    // Observable, so the date redraws in the new language if the tablet's language changes.
    val locale = LocalLocale.current.platformLocale
    val time = now.format(DateTimeFormatter.ofPattern(if (hours24) "HH:mm" else "h:mm", locale))
    val amPm = if (hours24) null else now.format(DateTimeFormatter.ofPattern("a", locale))
    // e.g. "Sunday, December 20", in whatever order the tablet's language puts it.
    val date = now.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd"), locale))
    when (settings.clock) {
        ClockStyle.Digital -> DigitalClock(time, amPm, date, modifier)
        ClockStyle.Analogue -> AnalogueClock(now.toLocalTime(), now.clockText(hours24, locale), date, modifier)
    }
}

@Composable
private fun DigitalClock(time: String, amPm: String?, date: String, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        // Size the time to fill its part of the screen, whatever the tablet.
        val timeSize = with(LocalDensity.current) { minOf(maxWidth * 0.34f, maxHeight * 0.6f).toSp() }
        Column {
            Row {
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
                    modifier = Modifier.alignByBaseline(),
                )
                if (amPm != null) {
                    Spacer(Modifier.width(with(LocalDensity.current) { (timeSize * 0.05f).toDp() }))
                    Text(
                        text = amPm,
                        color = Dim,
                        fontSize = timeSize * 0.16f,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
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
private fun AnalogueClock(time: LocalTime, spoken: String, date: String, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Leave a fifth of the height for the date.
        val face = minOf(maxWidth, maxHeight * 0.8f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(face).semantics { contentDescription = spoken }) { drawClock(time) }
            Spacer(Modifier.height(face * 0.04f))
            Text(
                text = date,
                color = Dim,
                fontSize = with(LocalDensity.current) { (face * 0.08f).toSp() },
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

private fun DrawScope.drawClock(time: LocalTime) {
    val radius = size.minDimension / 2
    drawCircle(TileColor, radius)

    /** A line pointing at [angle], from one distance from the middle to another. 1 is the edge. */
    fun hand(angle: Float, from: Float, to: Float, width: Float, color: Color) = rotate(angle) {
        drawLine(
            color = color,
            start = center - Offset(0f, radius * from),
            end = center - Offset(0f, radius * to),
            strokeWidth = radius * width,
            cap = StrokeCap.Round,
        )
    }

    for (minute in 0 until 60) {
        val angle = minute * 6f
        when {
            minute % 15 == 0 -> hand(angle, 0.80f, 0.92f, 0.030f, Color.White)
            minute % 5 == 0 -> hand(angle, 0.83f, 0.92f, 0.022f, Dim)
            else -> hand(angle, 0.90f, 0.92f, 0.010f, Disabled)
        }
    }
    hand(hourAngle(time), 0f, 0.48f, 0.065f, Color.White)
    hand(minuteAngle(time), 0f, 0.74f, 0.040f, Color.White)
    drawCircle(TileColor, radius * 0.018f)
}

/** Degrees clockwise from 12. The hour hand creeps on as the minutes pass. */
internal fun hourAngle(time: LocalTime): Float = time.hour % 12 * 30f + time.minute * 0.5f

internal fun minuteAngle(time: LocalTime): Float = time.minute * 6f
