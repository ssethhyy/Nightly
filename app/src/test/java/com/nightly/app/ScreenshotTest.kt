package com.nightly.app

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.nightly.app.data.AppSettings
import com.nightly.app.data.DemoRepository
import com.nightly.app.data.ThemeMode
import com.nightly.app.domain.NightClock
import com.nightly.app.ui.AccountViewModel
import com.nightly.app.ui.BoardPeriod
import com.nightly.app.ui.FriendsViewModel
import com.nightly.app.ui.MainState
import com.nightly.app.ui.PersonState
import com.nightly.app.ui.ranked
import com.nightly.app.ui.screens.FriendsScreen
import com.nightly.app.ui.screens.LicensesScreen
import com.nightly.app.ui.screens.MainActions
import com.nightly.app.ui.screens.MainContent
import com.nightly.app.ui.screens.OnboardingScreen
import com.nightly.app.ui.screens.PersonScreen
import com.nightly.app.ui.screens.PrivacyScreen
import com.nightly.app.ui.screens.ProfileScreen
import com.nightly.app.ui.screens.SettingsScreen
import com.nightly.app.ui.screens.SignInScreen
import com.nightly.app.ui.screens.SourcesScreen
import com.nightly.app.ui.theme.NightlyTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Draws the screens screen with sample people. The pictures end up in app/build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
abstract class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    protected val repository = DemoRepository()
    protected val app by lazy { AppContainer(ApplicationProvider.getApplicationContext(), repository) }
    protected val night = NightClock.lastNight()
    protected val dark = AppSettings(theme = ThemeMode.Dark, dynamicColor = false)
    protected val light = AppSettings(theme = ThemeMode.Light, dynamicColor = false)

    protected fun state() = runBlocking {
        MainState(
            night = night,
            profile = repository.myProfile(),
            boards = BoardPeriod.entries.associateWith { repository.leaderboard(night, it.days).ranked() },
            mine = repository.personSleep("me", night),
            requests = 1,
        )
    }

    protected fun shoot(name: String, settings: AppSettings = dark, scale: Float = 1f, content: @Composable () -> Unit) {
        // Endless animations such as the floating Zs would keep the test waiting.
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                NightlyTheme(settings) { content() }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        rule.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    protected val none = MainActions({}, {}, {}, {}, {}, {})

    protected fun main(name: String, page: Int, settings: AppSettings = dark, scale: Float = 1f, state: MainState = state()) =
        shoot(name, settings, scale) { MainContent(state, isDemo = false, 480, none, initialPage = page) }
}

@RunWith(RobolectricTestRunner::class)
class HomeScreenshotTest : ScreenshotTest() {
    @Test fun homeDark() = main("home-dark", 0)
    @Test fun homeLight() = main("home-light", 0, light)
    @Test fun homeLargeText() = main("home-large-text", 0, scale = 1.8f)
    @Test fun homeLoading() = main("home-loading", 0, state = MainState())
    @Test fun homeProblems() =
        main("home-problems", 0, state = state().copy(hasSource = false, error = "Check your internet connection."))

    @Test fun theBarStaysPutWhenThePageChanges() {
        val state = state()
        rule.mainClock.autoAdvance = false
        rule.setContent { NightlyTheme(dark) { MainContent(state, false, 480, none) } }
        rule.mainClock.advanceTimeBy(1000)
        fun tab(name: String) = rule.onNode(hasContentDescription(name, substring = true) and isSelectable())
        fun button() = rule.onNode(
            hasContentDescription("Your profile") or hasContentDescription("Friends") or hasContentDescription("Sync sleep"),
        )
        // Both ends of the bar, and the button beside it. What is inside the bar is free to move.
        fun places() = listOf(
            tab("Home").getUnclippedBoundsInRoot().left,
            tab("Sleep").getUnclippedBoundsInRoot().right,
        )
        val before = places()
        val buttonBefore = button().getUnclippedBoundsInRoot()
        assertTrue(before.first() >= 16.dp)
        assertTrue("The button is cut off at ${buttonBefore.right}", buttonBefore.right <= 344.dp)
        listOf("Leaderboard", "Sleep", "Home").forEach { name ->
            tab(name).performClick()
            // Half a second in small steps, which is where it used to jump around.
            repeat(12) {
                rule.mainClock.advanceTimeBy(40)
                assertEquals(before, places())
            }
            rule.mainClock.advanceTimeBy(1000)
            assertEquals(before, places())
            assertEquals(buttonBefore, button().getUnclippedBoundsInRoot())
            tab(name).assertIsSelected()
        }
    }

    @Test fun buttonsLeadToTheRightPlaces() {
        val opened = mutableListOf<String>()
        val actions = MainActions({ opened += it.name }, { opened += "profile" }, { opened += "friends" }, {}, {}, { opened += "sync" })
        val state = state()
        rule.mainClock.autoAdvance = false
        rule.setContent { NightlyTheme(dark) { MainContent(state, false, 480, actions) } }
        fun tap(description: String) {
            rule.onNodeWithContentDescription(description, substring = true).performClick()
            rule.mainClock.advanceTimeBy(1500)
        }
        rule.mainClock.advanceTimeBy(1000)
        tap("Maya")
        tap("Your profile")
        tap("Leaderboard")
        tap("Friends")
        tap("Sleep")
        tap("Sync sleep")
        assertEquals(listOf("Maya", "profile", "friends", "sync"), opened)
    }
}

@RunWith(RobolectricTestRunner::class)
class SleepScreenshotTest : ScreenshotTest() {
    @Test fun leaderboard() = main("leaderboard", 1)
    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun sleepDark() = main("sleep-dark", 2)
    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun sleepRing() {
        main("sleep-dark", 2)
        rule.onNodeWithContentDescription("Show as ring").performClick()
        rule.mainClock.advanceTimeBy(1500)
        rule.onRoot().captureRoboImage("build/screenshots/sleep-ring.png")
        rule.onNodeWithContentDescription("Show as timeline").performClick()
        rule.mainClock.advanceTimeBy(1500)
        rule.onNodeWithContentDescription("Sleep stages over the night", substring = true).assertExists()
        rule.onNodeWithContentDescription("Show as ring").assertExists()
    }

    /** What Garmin gives without Health Connect. */
    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun sleepWithoutTimeline() {
        var opened = 0
        val state = state().let { it.copy(mine = it.mine!!.copy(sleep = it.mine!!.sleep!!.copy(stages = emptyList()))) }
        shoot("sleep-totals-only", dark) {
            MainContent(state, false, 480, MainActions({}, {}, {}, { opened++ }, {}, {}), initialPage = 2)
        }
        rule.onNodeWithContentDescription("Sleep stages as a ring", substring = true).assertExists()
        rule.onNodeWithContentDescription("Show as timeline").performClick()
        rule.mainClock.advanceTimeBy(1500)
        rule.onRoot().captureRoboImage("build/screenshots/sleep-no-timeline.png")
        rule.onNodeWithText("Set it up").performClick()
        assertEquals(1, opened)
        rule.onNodeWithContentDescription("Show as ring").performClick()
        rule.mainClock.advanceTimeBy(1500)
        rule.onNodeWithContentDescription("Sleep stages as a ring", substring = true).assertExists()
    }
    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun sleepFirstNight() = main(
        "sleep-first-night", 2, light,
        state = state().let { it.copy(mine = it.mine!!.copy(history = it.mine!!.history.takeLast(1))) },
    )
    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun sleepLight() = main("sleep-light", 2, light)
    @Test @Config(qualifiers = "w360dp-h2600dp-xhdpi") fun sleepLargeText() = main("sleep-large-text", 2, scale = 1.8f)
    @Test fun sleepEmpty() = main("sleep-empty", 2, state = state().let { it.copy(mine = it.mine!!.copy(sleep = null)) })
    @Test @Config(qualifiers = "w900dp-h700dp-xhdpi") fun tablet() = main("tablet", 0)
}

@RunWith(RobolectricTestRunner::class)
class PageScreenshotTest : ScreenshotTest() {
    private val account by lazy { AccountViewModel(app) }
    private val friendsModel by lazy { FriendsViewModel(app) }

    private fun person(name: String, id: String) {
        val person = runBlocking { repository.personSleep(id, night) }
        shoot(name) { PersonScreen(id, person.name, null, PersonState(person), {}, {}) }
    }

    @Test @Config(qualifiers = "w360dp-h1500dp-xhdpi") fun personFull() = person("person", "1")
    @Test @Config(qualifiers = "w360dp-h1200dp-xhdpi") fun personHidden() = person("person-hidden-stages", "3")
    @Test fun personAsleep() = person("person-asleep", "5")

    @Test fun signIn() = shoot("sign-in") { SignInScreen(false, null) {} }
    @Test fun profile() = shoot("profile") { ProfileScreen(account, {}, {}, {}, {}, {}) }
    @Test @Config(qualifiers = "w360dp-h1300dp-xhdpi")
    fun settings() = shoot("settings") { SettingsScreen(account, dark, {}, {}) }
    @Test fun privacy() = shoot("privacy") { PrivacyScreen(account, {}) }
    @Test @Config(qualifiers = "w360dp-h1000dp-xhdpi")
    fun sources() = shoot("sources", light) { SourcesScreen(account, light, {}) }
    @Test @Config(qualifiers = "w360dp-h1300dp-xhdpi")
    fun friends() = shoot("friends") { FriendsScreen(friendsModel, {}) }
    @Test fun onboarding() = shoot("onboarding") { OnboardingScreen(account, dark, {}) }
    @Test fun licenses() = shoot("licenses") { LicensesScreen {} }
}
