package io.github.haseeb564.dashboard

import io.github.haseeb564.dashboard.TileKind.Battery
import io.github.haseeb564.dashboard.TileKind.Calendar
import io.github.haseeb564.dashboard.TileKind.Music
import io.github.haseeb564.dashboard.TileKind.Weather
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test
    fun startsWithEveryTile() = assertEquals(listOf(Battery, Weather, Calendar, Music), Settings().tiles)

    @Test
    fun movesATileUpAndDown() {
        assertEquals(listOf(Battery, Weather, Music, Calendar), Settings().move(Music, -1).order)
        assertEquals(listOf(Weather, Calendar, Battery, Music), Settings().move(Battery, 2).order)
    }

    @Test
    fun staysPutAtEitherEnd() {
        assertEquals(Settings(), Settings().move(Battery, -1))
        assertEquals(Settings(), Settings().move(Music, 1))
    }

    @Test
    fun aHiddenTileKeepsItsPlace() {
        val hidden = Settings().show(Weather, false)
        assertEquals(listOf(Battery, Calendar, Music), hidden.tiles)
        assertEquals(Settings(), hidden.show(Weather, true))
    }

    @Test
    fun readsASavedOrder() {
        assertEquals(listOf(Music, Battery, Calendar, Weather), tileOrder("Music,Battery,Calendar,Weather"))
        assertEquals(TileKind.entries, tileOrder(""))
    }

    @Test
    fun copesWithTilesAddedOrRemovedByAnUpdate() {
        assertEquals(listOf(Music, Weather, Battery, Calendar), tileOrder("Music,Gone,Weather"))
    }
}
