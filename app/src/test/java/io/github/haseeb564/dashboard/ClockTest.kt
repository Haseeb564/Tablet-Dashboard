package io.github.haseeb564.dashboard

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class ClockTest {
    private fun check(hourHand: Float, minuteHand: Float, time: LocalTime) {
        assertEquals(hourHand, hourAngle(time), 0.001f)
        assertEquals(minuteHand, minuteAngle(time), 0.001f)
    }

    @Test
    fun bothHandsPointUpAtTwelve() {
        check(0f, 0f, LocalTime.MIDNIGHT)
        check(0f, 0f, LocalTime.NOON)
    }

    @Test
    fun theAfternoonLooksLikeTheMorning() {
        check(90f, 0f, LocalTime.of(3, 0))
        check(90f, 0f, LocalTime.of(15, 0))
    }

    @Test
    fun theHourHandMovesBetweenHours() {
        check(315f, 180f, LocalTime.of(10, 30))
        check(359.5f, 354f, LocalTime.of(23, 59))
    }
}
