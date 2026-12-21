package com.scrollless.app.core.time

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Injectable time source. Wall-clock values are for calendar allocation only; ordering uses [monotonicMs]. */
interface DateProvider {
    fun now(): ZonedDateTime

    fun today(): LocalDate = now().toLocalDate()

    fun monotonicMs(): Long
}

class SystemDateProvider : DateProvider {
    override fun now(): ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())

    override fun monotonicMs(): Long = SystemClock.elapsedRealtime()
}

object LocalMidnight {
    /** Real elapsed time until the next local midnight; correct across DST because it uses instants. */
    fun millisUntilNextMidnight(now: ZonedDateTime): Long {
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        return Duration.between(now.toInstant(), nextMidnight.toInstant()).toMillis().coerceAtLeast(1L)
    }
}

/**
 * Emits the current local date and re-emits when it changes. Sleeps until the next local midnight,
 * capped at [maxWaitMs] so manual clock or timezone changes are picked up within that bound.
 */
fun observeLocalDate(dates: DateProvider, maxWaitMs: Long = 60L * 60L * 1000L): Flow<LocalDate> =
    flow {
        while (true) {
            val now = dates.now()
            emit(now.toLocalDate())
            delay(minOf(LocalMidnight.millisUntilNextMidnight(now), maxWaitMs))
        }
    }.distinctUntilChanged()
