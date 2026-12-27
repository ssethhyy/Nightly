package com.nightly.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** What Garmin's Personal API reports for one night. It has a score and totals, but no stage timeline. */
data class GarminSleep(
    val night: LocalDate,
    val startedAt: Instant,
    val endedAt: Instant,
    val offset: ZoneOffset,
    val asleepSeconds: Int,
    val deepSeconds: Int?,
    val lightSeconds: Int?,
    val remSeconds: Int?,
    val awakeSeconds: Int?,
    val awakeCount: Int?,
    val score: Int?,
    val restlessness: Restlessness?,
    val avgHeartRate: Float?,
    val avgSpo2: Float?,
    val avgRespiration: Float?,
)

/** One Health Connect sleep session. */
data class HealthSleep(
    val night: LocalDate,
    val startedAt: Instant,
    val endedAt: Instant,
    val offset: ZoneOffset,
    val packageName: String,
    val stages: List<StageSegment>,
    val avgHeartRate: Float? = null,
    val avgSpo2: Float? = null,
    val avgRespiration: Float? = null,
)

object SleepMerger {
    const val GARMIN_PACKAGE = "com.garmin.android.apps.connectmobile"
    private const val MIN_SLEEP_SECONDS = 60 * 60L

    /** Garmin wins. Without it, sessions with stages beat ones without, and then the longest one is used. */
    fun pickSession(sessions: List<HealthSleep>): HealthSleep? = sessions
        .filter { it.endedAt.epochSecond - it.startedAt.epochSecond >= MIN_SLEEP_SECONDS }
        .maxWithOrNull(
            compareBy<HealthSleep> { it.packageName == GARMIN_PACKAGE }
                .thenBy { it.stages.isNotEmpty() }
                .thenBy { it.endedAt.epochSecond - it.startedAt.epochSecond },
        )

    fun merge(garmin: GarminSleep?, sessions: List<HealthSleep>): SleepNight? {
        if (garmin == null) return pickSession(sessions)?.let(::fromHealthConnect)
        // Only a timeline of the same sleep may be attached to Garmin's numbers.
        val timeline = sessions
            .filter { it.stages.isNotEmpty() && overlapShare(garmin, it) >= 0.8f }
            .let(::pickSession)
        return fromGarmin(garmin, timeline?.stages.orEmpty())
    }

    private fun fromGarmin(g: GarminSleep, stages: List<StageSegment>): SleepNight {
        val score = g.score
            ?: SleepScorer.score(g.asleepSeconds, g.awakeSeconds, g.deepSeconds, g.remSeconds, g.awakeCount)
        return SleepNight(
            night = g.night,
            score = score,
            scoreSource = if (g.score != null) ScoreSource.Garmin else ScoreSource.Nightly,
            source = SleepSource.Garmin,
            startedAt = g.startedAt,
            endedAt = g.endedAt,
            offset = g.offset,
            asleepSeconds = g.asleepSeconds,
            deepSeconds = g.deepSeconds,
            lightSeconds = g.lightSeconds,
            remSeconds = g.remSeconds,
            awakeSeconds = g.awakeSeconds,
            awakeCount = g.awakeCount,
            restlessness = g.restlessness
                ?: SleepScorer.restlessness(g.asleepSeconds, g.awakeSeconds, g.awakeCount),
            avgHeartRate = g.avgHeartRate,
            avgSpo2 = g.avgSpo2,
            avgRespiration = g.avgRespiration,
            stages = stages,
        )
    }

    fun fromHealthConnect(session: HealthSleep): SleepNight {
        val stages = session.stages
        fun total(stage: SleepStage) = stages.filter { it.stage == stage }.sumOf { it.seconds }.toInt()

        val hasStages = stages.any { it.stage != SleepStage.Awake }
        val inBed = (session.endedAt.epochSecond - session.startedAt.epochSecond).toInt()
        val awake = if (hasStages) total(SleepStage.Awake) else null
        val deep = if (hasStages) total(SleepStage.Deep) else null
        val light = if (hasStages) total(SleepStage.Light) else null
        val rem = if (hasStages) total(SleepStage.Rem) else null
        val asleep = if (hasStages) deep!! + light!! + rem!! else inBed
        val awakeCount = if (hasStages) countWakeUps(stages) else null
        return SleepNight(
            night = session.night,
            score = SleepScorer.score(asleep, awake, deep, rem, awakeCount),
            scoreSource = ScoreSource.Nightly,
            source = SleepSource.HealthConnect,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            offset = session.offset,
            asleepSeconds = asleep,
            deepSeconds = deep,
            lightSeconds = light,
            remSeconds = rem,
            awakeSeconds = awake,
            awakeCount = awakeCount,
            restlessness = SleepScorer.restlessness(asleep, awake, awakeCount),
            avgHeartRate = session.avgHeartRate,
            avgSpo2 = session.avgSpo2,
            avgRespiration = session.avgRespiration,
            stages = stages,
        )
    }

    /** Awake time before falling asleep and after the final wake-up does not count. */
    private fun countWakeUps(stages: List<StageSegment>): Int {
        val first = stages.indexOfFirst { it.stage != SleepStage.Awake }
        val last = stages.indexOfLast { it.stage != SleepStage.Awake }
        return (first..last).count { i ->
            stages[i].stage == SleepStage.Awake && stages[i - 1].stage != SleepStage.Awake
        }
    }

    private fun overlapShare(g: GarminSleep, h: HealthSleep): Float {
        val overlap = minOf(g.endedAt, h.endedAt).epochSecond - maxOf(g.startedAt, h.startedAt).epochSecond
        val longest = maxOf(
            g.endedAt.epochSecond - g.startedAt.epochSecond,
            h.endedAt.epochSecond - h.startedAt.epochSecond,
        )
        return if (longest <= 0) 0f else overlap.coerceAtLeast(0) / longest.toFloat()
    }
}
