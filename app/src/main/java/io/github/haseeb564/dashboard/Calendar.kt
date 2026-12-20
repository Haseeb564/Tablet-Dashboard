package io.github.haseeb564.dashboard

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

const val CALENDAR_PERMISSION = Manifest.permission.READ_CALENDAR

private const val ONE_MINUTE = 60_000L

// How many days ahead to look for the next event. Looking further is slower, so only do it
// when the nearer search finds nothing.
private val SEARCH_DAYS = listOf(31L, 366L, 3660L)

/** An event in the tablet's own time zone. All-day events run from midnight to midnight. */
data class CalendarEvent(
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val allDay: Boolean,
    val color: Int,
)

sealed interface CalendarState {
    data object Loading : CalendarState
    data object NeedsPermission : CalendarState
    data class Ready(val current: CalendarEvent?, val next: CalendarEvent?) : CalendarState
}

/** The event happening now and the next one, from every calendar synced to the tablet. */
@Composable
fun rememberCalendarState(): CalendarState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var state by remember { mutableStateOf<CalendarState>(CalendarState.Loading) }
    LaunchedEffect(context, lifecycleOwner) {
        // Like the weather, this starts again right after the permission question closes.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (ContextCompat.checkSelfPermission(context, CALENDAR_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
                state = CalendarState.NeedsPermission
                return@repeatOnLifecycle
            }
            calendarChanges(context).collectLatest {
                while (true) {
                    state = withContext(Dispatchers.IO) { loadCalendar(context) }
                    // Events start and end on the minute, so look again when the next one begins.
                    delay(ONE_MINUTE - System.currentTimeMillis() % ONE_MINUTE)
                }
            }
        }
    }
    return state
}

/** Emits once at the start, then whenever an event is added, edited or synced. */
private fun calendarChanges(context: Context): Flow<Unit> = callbackFlow {
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            trySend(Unit)
        }
    }
    context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
    trySend(Unit)
    awaitClose { context.contentResolver.unregisterContentObserver(observer) }
}.conflate()

private fun loadCalendar(context: Context): CalendarState.Ready {
    val now = Instant.now()
    val zone = ZoneId.systemDefault()
    // All-day events are stored in UTC, so west of it today's can look finished already.
    // Starting a day early keeps them; pickEvents drops whatever is really over.
    val from = now.minus(Duration.ofDays(1))
    var found = CalendarState.Ready(null, null)
    for (days in SEARCH_DAYS) {
        val events = queryEvents(context, from, now.plus(Duration.ofDays(days)), zone)
        found = pickEvents(events, LocalDateTime.ofInstant(now, zone))
        if (found.next != null) break
    }
    return found
}

private fun queryEvents(context: Context, from: Instant, to: Instant, zone: ZoneId): List<CalendarEvent> {
    val uri = Instances.CONTENT_URI.buildUpon()
        .also { ContentUris.appendId(it, from.toEpochMilli()) }
        .also { ContentUris.appendId(it, to.toEpochMilli()) }
        .build()
    val columns = arrayOf(
        Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.DISPLAY_COLOR,
    )
    // Leave out calendars hidden in the calendar app, cancelled events and declined invitations.
    val filter = "${Instances.VISIBLE} = 1" +
        " AND (${Instances.STATUS} IS NULL OR ${Instances.STATUS} != ${Instances.STATUS_CANCELED})" +
        " AND (${Instances.SELF_ATTENDEE_STATUS} IS NULL" +
        " OR ${Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED})"
    return context.contentResolver.query(uri, columns, filter, null, null)?.use { row ->
        buildList {
            while (row.moveToNext()) {
                add(calendarEvent(row.getString(0), row.getLong(1), row.getLong(2), row.getInt(3) != 0, row.getInt(4), zone))
            }
        }
    }.orEmpty()
}

internal fun calendarEvent(
    title: String?,
    beginMillis: Long,
    endMillis: Long,
    allDay: Boolean,
    color: Int,
    zone: ZoneId,
): CalendarEvent {
    // An all-day event is stored as midnight to midnight UTC, but means that date wherever you are.
    val storedIn = if (allDay) ZoneOffset.UTC else zone
    return CalendarEvent(
        title = title?.trim().orEmpty().ifEmpty { "Untitled event" },
        start = LocalDateTime.ofInstant(Instant.ofEpochMilli(beginMillis), storedIn),
        end = LocalDateTime.ofInstant(Instant.ofEpochMilli(endMillis), storedIn),
        allDay = allDay,
        color = color,
    )
}

internal fun pickEvents(events: List<CalendarEvent>, now: LocalDateTime): CalendarState.Ready =
    CalendarState.Ready(
        // If several overlap, a timed event says more than an all-day one, and the one that
        // started last is the likeliest to be what you're doing.
        current = events
            .filter { it.start <= now && now < it.end }
            .maxWithOrNull(compareBy({ !it.allDay }, { it.start })),
        next = events
            .filter { it.start > now }
            .minWithOrNull(compareBy({ it.start }, { it.allDay })),
    )

/** When an upcoming event starts: "11:30", "tomorrow 09:00", "Thursday 09:00", "Thu, 14 Jan". */
fun CalendarEvent.startText(context: Context, today: LocalDate, hours24: Boolean): String =
    if (allDay) {
        dayText(context, start.toLocalDate(), today) ?: "today"
    } else {
        timeText(context, start, today, hours24)
    }

/** When the current event ends: "until 11:30", "until tomorrow 09:00", "all day". */
fun CalendarEvent.endText(context: Context, today: LocalDate, hours24: Boolean): String =
    if (allDay) {
        // The end is the midnight after the last day.
        dayText(context, end.toLocalDate().minusDays(1), today)?.let { "until $it" } ?: "all day"
    } else {
        "until " + timeText(context, end, today, hours24)
    }

private fun timeText(context: Context, at: LocalDateTime, today: LocalDate, hours24: Boolean): String {
    val locale = context.resources.configuration.locales[0]
    val time = at.format(DateTimeFormatter.ofPattern(if (hours24) "HH:mm" else "h:mm a", locale))
    return listOfNotNull(dayText(context, at.toLocalDate(), today), time).joinToString(" ")
}

/** The day in words, or null for today. Adds the year by itself when it isn't this year. */
private fun dayText(context: Context, day: LocalDate, today: LocalDate): String? {
    val flags = when {
        day <= today -> return null
        day == today.plusDays(1) -> return "tomorrow"
        day < today.plusDays(7) -> DateUtils.FORMAT_SHOW_WEEKDAY
        else -> DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL
    }
    return DateUtils.formatDateTime(context, day.atStartOfDay().toMillis(), flags)
}

private fun LocalDateTime.toMillis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
