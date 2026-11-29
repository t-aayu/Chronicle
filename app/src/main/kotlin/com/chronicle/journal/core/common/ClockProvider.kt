package com.chronicle.journal.core.common

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Injectable time and timezone provider for deterministic domain logic and testing.
 * Production code must never call Instant.now() or LocalDate.now() directly.
 */
interface ClockProvider {
    val clock: Clock
    val zoneId: ZoneId

    fun nowInstant(): Instant = Instant.now(clock)
    fun todayLocalDate(): LocalDate = LocalDate.now(clock.withZone(zoneId))
    fun nowLocalDateTime(): LocalDateTime = LocalDateTime.now(clock.withZone(zoneId))
}

class SystemClockProvider(
    override val clock: Clock = Clock.systemUTC(),
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
) : ClockProvider {
    override val zoneId: ZoneId
        get() = zoneProvider()
}
