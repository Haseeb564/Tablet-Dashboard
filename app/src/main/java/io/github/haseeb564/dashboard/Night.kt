package io.github.haseeb564.dashboard

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.service.dreams.DreamService
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.scan
import java.time.LocalTime

// Light levels in lux. A room with one lamp on is around 20 to 50, and a dark bedroom is under 1.
// The gap between the two stops the screen flickering back and forth in dim light.
private const val DARK_BELOW = 3f
private const val BRIGHT_ABOVE = 10f

// How long the light has to stay changed, so a hand over the sensor doesn't count as night.
private const val DARK_FOR = 10_000L
private const val BRIGHT_FOR = 2_000L

/** Whether the room is dark, or on tablets with no light sensor, whether it's late. */
@Composable
fun rememberIsNight(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var night by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(context, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val sensors = context.getSystemService(SensorManager::class.java)
            val sensor = sensors?.getDefaultSensor(Sensor.TYPE_LIGHT)
            if (sensor == null) {
                while (true) {
                    night = isLate(LocalTime.now())
                    delay(60_000)
                }
            }
            var settled = false
            darkness(lightLevels(sensors, sensor)).collectLatest { dark ->
                // Believe the first reading at once, so it never starts bright in a dark room.
                if (settled) delay(if (dark) DARK_FOR else BRIGHT_FOR)
                settled = true
                night = dark
            }
        }
    }
    return night
}

private fun lightLevels(sensors: SensorManager, sensor: Sensor): Flow<Float> = callbackFlow {
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            trySend(event.values[0])
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }
    sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    awaitClose { sensors.unregisterListener(listener) }
}.conflate()

/** Turns light levels into dark or not. In between the two limits, it stays as it was. */
internal fun darkness(lux: Flow<Float>): Flow<Boolean> = lux
    .scan(null as Boolean?) { wasDark, level ->
        when {
            level < DARK_BELOW -> true
            level > BRIGHT_ABOVE -> false
            else -> wasDark ?: false
        }
    }
    .filterNotNull()
    .distinctUntilChanged()

internal fun isLate(time: LocalTime) = time.hour >= 22 || time.hour < 7

/** At night, fades everything to red, which is easier on the eyes in the dark. */
@Composable
fun NightLook(night: Boolean, content: @Composable () -> Unit) {
    val amount by animateFloatAsState(if (night) 1f else 0f, tween(1_500), label = "night")
    Box(
        Modifier.graphicsLayer {
            colorFilter = if (amount == 0f) null else ColorFilter.colorMatrix(nightColors(amount))
        },
    ) { content() }
}

/** Keeps how bright each colour looks but shows it in red. [amount] goes from 0 (day) to 1 (night). */
private fun nightColors(amount: Float): ColorMatrix {
    val day = 1 - amount
    return ColorMatrix(
        floatArrayOf(
            day + 0.30f * amount, 0.59f * amount, 0.11f * amount, 0f, 0f,
            0f, day, 0f, 0f, 0f,
            0f, 0f, day, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

fun hasLightSensor(context: Context): Boolean =
    context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_LIGHT) != null

/** Turns the screen down to [brightness] at night. By day, Android goes back to choosing it. */
@Composable
fun DimScreenAtNight(night: Boolean, brightness: Float) {
    val window = LocalActivity.current?.window ?: (LocalContext.current as? DreamService)?.window
    DisposableEffect(window, night, brightness) {
        fun setBrightness(level: Float) {
            window?.let { it.attributes = it.attributes.apply { screenBrightness = level } }
        }
        setBrightness(if (night) brightness else BRIGHTNESS_OVERRIDE_NONE)
        onDispose { setBrightness(BRIGHTNESS_OVERRIDE_NONE) }
    }
}
