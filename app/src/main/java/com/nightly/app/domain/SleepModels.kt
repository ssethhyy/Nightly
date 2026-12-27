package com.nightly.app.domain

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

enum class SleepStage(val key: String) {
    Awake("awake"),
    Rem("rem"),
    Light("light"),
    Deep("deep");

    companion object {
        fun fromKey(key: String): SleepStage? = entries.firstOrNull { it.key == key }
    }
}

/** Times are epoch seconds, or seconds since falling asleep when the bedtime is hidden. */
data class StageSegment(val stage: SleepStage, val start: Long, val end: Long) {
    val seconds: Long get() = end - start
}

enum class SleepSource(val key: String) {
    Garmin("garmin"),
    HealthConnect("health_connect");

    companion object {
        fun fromKey(key: String): SleepSource = entries.firstOrNull { it.key == key } ?: HealthConnect
    }
}

enum class ScoreSource(val key: String) {
    Garmin("garmin"),
    Nightly("nightly");

    companion object {
        fun fromKey(key: String): ScoreSource = entries.firstOrNull { it.key == key } ?: Nightly
    }
}

enum class Restlessness(val key: String) {
    Calm("calm"),
    Some("some"),
    Restless("restless");

    companion object {
        fun fromKey(key: String?): Restlessness? = entries.firstOrNull { it.key == key }
    }
}

/**
 * One night of sleep. Anything a friend has hidden, or a device did not measure, is null.
 *
 * @property night the local date the person woke up on
 */
data class SleepNight(
    val night: LocalDate,
    val score: Int,
    val scoreSource: ScoreSource,
    val source: SleepSource,
    val startedAt: Instant? = null,
    val endedAt: Instant? = null,
    val offset: ZoneOffset = ZoneOffset.UTC,
    val asleepSeconds: Int? = null,
    val deepSeconds: Int? = null,
    val lightSeconds: Int? = null,
    val remSeconds: Int? = null,
    val awakeSeconds: Int? = null,
    val awakeCount: Int? = null,
    val restlessness: Restlessness? = null,
    val avgHeartRate: Float? = null,
    val avgSpo2: Float? = null,
    val avgRespiration: Float? = null,
    val stages: List<StageSegment> = emptyList(),
) {
    val hasStageTotals: Boolean get() = deepSeconds != null && lightSeconds != null

    fun secondsIn(stage: SleepStage): Int? = when (stage) {
        SleepStage.Awake -> awakeSeconds
        SleepStage.Rem -> remSeconds
        SleepStage.Light -> lightSeconds
        SleepStage.Deep -> deepSeconds
    }

    /** Share of time asleep, from 0 to 1. */
    fun shareOf(stage: SleepStage): Float? {
        val total = asleepSeconds?.takeIf { it > 0 } ?: listOfNotNull(deepSeconds, lightSeconds, remSeconds).sum()
        if (total <= 0) return null
        return secondsIn(stage)?.let { it / total.toFloat() }
    }
}

object NightClock {
    /** Before this hour people are still in bed, so "last night" stays on the previous one. */
    const val ROLLOVER_HOUR = 4L

    fun lastNight(clock: Clock = Clock.systemDefaultZone()): LocalDate =
        LocalDateTime.now(clock).minus(Duration.ofHours(ROLLOVER_HOUR)).toLocalDate()
}

fun formatDuration(seconds: Int): String {
    val minutes = (seconds + 30) / 60
    val hours = minutes / 60
    return when {
        hours == 0 -> "${minutes}m"
        minutes % 60 == 0 -> "${hours}h"
        else -> "${hours}h ${minutes % 60}m"
    }
}
