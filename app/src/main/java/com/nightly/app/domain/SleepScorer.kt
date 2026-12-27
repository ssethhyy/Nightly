package com.nightly.app.domain

import kotlin.math.roundToInt

/**
 * Nightly's own 0-100 score, for sources that do not provide one (Health Connect has no score field).
 *
 * It measures everyone against the same targets, so scores can be compared fairly between friends.
 * When a source has no stage data the missing parts are left out and the rest is scaled up.
 */
object SleepScorer {
    fun score(
        asleepSeconds: Int,
        awakeSeconds: Int?,
        deepSeconds: Int?,
        remSeconds: Int?,
        awakeCount: Int?,
    ): Int {
        if (asleepSeconds <= 0) return 0
        val parts = buildList {
            add(50f to durationQuality(asleepSeconds / 3600f))
            deepSeconds?.let { add(15f to ramp(it / asleepSeconds.toFloat(), 0.03f, 0.16f)) }
            remSeconds?.let { add(15f to ramp(it / asleepSeconds.toFloat(), 0.05f, 0.21f)) }
            awakeSeconds?.let {
                val efficiency = asleepSeconds / (asleepSeconds + it).toFloat()
                add(15f to ramp(efficiency, 0.75f, 0.95f))
            }
            awakeCount?.let { add(5f to 1f - ramp(it.toFloat(), 1f, 8f)) }
        }
        val weight = parts.sumOf { it.first.toDouble() }
        val earned = parts.sumOf { (it.first * it.second).toDouble() }
        return (earned / weight * 100).roundToInt().coerceIn(0, 100)
    }

    fun restlessness(asleepSeconds: Int, awakeSeconds: Int?, awakeCount: Int?): Restlessness? {
        if (awakeSeconds == null || awakeCount == null || asleepSeconds <= 0) return null
        val awakeShare = awakeSeconds / (asleepSeconds + awakeSeconds).toFloat()
        return when {
            awakeCount >= 7 || awakeShare > 0.12f -> Restlessness.Restless
            awakeCount <= 2 && awakeShare < 0.06f -> Restlessness.Calm
            else -> Restlessness.Some
        }
    }

    private fun durationQuality(hours: Float): Float =
        if (hours <= 9.5f) ramp(hours, 3f, 7.75f) else 1f - 0.4f * ramp(hours, 9.5f, 12f)

    private fun ramp(value: Float, from: Float, to: Float): Float =
        ((value - from) / (to - from)).coerceIn(0f, 1f)
}

enum class ScoreTier(val label: String) {
    Stellar("Stellar"),
    Great("Great"),
    Fair("Fair"),
    Low("Rough");

    companion object {
        fun of(score: Int): ScoreTier = when {
            score >= 90 -> Stellar
            score >= 80 -> Great
            score >= 60 -> Fair
            else -> Low
        }
    }
}
