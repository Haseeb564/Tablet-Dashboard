package io.github.haseeb564.dashboard

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class NightTest {
    private fun darknessOf(vararg lux: Float) = runBlocking { darkness(flowOf(*lux.toTypedArray())).toList() }

    @Test
    fun followsTheLight() = assertEquals(listOf(false, true, false), darknessOf(200f, 0f, 150f))

    @Test
    fun dimLightKeepsWhateverItWas() {
        assertEquals(listOf(true), darknessOf(1f, 5f, 9f, 2f))
        assertEquals(listOf(false), darknessOf(50f, 9f, 5f, 12f))
    }

    @Test
    fun startsAsDayInDimLight() = assertEquals(listOf(false), darknessOf(6f))

    @Test
    fun lateMeansTenToSeven() {
        assertTrue(isLate(LocalTime.of(22, 0)))
        assertTrue(isLate(LocalTime.of(6, 59)))
        assertFalse(isLate(LocalTime.of(7, 0)))
        assertFalse(isLate(LocalTime.of(21, 59)))
    }
}
