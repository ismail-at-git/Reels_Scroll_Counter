package com.scrollless.app.core.time

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class MidnightTest {

    private val newYork = ZoneId.of("America/New_York")

    @Test
    fun ordinary_day_waits_until_next_local_midnight() {
        val now = ZonedDateTime.of(LocalDateTime.of(2026, 3, 7, 10, 0), newYork)
        assertEquals(14L * 60 * 60 * 1000, LocalMidnight.millisUntilNextMidnight(now))
    }

    @Test
    fun dst_start_day_is_only_23_hours_long() {
        // 2026-03-08 is the US spring-forward day. From 00:30 EST to the next midnight is 22.5 hours.
        val now = ZonedDateTime.of(LocalDateTime.of(2026, 3, 8, 0, 30), newYork)
        assertEquals(22L * 60 * 60 * 1000 + 30L * 60 * 1000, LocalMidnight.millisUntilNextMidnight(now))
    }

    @Test
    fun today_follows_the_supplied_zone_not_utc() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        // 2026-06-01 23:30 in New York is already 2026-06-02 in Tokyo.
        val instant = ZonedDateTime.of(LocalDateTime.of(2026, 6, 1, 23, 30), newYork).toInstant()
        assertEquals("2026-06-02", ZonedDateTime.ofInstant(instant, tokyo).toLocalDate().toString())
        assertEquals("2026-06-01", ZonedDateTime.ofInstant(instant, newYork).toLocalDate().toString())
    }
}
