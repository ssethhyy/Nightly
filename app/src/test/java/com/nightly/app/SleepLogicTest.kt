package com.nightly.app

import com.nightly.app.data.GarminSleepParser
import com.nightly.app.data.SleepSync
import com.nightly.app.data.Standing
import com.nightly.app.domain.GarminSleep
import com.nightly.app.domain.HealthSleep
import com.nightly.app.domain.InsightTone
import com.nightly.app.domain.NightClock
import com.nightly.app.domain.Restlessness
import com.nightly.app.domain.ScoreSource
import com.nightly.app.domain.SleepInsights
import com.nightly.app.domain.SleepMerger
import com.nightly.app.domain.SleepNight
import com.nightly.app.domain.SleepScorer
import com.nightly.app.domain.SleepSource
import com.nightly.app.domain.SleepStage
import com.nightly.app.domain.StageSegment
import com.nightly.app.domain.formatDuration
import com.nightly.app.ui.ranked
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val H = 3600
private val NIGHT = LocalDate.of(2026, 12, 27)
private val START = Instant.parse("2026-12-26T23:00:00Z")

class SleepLogicTest {
    private fun garmin(score: Int? = 84) = GarminSleep(
        NIGHT, START, START.plusSeconds(8L * H), ZoneOffset.UTC,
        asleepSeconds = 7 * H, deepSeconds = 4000, lightSeconds = 15200, remSeconds = 6000, awakeSeconds = H,
        awakeCount = 2, score = score, restlessness = null, avgHeartRate = null, avgSpo2 = null, avgRespiration = null,
    )

    private fun health(pkg: String = "other", startShift: Long = 0, hours: Long = 8, stages: Boolean = true): HealthSleep {
        val s = START.plusSeconds(startShift)
        val e = s.epochSecond
        return HealthSleep(
            NIGHT, s, s.plusSeconds(hours * H), ZoneOffset.UTC, pkg,
            if (stages) {
                listOf(
                    StageSegment(SleepStage.Awake, e, e + 600),
                    StageSegment(SleepStage.Light, e + 600, e + 4 * H),
                    StageSegment(SleepStage.Awake, e + 4 * H, e + 4 * H + 300),
                    StageSegment(SleepStage.Deep, e + 4 * H + 300, e + 6 * H),
                    StageSegment(SleepStage.Rem, e + 6 * H, e + hours * H),
                )
            } else {
                emptyList()
            },
        )
    }

    @Test fun `a full night scores high and a short one low`() {
        assertEquals(100, SleepScorer.score(8 * H, 600, 5400, 6600, 1))
        assertTrue(SleepScorer.score(4 * H, 3600, 1000, 1500, 7) < 45)
        assertEquals(0, SleepScorer.score(0, null, null, null, null))
    }

    @Test fun `missing stages do not lower the score`() =
        assertEquals(100, SleepScorer.score(8 * H, null, null, null, null))

    @Test fun `garmin score wins and gets the health connect timeline`() {
        val night = SleepMerger.merge(garmin(), listOf(health(SleepMerger.GARMIN_PACKAGE)))!!
        assertEquals(84, night.score)
        assertEquals(ScoreSource.Garmin, night.scoreSource)
        assertEquals(SleepSource.Garmin, night.source)
        assertEquals(5, night.stages.size)
        assertEquals(4000, night.deepSeconds)
    }

    @Test fun `a timeline of another sleep is not attached`() {
        val night = SleepMerger.merge(garmin(), listOf(health(startShift = 5L * H, hours = 7)))!!
        assertTrue(night.stages.isEmpty())
    }

    @Test fun `garmin without a score is estimated and says so`() =
        assertEquals(ScoreSource.Nightly, SleepMerger.merge(garmin(null), emptyList())!!.scoreSource)

    @Test fun `health connect alone works and ignores awake time before sleep`() {
        val night = SleepMerger.merge(null, listOf(health()))!!
        assertEquals(1, night.awakeCount)
        assertEquals(8 * H - 900, night.asleepSeconds)
        assertEquals(ScoreSource.Nightly, night.scoreSource)
    }

    @Test fun `garmin's own session is preferred, naps are ignored`() {
        val picked = SleepMerger.pickSession(listOf(health("a", hours = 10), health(SleepMerger.GARMIN_PACKAGE)))
        assertEquals(SleepMerger.GARMIN_PACKAGE, picked!!.packageName)
        val nap = HealthSleep(NIGHT, START, START.plusSeconds(1800), ZoneOffset.UTC, "a", emptyList())
        assertNull(SleepMerger.merge(null, listOf(nap)))
        assertNull(SleepMerger.merge(null, emptyList()))
    }

    @Test fun `combine fills each night from its best source`() {
        val nights = SleepSync.combine(
            listOf(garmin()), listOf(health().copy(night = NIGHT.minusDays(1))), NIGHT.minusDays(2), NIGHT,
        )
        assertEquals(listOf(NIGHT.minusDays(1), NIGHT), nights.map { it.night })
        assertEquals(listOf(SleepSource.HealthConnect, SleepSource.Garmin), nights.map { it.source })
    }

    @Test fun `parses a garmin night`() {
        val sleep = GarminSleepParser.parse(
            Json.parseToJsonElement(
                """{"calendarDate":"2026-12-27","sleepTimeSeconds":26000,"sleepStartTimestampGMT":1798326000000,
                "sleepEndTimestampGMT":1798354800000,"sleepEndTimestampLocal":1798358400000,"deepSleepSeconds":5000,
                "lightSleepSeconds":15000,"remSleepSeconds":6000,"awakeSleepSeconds":900,"awakeCount":2,
                "deviceRemCapable":true,"averageSpO2Value":96.0,"averageRespirationValue":14.0,"avgHeartRate":51.0,
                "sleepScores":{"overall":{"value":88,"qualifierKey":"GOOD"},"restlessness":{"qualifierKey":"FAIR"}}}""",
            ).jsonObject,
        )!!
        assertEquals(88, sleep.score)
        assertEquals(6000, sleep.remSeconds)
        assertEquals(ZoneOffset.ofHours(1), sleep.offset)
        assertEquals(Restlessness.Some, sleep.restlessness)
        assertEquals(96f, sleep.avgSpo2)
    }

    @Test fun `reads garmin text dates and survives missing fields`() {
        val sleep = GarminSleepParser.parse(
            Json.parseToJsonElement(
                """{"calendarDate":"2026-12-27","sleepTimeSeconds":26000,"sleepStartTimestampGMT":"2026-12-26T23:00:00.0",
                "sleepEndTimestampGMT":"2026-12-27T07:00:00.0","remSleepSeconds":0,"deviceRemCapable":false,
                "sleepScores":null,"deepSleepSeconds":null}""",
            ).jsonObject,
        )!!
        assertEquals(START, sleep.startedAt)
        assertNull(sleep.score)
        assertNull(sleep.remSeconds)
        assertNull(sleep.deepSeconds)
        assertNull(GarminSleepParser.parse(Json.parseToJsonElement("""{"calendarDate":"2026-12-27"}""").jsonObject))
    }

    private fun night(score: Int, asleep: Int, deep: Int, rem: Int, rest: Restlessness) = SleepNight(
        NIGHT, score, ScoreSource.Garmin, SleepSource.Garmin, START, START.plusSeconds(8L * H),
        asleepSeconds = asleep, deepSeconds = deep, lightSeconds = asleep - deep - rem, remSeconds = rem,
        awakeSeconds = 600, awakeCount = 4, restlessness = rest,
    )

    @Test fun `summary leads with wins on good nights and problems on bad ones`() {
        val good = SleepInsights.summarize(night(90, 8 * H, 6000, 7000, Restlessness.Calm))
        assertEquals(InsightTone.Good, good.first().tone)
        assertTrue(good.any { it.title == "You had a lot of deep sleep" })
        val bad = SleepInsights.summarize(night(50, 5 * H, 1000, 1500, Restlessness.Restless))
        assertTrue(bad.size <= 3 && bad.all { it.tone == InsightTone.Attention })
        val scoreOnly = SleepNight(NIGHT, 70, ScoreSource.Garmin, SleepSource.Garmin)
        assertEquals("A steady night", SleepInsights.summarize(scoreOnly).single().title)
    }

    @Test fun `tips always give four, with bedtime from the wake-up time`() {
        val tips = SleepInsights.tipsForTonight(night(50, 5 * H, 1000, 1500, Restlessness.Restless), 480)
        assertEquals(4, tips.size)
        // Woke at 07:00, minus 8 hours and 15 minutes.
        assertEquals("Lights out by 22:45", tips.first().title)
        assertEquals(4, SleepInsights.tipsForTonight(null, 480).size)
    }

    @Test fun `last night changes at four in the morning`() {
        fun at(time: String) = NightClock.lastNight(Clock.fixed(Instant.parse(time), ZoneOffset.UTC))
        assertEquals(LocalDate.of(2026, 12, 26), at("2026-12-27T03:59:00Z"))
        assertEquals(NIGHT, at("2026-12-27T04:00:00Z"))
    }

    @Test fun `durations round to the minute`() =
        assertEquals(listOf("45m", "8h", "7h 1m"), listOf(2700, 8 * H, 7 * H + 45).map(::formatDuration))

    @Test fun `equal scores share the crown and people asleep have no rank`() {
        val rows = listOf(90, 90, 80, null).mapIndexed { i, s -> Standing("$i", "P$i", isMe = false, score = s) }
        assertEquals(listOf(1, 1, 3, null), rows.ranked().map { it.rank })
    }
}
