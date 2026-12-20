package io.github.haseeb564.dashboard

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.text.util.LocalePreferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** Approximate location is plenty for weather, so the app never asks for the precise one. */
const val WEATHER_PERMISSION = Manifest.permission.ACCESS_COARSE_LOCATION

private const val MINUTE = 60_000L
private const val CHECK_EVERY = 1 * MINUTE
private const val REFRESH_AFTER = 30 * MINUTE
private const val LOCATION_GOOD_FOR = 60 * MINUTE

// With no connection, keep showing the last weather for this long before saying so.
private const val TOO_OLD_AFTER = 180 * MINUTE

/** Temperatures are already in the unit the tablet's region uses. */
data class Weather(
    val temperature: Int,
    val high: Int,
    val low: Int,
    val rainChance: Int?,
    val code: Int,
    val isDay: Boolean,
)

sealed interface WeatherState {
    data object Loading : WeatherState
    data object NeedsPermission : WeatherState
    data object NoLocation : WeatherState
    data object NoConnection : WeatherState
    data class Ready(val weather: Weather) : WeatherState
}

private class Fetched(val weather: Weather, val at: Long) {
    val age get() = SystemClock.elapsedRealtime() - at
}

// Kept outside the screen, so turning the tablet doesn't fetch everything again.
private var latest: Fetched? = null

/** The weather where the tablet is, refreshed every half hour while the dashboard is on screen. */
@Composable
fun rememberWeatherState(): WeatherState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var state by remember {
        mutableStateOf(latest?.let { WeatherState.Ready(it.weather) } ?: WeatherState.Loading)
    }
    LaunchedEffect(context, lifecycleOwner) {
        // Starts again whenever the dashboard comes back to the front, including right after
        // the permission question closes, so a yes shows the weather straight away.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                state = loadWeather(context)
                delay(CHECK_EVERY)
            }
        }
    }
    return state
}

/** Where to get the weather for. Two decimals is about 1 km: no need to keep or send anything finer. */
private class Place(val latitude: String, val longitude: String) {
    constructor(location: Location) : this(
        String.format(Locale.ROOT, "%.2f", location.latitude),
        String.format(Locale.ROOT, "%.2f", location.longitude),
    )
}

// Android may not say where the tablet is while the dashboard is a screen saver, so remember the
// last place. The file stays on the tablet: this folder is left out of backups.
private fun placeFile(context: Context) = File(context.noBackupFilesDir, "weather-place")

private suspend fun rememberPlace(context: Context, place: Place) = withContext(Dispatchers.IO) {
    try {
        placeFile(context).writeText("${place.latitude},${place.longitude}")
    } catch (_: IOException) {
        // Storage is full. The weather still works, just not from a remembered place.
    }
}

private suspend fun lastPlace(context: Context): Place? = withContext(Dispatchers.IO) {
    try {
        val (latitude, longitude) = placeFile(context).readText().split(",").takeIf { it.size == 2 } ?: return@withContext null
        Place(latitude, longitude)
    } catch (_: IOException) {
        null
    }
}

private suspend fun loadWeather(context: Context): WeatherState {
    if (ContextCompat.checkSelfPermission(context, WEATHER_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
        withContext(Dispatchers.IO) { placeFile(context).delete() }
        return WeatherState.NeedsPermission
    }
    latest?.let { if (it.age < REFRESH_AFTER) return WeatherState.Ready(it.weather) }

    val place = findLocation(context)?.let { Place(it) }?.also { rememberPlace(context, it) } ?: lastPlace(context)
    val weather = place?.let { fetchWeather(it) }
    if (weather != null) latest = Fetched(weather, SystemClock.elapsedRealtime())

    val usable = latest?.takeIf { it.age < TOO_OLD_AFTER }
    return when {
        usable != null -> WeatherState.Ready(usable.weather)
        place == null -> WeatherState.NoLocation
        else -> WeatherState.NoConnection
    }
}

@SuppressLint("MissingPermission") // loadWeather checks it first.
private suspend fun findLocation(context: Context): Location? {
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    if (!LocationManagerCompat.isLocationEnabled(manager)) return null

    val providers = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        // Before Android 12, GPS is only for apps with precise location.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.GPS_PROVIDER)
    }.filter { LocationManagerCompat.hasProvider(manager, it) && manager.isProviderEnabled(it) }

    val lastKnown = providers
        .mapNotNull { manager.getLastKnownLocation(it) }
        .maxByOrNull { it.elapsedRealtimeNanos }
    if (lastKnown != null) {
        val age = SystemClock.elapsedRealtime() - lastKnown.elapsedRealtimeNanos / 1_000_000
        if (age < LOCATION_GOOD_FOR) return lastKnown
    }
    // An old location still beats none: a tablet on a charger has rarely moved.
    return providers.firstNotNullOfOrNull { manager.currentLocation(it) } ?: lastKnown
}

/** Asks one provider where the tablet is now. Android gives up with null after about 30 seconds. */
@SuppressLint("MissingPermission")
private suspend fun LocationManager.currentLocation(provider: String): Location? =
    suspendCancellableCoroutine { continuation ->
        val cancel = CancellationSignal()
        continuation.invokeOnCancellation { cancel.cancel() }
        LocationManagerCompat.getCurrentLocation(this, provider, cancel, { it.run() }) { location: Location? ->
            continuation.resume(location)
        }
    }

/** Weather from Open-Meteo, which needs no key or account. Null if it can't be reached. */
private suspend fun fetchWeather(place: Place): Weather? = withContext(Dispatchers.IO) {
    val fahrenheit = LocalePreferences.getTemperatureUnit() == LocalePreferences.TemperatureUnit.FAHRENHEIT
    val url = "https://api.open-meteo.com/v1/forecast" +
        "?latitude=${place.latitude}&longitude=${place.longitude}" +
        "&current=temperature_2m,weather_code,is_day" +
        "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
        "&temperature_unit=" + (if (fahrenheit) "fahrenheit" else "celsius") +
        "&timezone=auto&forecast_days=1"
    try {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            // Android's default here names the tablet's model and build.
            connection.setRequestProperty("User-Agent", "TabletDashboard")
            // Any error reply makes inputStream throw an IOException.
            parseWeather(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }
}

private fun parseWeather(json: String): Weather {
    val root = JSONObject(json)
    val current = root.getJSONObject("current")
    val daily = root.getJSONObject("daily")
    fun today(name: String) = daily.getJSONArray(name).getDouble(0).roundToInt()
    return Weather(
        temperature = current.getDouble("temperature_2m").roundToInt(),
        high = today("temperature_2m_max"),
        low = today("temperature_2m_min"),
        // Some places have no rain forecast.
        rainChance = daily.optJSONArray("precipitation_probability_max")
            ?.takeUnless { it.isNull(0) }
            ?.getInt(0),
        code = current.getInt("weather_code"),
        isDay = current.getInt("is_day") == 1,
    )
}

/** The weather code in words. Codes are the WMO ones listed at open-meteo.com/en/docs. */
val Weather.description: String
    get() = when (code) {
        0 -> if (isDay) "Sunny" else "Clear"
        1 -> if (isDay) "Mostly sunny" else "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        71 -> "Light snow"
        73, 77 -> "Snow"
        75 -> "Heavy snow"
        80, 81 -> "Showers"
        82 -> "Heavy showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> ""
    }

val Weather.icon: String
    get() = when (code) {
        0, 1 -> if (isDay) "☀️" else "🌙"
        2 -> if (isDay) "⛅" else "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "🌨️"
        95, 96, 99 -> "⛈️"
        else -> "☁️"
    }
