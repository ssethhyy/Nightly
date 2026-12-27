package com.nightly.app.domain

import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class InsightTone { Good, Neutral, Attention }

data class Insight(val title: String, val body: String, val tone: InsightTone)

enum class TipKind { Bedtime, Caffeine, Temperature, Screens, WindDown, Morning, Alcohol, Schedule }

data class Tip(val kind: TipKind, val title: String, val body: String)

/** Plain rules over last night's numbers. No AI, no network, and the same night always gives the same text. */
object SleepInsights {
    private const val HOUR = 3600

    /** The most useful thing to say first, followed by at most two more. */
    fun summarize(sleep: SleepNight): List<Insight> {
        val asleep = sleep.asleepSeconds
        val deep = sleep.shareOf(SleepStage.Deep)
        val rem = sleep.shareOf(SleepStage.Rem)
        val problems = mutableListOf<Insight>()
        val wins = mutableListOf<Insight>()

        if (asleep != null) {
            val slept = formatDuration(asleep)
            when {
                asleep < 6 * HOUR -> problems += Insight(
                    "You needed more sleep",
                    "You slept $slept. Most adults feel best with at least 7 hours.",
                    InsightTone.Attention,
                )
                asleep in (7 * HOUR)..(9 * HOUR + HOUR / 2) -> wins += Insight(
                    "You slept long enough",
                    "$slept is right in the healthy range for most adults.",
                    InsightTone.Good,
                )
            }
        }
        if (rem != null) {
            when {
                rem < 0.15f -> problems += Insight(
                    "You needed more REM sleep",
                    "REM was ${percent(rem)} of your sleep. It helps with memory and mood, and most of it comes late " +
                        "in the night, so sleeping a little longer helps.",
                    InsightTone.Attention,
                )
                rem >= 0.22f -> wins += Insight(
                    "You had plenty of REM sleep",
                    "REM was ${percent(rem)} of your sleep, a good sign for memory and mood today.",
                    InsightTone.Good,
                )
            }
        }
        if (deep != null) {
            when {
                deep < 0.10f -> problems += Insight(
                    "You were low on deep sleep",
                    "Deep sleep was ${percent(deep)} of your night. This is when your body does most of its repair, " +
                        "so you may feel less recovered today.",
                    InsightTone.Attention,
                )
                deep >= 0.18f -> wins += Insight(
                    "You had a lot of deep sleep",
                    "Deep sleep was ${percent(deep)} of your night, which suggests your body is well recovered.",
                    InsightTone.Good,
                )
            }
        }
        when (sleep.restlessness) {
            Restlessness.Restless -> problems += Insight(
                "Your night was restless",
                sleep.awakeCount?.let { "You woke up $it times. " }.orEmpty() +
                    "Broken sleep can leave you tired even after enough hours.",
                InsightTone.Attention,
            )
            Restlessness.Calm -> wins += Insight(
                "You slept calmly",
                "You barely woke up, so your sleep cycles could run their course.",
                InsightTone.Good,
            )
            else -> Unit
        }

        // A bad night leads with what went wrong. A good one leads with what went right.
        val ordered = if (sleep.score >= 80) wins + problems else problems + wins
        return ordered.take(3).ifEmpty {
            listOf(
                Insight(
                    "A steady night",
                    "Nothing stood out last night. Your sleep was close to average across the board.",
                    InsightTone.Neutral,
                ),
            )
        }
    }

    fun tipsForTonight(sleep: SleepNight?, goalMinutes: Int, limit: Int = 4): List<Tip> {
        val tips = LinkedHashSet<Tip>()
        val wake = sleep?.endedAt?.atOffset(sleep.offset)?.toLocalTime()
        if (wake != null) tips += bedtimeTip(wake, goalMinutes)

        if (sleep != null) {
            if ((sleep.shareOf(SleepStage.Deep) ?: 1f) < 0.13f) {
                tips += temperature
                tips += caffeine
            }
            if ((sleep.shareOf(SleepStage.Rem) ?: 1f) < 0.18f) {
                tips += alcohol
                tips += morning
            }
            if (sleep.restlessness == Restlessness.Restless) {
                tips += windDown
                tips += temperature
            }
            if ((sleep.asleepSeconds ?: Int.MAX_VALUE) < 7 * HOUR) tips += screens
        }
        // Fill up with general advice that changes from day to day.
        val general = listOf(caffeine, screens, schedule, morning, windDown, temperature, alcohol)
        val start = ((sleep?.night?.toEpochDay() ?: 0L) % general.size).toInt()
        for (i in general.indices) {
            if (tips.size >= limit) break
            tips += general[(start + i) % general.size]
        }
        return tips.take(limit)
    }

    private fun bedtimeTip(wake: LocalTime, goalMinutes: Int): Tip {
        // Fifteen minutes to fall asleep, rounded to the nearest five.
        val minute = wake.toSecondOfDay() / 60 - goalMinutes - 15
        val rounded = Math.floorMod(Math.round(minute / 5f) * 5, 24 * 60)
        val time = LocalTime.of(rounded / 60, rounded % 60).format(DateTimeFormatter.ofPattern("HH:mm"))
        return Tip(
            TipKind.Bedtime,
            "Lights out by $time",
            "That leaves room for ${formatDuration(goalMinutes * 60)} of sleep if you wake up at the same time.",
        )
    }

    private val caffeine = Tip(
        TipKind.Caffeine,
        "Finish caffeine by early afternoon",
        "It can stay in your body for 8 hours or more and makes sleep lighter.",
    )
    private val temperature = Tip(
        TipKind.Temperature,
        "Keep your bedroom cool",
        "Around 16 to 19°C helps your body settle into deep sleep.",
    )
    private val screens = Tip(
        TipKind.Screens,
        "Put screens away 30 minutes early",
        "Bright light and scrolling both push your bedtime later.",
    )
    private val windDown = Tip(
        TipKind.WindDown,
        "Give yourself time to wind down",
        "Slow breathing, stretching or a book for 10 minutes makes for a calmer night.",
    )
    private val morning = Tip(
        TipKind.Morning,
        "Get outside in the morning",
        "Daylight soon after waking helps set your body clock for tonight.",
    )
    private val alcohol = Tip(
        TipKind.Alcohol,
        "Skip the late drink",
        "Alcohol close to bedtime cuts into REM sleep and wakes you up later on.",
    )
    private val schedule = Tip(
        TipKind.Schedule,
        "Stick to your usual times",
        "Going to bed and waking up at regular times is one of the best things you can do for your sleep.",
    )

    private fun percent(share: Float) = "${Math.round(share * 100)}%"
}
