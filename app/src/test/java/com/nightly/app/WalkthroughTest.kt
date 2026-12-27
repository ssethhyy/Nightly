package com.nightly.app

import android.os.Looper
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Starts the real app with sample data and goes through it the way a new person would. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h1500dp-xhdpi")
class WalkthroughTest {
    @get:Rule(order = 0) val sampleOnly = object : ExternalResource() {
        override fun before() = assumeTrue("Needs sample data", BuildConfig.SUPABASE_URL.isBlank())
    }

    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(what: SemanticsMatcher) {
        repeat(200) {
            rule.mainClock.advanceTimeBy(100)
            shadowOf(Looper.getMainLooper()).idle()
            if (rule.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()) {
                rule.mainClock.advanceTimeBy(1000)
                return
            }
            Thread.sleep(20)
        }
        assertTrue("Never saw ${what.description}", false)
    }

    private fun tap(what: SemanticsMatcher) {
        waitFor(what)
        rule.onAllNodes(what).onFirst().performClick()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    }

    @Test fun `from first start to every page and out again`() {
        rule.mainClock.autoAdvance = false

        waitFor(hasText("Where does your sleep come from?"))
        tap(hasText("Continue"))
        waitFor(hasText("What can friends see?"))
        tap(hasText("Start"))

        waitFor(hasText("Good", substring = true))
        tap(hasContentDescription("Maya", substring = true))
        waitFor(hasText("Sleep stages"))
        tap(hasContentDescription("Back"))

        tap(hasContentDescription("Your profile"))
        tap(hasText("Privacy"))
        waitFor(hasText("Always shared, so everyone can compete"))
        back()
        tap(hasText("Sleep sources"))
        waitFor(hasText("Personal API key"))
        back()
        tap(hasContentDescription("Settings"))
        tap(hasText("Pitch black"))
        tap(hasText("Licences"))
        waitFor(hasText("Google Sans Flex"))
        back()
        waitFor(hasText("Pitch black"))
        back()
        waitFor(hasText("Your friend code"))
        back()

        tap(hasText("See more"))
        tap(hasText("7-day average"))
        tap(hasContentDescription("Friends"))
        tap(hasContentDescription("Accept Noah"))
        waitFor(hasContentDescription("Remove Noah"))
        back()
        tap(hasContentDescription("Sleep"))
        tap(hasContentDescription("Sync sleep"))
        waitFor(hasText("This is sample data"))
    }
}
