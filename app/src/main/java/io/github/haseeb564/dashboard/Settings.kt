package io.github.haseeb564.dashboard

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** The tiles beside the clock. These names are saved on the tablet, so renaming one loses its place. */
enum class TileKind { Battery, Weather, Calendar, Music }

/** From as dim as the screen goes to a quarter of full brightness. */
val NightBrightnessRange = 0.01f..0.25f

data class Settings(
    val clock: ClockStyle = ClockStyle.Digital,
    val hours: HourFormat = HourFormat.Tablet,
    val nightMode: Boolean = true,
    val nightBrightness: Float = NightBrightnessRange.start,
    val order: List<TileKind> = TileKind.entries,
    val hidden: Set<TileKind> = emptySet(),
    val tilesOnLeft: Boolean = false,
) {
    /** The tiles to show, from top to bottom. */
    val tiles get() = order.filterNot(hidden::contains)

    /** Moves a tile down the list, or up if [by] is negative. */
    fun move(tile: TileKind, by: Int): Settings {
        val from = order.indexOf(tile)
        val to = (from + by).coerceIn(order.indices)
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun show(tile: TileKind, visible: Boolean) = copy(hidden = if (visible) hidden - tile else hidden + tile)
}

/** The settings, kept on the tablet. Anything showing them redraws when they change. */
class SettingsStore(context: Context) {
    private val saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var settings by mutableStateOf(load())
        private set

    fun save(new: Settings) {
        settings = new
        saved.edit {
            putString("clock_style", new.clock.name)
            putString("hours", new.hours.name)
            putBoolean("night_mode", new.nightMode)
            putFloat("night_brightness", new.nightBrightness)
            putString("tile_order", new.order.joinToString(","))
            putString("hidden_tiles", new.hidden.joinToString(","))
            putBoolean("tiles_on_left", new.tilesOnLeft)
        }
    }

    private fun load(): Settings {
        val standard = Settings()
        return Settings(
            clock = saved.choice("clock_style", standard.clock),
            hours = saved.choice("hours", standard.hours),
            nightMode = saved.getBoolean("night_mode", standard.nightMode),
            nightBrightness = saved.getFloat("night_brightness", standard.nightBrightness).coerceIn(NightBrightnessRange),
            order = tileOrder(saved.getString("tile_order", null).orEmpty()),
            hidden = tilesNamed(saved.getString("hidden_tiles", null).orEmpty()).toSet(),
            tilesOnLeft = saved.getBoolean("tiles_on_left", standard.tilesOnLeft),
        )
    }
}

private inline fun <reified T : Enum<T>> SharedPreferences.choice(name: String, standard: T): T {
    val saved = getString(name, null)
    return enumValues<T>().find { it.name == saved } ?: standard
}

/** The saved order, with any tile it doesn't mention, such as one added in an update, at the end. */
internal fun tileOrder(names: String): List<TileKind> = (tilesNamed(names) + TileKind.entries).distinct()

private fun tilesNamed(names: String): List<TileKind> =
    names.split(",").mapNotNull { name -> TileKind.entries.find { it.name == name } }
