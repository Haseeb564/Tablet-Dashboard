package io.github.haseeb564.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

private val RowHeight = 64.dp

/**
 * How the clock looks, which tiles show and in what order, and night mode. Changes apply at once.
 *
 * While the brightness slider is held, [onTry] gets each brightness so the screen can show it.
 * [onTried] is called when it's let go.
 */
@Composable
internal fun SettingsScreen(
    store: SettingsStore,
    onTry: (Float) -> Unit,
    onTried: () -> Unit,
    onClose: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        val sideBySide = maxWidth > maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = if (sideBySide) 1100.dp else 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(R.drawable.ic_back, "Back to the dashboard", Modifier.offset(x = (-12).dp), onClick = onClose)
                    Text("Settings", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                }
                if (sideBySide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        Column(Modifier.weight(1f)) {
                            ClockSettings(store)
                            NightSettings(store, onTry, onTried)
                        }
                        Column(Modifier.weight(1f)) { TileSettings(store) }
                    }
                } else {
                    ClockSettings(store)
                    TileSettings(store)
                    NightSettings(store, onTry, onTried)
                }
            }
        }
    }
}

@Composable
private fun ClockSettings(store: SettingsStore) {
    Heading("Clock", "The calendar's times match the hours")
    Card {
        ChoiceRow(
            text = "Style",
            choices = mapOf(ClockStyle.Digital to "Digital", ClockStyle.Analogue to "Analogue"),
            chosen = store.settings.clock,
            onChoose = { store.save(store.settings.copy(clock = it)) },
        )
        ChoiceRow(
            text = "Hours",
            choices = mapOf(
                HourFormat.Tablet to "Like the tablet",
                HourFormat.TwentyFour to "24-hour",
                HourFormat.AmPm to "AM/PM",
            ),
            chosen = store.settings.hours,
            onChoose = { store.save(store.settings.copy(hours = it)) },
        )
    }
}

@Composable
private fun TileSettings(store: SettingsStore) {
    Heading("Tiles", "Drag a tile by its handle to move it")
    Card {
        ChoiceRow(
            text = "Side in landscape",
            choices = mapOf(true to "Left", false to "Right"),
            chosen = store.settings.tilesOnLeft,
            onChoose = { store.save(store.settings.copy(tilesOnLeft = it)) },
        )
        TileRows(store)
    }
}

@Composable
private fun NightSettings(store: SettingsStore, onTry: (Float) -> Unit, onTried: () -> Unit) {
    val settings = store.settings
    val context = LocalContext.current
    Heading("Night mode", "Dims the screen and turns it red")
    Card {
        val hasSensor = remember { hasLightSensor(context) }
        SwitchRow(
            text = if (hasSensor) "When the room is dark" else "From 10 pm to 7 am",
            checked = settings.nightMode,
            onChange = { store.save(store.settings.copy(nightMode = it)) },
            modifier = Modifier.padding(start = 24.dp).height(RowHeight),
        )
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)) {
            Text(
                text = "Brightness at night",
                color = if (settings.nightMode) Color.White else Dim,
                fontSize = 18.sp,
            )
            Text("Hold the slider to see how it looks", color = Dim, fontSize = 15.sp)
            val slider = rememberSliderState(settings.nightBrightness, 0, NightBrightnessRange)
            Slider(
                state = slider,
                onValueChange = {
                    slider.value = it
                    onTry(it)
                },
                onValueChangeFinished = onTried,
                enabled = settings.nightMode,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = TrackColor,
                    disabledThumbColor = Disabled,
                    disabledActiveTrackColor = Disabled,
                    disabledInactiveTrackColor = TrackColor,
                ),
                modifier = Modifier.semantics { contentDescription = "Brightness at night" },
            )
        }
    }
}

@Composable
private fun Heading(title: String, about: String) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 24.dp, top = 20.dp),
    )
    Text(about, color = Dim, fontSize = 15.sp, modifier = Modifier.padding(start = 24.dp, bottom = 8.dp))
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(TileColor), content = content)
}

@Composable
private fun TileRows(store: SettingsStore) {
    val settings = store.settings
    val rowHeight = with(LocalDensity.current) { RowHeight.toPx() }
    var held by remember { mutableStateOf<TileKind?>(null) }
    // How far the held row is from its place in the list.
    var offset by remember { mutableFloatStateOf(0f) }

    fun drag(tile: TileKind, distance: Float) {
        offset += distance
        // Once it's more than halfway over a neighbour, swap the two.
        while (true) {
            val step = if (offset > rowHeight / 2) 1 else if (offset < -rowHeight / 2) -1 else return
            val moved = store.settings.move(tile, step)
            if (moved == store.settings) {
                // Already at that end of the list.
                offset = step * rowHeight / 2
                return
            }
            store.save(moved)
            offset -= step * rowHeight
        }
    }

    for (tile in settings.order) {
        // The key keeps each row, and the drag it's in the middle of, when the order changes.
        key(tile) {
            Row(
                Modifier
                    .zIndex(if (held == tile) 1f else 0f)
                    .offset { IntOffset(0, if (held == tile) offset.roundToInt() else 0) }
                    .height(RowHeight)
                    .background(if (held == tile) TrackColor else TileColor),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(RowHeight)
                        .fillMaxHeight()
                        .draggable(
                            state = rememberDraggableState { drag(tile, it) },
                            orientation = Orientation.Vertical,
                            onDragStarted = {
                                held = tile
                                offset = 0f
                            },
                            onDragStopped = { held = null },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    // Screen readers get "move up" and "move down" on the row instead.
                    Icon(painterResource(R.drawable.ic_drag), null, Modifier.size(24.dp), tint = Dim)
                }
                SwitchRow(
                    text = tile.name,
                    checked = tile !in settings.hidden,
                    onChange = { store.save(store.settings.show(tile, it)) },
                    modifier = Modifier.fillMaxHeight().semantics {
                        customActions = listOf(
                            CustomAccessibilityAction("Move up") { store.save(store.settings.move(tile, -1)); true },
                            CustomAccessibilityAction("Move down") { store.save(store.settings.move(tile, 1)); true },
                        )
                    },
                )
            }
        }
    }
}

/** One of a few choices, side by side, with the chosen one lit up. */
@Composable
private fun <T> ChoiceRow(text: String, choices: Map<T, String>, chosen: T, onChoose: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(RowHeight).padding(start = 24.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Color.White, fontSize = 18.sp, modifier = Modifier.weight(1f))
        Row(Modifier.selectableGroup().clip(CircleShape).background(TrackColor)) {
            for ((choice, name) in choices) {
                val isChosen = choice == chosen
                Box(
                    Modifier
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(if (isChosen) Color.White else Color.Transparent)
                        .selectable(isChosen, role = Role.RadioButton, onClick = { onChoose(choice) })
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(name, color = if (isChosen) Color.Black else Color.White, fontSize = 15.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    Row(
        modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = if (checked) Color.White else Dim, fontSize = 18.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Green,
                uncheckedThumbColor = Dim,
                uncheckedTrackColor = TrackColor,
                uncheckedBorderColor = TrackColor,
            ),
        )
    }
}
