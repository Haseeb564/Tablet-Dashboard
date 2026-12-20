package io.github.haseeb564.dashboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongSkipperTest {
    private fun song(title: String, position: Long = 0) =
        Track(title, "Artist", null, playing = true, canGoBack = true, canSkip = true, Progress(position, 0, 1f, 200_000))

    private val first = song("First").song
    private val second = song("Second").song

    @Test
    fun `a skip lasts until the music app reports another song`() {
        val skip = Skip("app", setOf(first), place = 60_000, to = song("Second"))
        assertFalse(skip.isOver(song("First", 60_500)))
        assertTrue(skip.isOver(song("Second")))
        // The guess was wrong, so show what's really playing.
        assertTrue(skip.isOver(song("Something else")))
    }

    @Test
    fun `the next song's place can arrive before its name`() {
        assertFalse(Skip("app", setOf(first), place = 60_000, to = song("Second")).isOver(song("First", 0)))
    }

    @Test
    fun `skipping twice doesn't stop at the song in between`() {
        val skip = Skip("app", setOf(first, second), place = 0, to = song("Third"))
        assertFalse(skip.isOver(song("Second")))
        assertTrue(skip.isOver(song("Third")))
    }

    @Test
    fun `going back can start the same song again`() {
        val skip = Skip("app", setOf(first), place = 60_000)
        assertFalse(skip.isOver(song("First", 60_500)))
        assertTrue(skip.isOver(song("First", 0)))
    }

    @Test
    fun `the same song can come twice in a row`() {
        assertTrue(Skip("app", setOf(first), place = 60_000, to = song("First")).isOver(song("First", 700)))
    }
}
