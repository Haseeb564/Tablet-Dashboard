package io.github.haseeb564.dashboard

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicTest {
    private val playing = Progress(position = 50_000, measuredAt = 1_000, speed = 1f, duration = 200_000)

    private fun check(expected: Float, actual: Float) = assertEquals(expected, actual, 0.0001f)

    @Test
    fun `a playing song moves on from where it was last measured`() {
        check(0.25f, playing.fractionAt(1_000))
        check(0.5f, playing.fractionAt(51_000))
    }

    @Test
    fun `a paused song stays where it is`() {
        check(0.25f, playing.copy(speed = 0f).fractionAt(500_000))
    }

    @Test
    fun `a podcast at double speed moves twice as fast`() {
        check(0.75f, playing.copy(speed = 2f).fractionAt(51_000))
    }

    @Test
    fun `song times read like a clock`() {
        assertEquals("0:00", songTime(999))
        assertEquals("3:05", songTime(185_000))
        assertEquals("1:02:09", songTime(3_729_000))
    }

    @Test
    fun `only huge covers are loaded smaller`() {
        assertEquals(1, coverSampleSize(640, 640))
        assertEquals(1, coverSampleSize(2048, 1200))
        assertEquals(2, coverSampleSize(3000, 3000))
        assertEquals(4, coverSampleSize(1000, 5000))
        // The size of something that isn't a picture.
        assertEquals(1, coverSampleSize(-1, -1))
    }

    @Test
    fun `the bar never goes past either end`() {
        check(1f, playing.fractionAt(900_000))
        check(0f, playing.copy(position = 0).fractionAt(0))
    }
}
