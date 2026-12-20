package io.github.haseeb564.dashboard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** The current time, to the minute. */
@Composable
fun rememberMinuteClock(): LocalDateTime {
    var now by remember { mutableStateOf(currentMinute()) }
    LaunchedEffect(Unit) {
        while (true) {
            // Check every second rather than sleeping until the next minute: Android pauses
            // timers while the tablet sleeps, so a long wait would show a stale time on wake.
            // Setting the same minute again doesn't redraw anything.
            delay(1_000)
            now = currentMinute()
        }
    }
    return now
}

private fun currentMinute(): LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)

data class BatteryState(
    val percent: Int,
    val charging: Boolean,
    val full: Boolean,
    val pluggedIn: Boolean,
)

private val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

/** Battery level and charging state, updated whenever Android reports a change. */
@Composable
fun rememberBatteryState(): BatteryState {
    val context = LocalContext.current
    var state by remember {
        // With no receiver, this just returns Android's latest battery report.
        val latest = context.registerReceiver(null, batteryFilter)
        mutableStateOf(latest?.toBatteryState() ?: BatteryState(0, charging = false, full = false, pluggedIn = false))
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                state = intent.toBatteryState()
            }
        }
        // Battery reports come from the system, so the receiver needn't be open to other apps.
        ContextCompat.registerReceiver(context, receiver, batteryFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return state
}

private fun Intent.toBatteryState(): BatteryState {
    val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    val status = getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
    return BatteryState(
        percent = if (level >= 0 && scale > 0) level * 100 / scale else 0,
        charging = status == BatteryManager.BATTERY_STATUS_CHARGING,
        full = status == BatteryManager.BATTERY_STATUS_FULL,
        pluggedIn = getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0,
    )
}

/** Keeps the screen awake while [condition] holds, the way StandBy stays on while charging. */
@Composable
fun KeepScreenOnWhile(condition: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, condition) {
        view.keepScreenOn = condition
        onDispose { view.keepScreenOn = false }
    }
}
