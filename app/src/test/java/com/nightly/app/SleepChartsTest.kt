package com.nightly.app

import com.nightly.app.data.NightScore
import com.nightly.app.domain.SleepStage.Deep
import com.nightly.app.domain.SleepStage.Light
import com.nightly.app.domain.SleepStage.Rem
import com.nightly.app.domain.StageSegment
import com.nightly.app.ui.components.joined
import com.nightly.app.ui.components.ringAngles
import com.nightly.app.ui.components.weekOf
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepChartsTest {
    @Test fun `short breaks between stages are closed and long ones stay`() {
        val night = listOf(
            StageSegment(Light, 0, 600),
            StageSegment(Light, 600, 1200),
            StageSegment(Deep, 1230, 3000),
            StageSegment(Rem, 4000, 5000),
        )
        assertEquals(
            listOf(StageSegment(Light, 0, 1230), StageSegment(Deep, 1230, 3000), StageSegment(Rem, 4000, 5000)),
            night.joined(),
        )
    }

    @Test fun `the ring is always full and small stages can be seen`() {
        listOf(listOf(60, 14000, 6000, 5000), listOf(1, 1, 1, 30000), listOf(100), listOf(5, 5)).forEach { values ->
            val angles = ringAngles(values, 18f)
            assertEquals(360f, angles.sum(), 0.01f)
            assertTrue("$angles", angles.all { it >= 17.99f })
        }
        assertEquals(listOf(90f, 270f), ringAngles(listOf(1, 3), 18f))
    }

    @Test fun `the week always has seven nights and leaves gaps empty`() {
        val last = LocalDate.of(2026, 12, 27)
        val week = weekOf(listOf(NightScore(last.minusDays(9), 50), NightScore(last.minusDays(2), 70), NightScore(last, 80)), last)
        assertEquals(listOf(null, null, null, null, 70, null, 80), week.map { it.second })
        assertEquals(last, week.last().first)
    }
}
