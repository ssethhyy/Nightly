package com.nightly.app

import android.app.Activity
import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.startup.InitializationProvider
import com.nightly.app.data.SessionState
import com.nightly.app.data.SupabaseRepository
import com.nightly.app.data.googlePicture
import com.nightly.app.ui.components.sharpPicture
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserSession
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Clock
import kotlin.time.toKotlinDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class ProjectAddressTest {
    @Test fun `the address works however it was copied`() {
        val wanted = "https://abc.supabase.co"
        listOf(wanted, "$wanted/", "$wanted/rest/v1", "$wanted/rest/v1/", " $wanted/rest/v1/ ").forEach {
            assertEquals(wanted, projectAddress(it))
        }
    }
}

/** Starts the real app with the settings in local.properties. Nobody is signed in, so it stops at sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h900dp-xhdpi")
class ConnectedLaunchTest {
    @get:Rule(order = 0) val setUp = object : ExternalResource() {
        override fun before() {
            assumeTrue("Needs a Supabase project", BuildConfig.SUPABASE_URL.isNotBlank())
            runStartup()
        }
    }

    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    @Test fun `a connected app opens on sign-in`() {
        rule.mainClock.autoAdvance = false
        val button = hasText("Google", substring = true)
        repeat(200) {
            rule.mainClock.advanceTimeBy(100)
            shadowOf(Looper.getMainLooper()).idle()
            if (rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(20)
        }
        assertTrue("Never saw the sign-in button", false)
    }
}

/** Android runs this before the first screen opens. Robolectric does not. */
private fun runStartup() {
    Robolectric.setupContentProvider(InitializationProvider::class.java)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SessionTest {
    private fun waitUntil(what: String, check: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return
            Thread.sleep(10)
        }
        assertTrue("Never happened: $what", false)
    }

    @Test fun `leaving the app after signing in keeps the person signed in`() {
        runStartup()
        val session = UserSession(accessToken = "a", refreshToken = "r", expiresIn = 3600, tokenType = "bearer")
        val client = supabaseClient("https://abc.supabase.co", "sb_publishable_test") {
            sessionManager = MemorySessionManager()
        }
        val seen = CopyOnWriteArrayList<SessionState>()
        val scope = CoroutineScope(Dispatchers.Default)
        scope.launch { SupabaseRepository(client).session.collect(seen::add) }
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        waitUntil("signed out") { seen.lastOrNull() == SessionState.SignedOut }
        runBlocking { client.auth.importSession(session) }
        waitUntil("signed in") { seen.lastOrNull() == SessionState.SignedIn }
        // Lets anything that reacts to the app being open get going first.
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }

        activity.pause().stop()
        repeat(50) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(10) }

        assertEquals(SessionState.SignedIn, seen.last())
        assertEquals(1, seen.count { it == SessionState.SignedIn })
        scope.cancel()
    }

    /** Port 1 on this computer refuses every connection, just like a phone without internet. */
    private fun openOffline(expiresIn: Duration): Pair<SessionState, Long> {
        runStartup()
        val session = UserSession(
            accessToken = "a", refreshToken = "r", expiresIn = 3600, tokenType = "bearer",
            expiresAt = Clock.System.now() + expiresIn.toKotlinDuration(),
        )
        val client = supabaseClient("http://127.0.0.1:1", "sb_publishable_test") {
            sessionManager = MemorySessionManager(session)
        }
        val start = System.nanoTime()
        val state = runBlocking {
            withTimeout(15_000) { SupabaseRepository(client).session.first { it != SessionState.Loading } }
        }
        return state to (System.nanoTime() - start) / 1_000_000
    }

    @Test fun `opens offline when the sign-in is nearly due for renewal`() {
        val (state, millis) = openOffline(Duration.ofMinutes(5))
        assertEquals(SessionState.SignedIn, state)
        assertTrue("Took $millis ms", millis < 5_000)
    }

    @Test fun `opens offline when the sign-in has expired`() {
        val (state, millis) = openOffline(Duration.ofDays(-1))
        assertEquals(SessionState.SignedIn, state)
        assertTrue("Took $millis ms", millis < 6_000)
    }
}

class GooglePictureTest {
    @Test fun `uses the picture from the Google account`() {
        val url = "https://lh3.googleusercontent.com/a/abc=s96-c"
        assertEquals(url, googlePicture(buildJsonObject { put("avatar_url", url) }))
        assertEquals(url, googlePicture(buildJsonObject { put("picture", url) }))
        assertNull(googlePicture(buildJsonObject { put("picture", "http://example.com/a.png") }))
        assertNull(googlePicture(null))
    }

    @Test fun `asks Google for a sharp picture and leaves others alone`() {
        assertEquals(
            "https://lh3.googleusercontent.com/a/abc=s512-c",
            sharpPicture("https://lh3.googleusercontent.com/a/abc=s96-c"),
        )
        val own = "https://abc.supabase.co/storage/v1/object/public/avatars/1/avatar.jpg?v=1"
        assertEquals(own, sharpPicture(own))
    }
}
