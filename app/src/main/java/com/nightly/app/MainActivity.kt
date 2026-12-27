package com.nightly.app

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.animation.AnticipateInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.graphics.toArgb
import androidx.core.animation.doOnEnd
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.nightly.app.data.AppSettings
import com.nightly.app.data.SessionState
import com.nightly.app.data.SyncWorker
import com.nightly.app.ui.AccountViewModel
import com.nightly.app.ui.FriendsViewModel
import com.nightly.app.ui.MainViewModel
import com.nightly.app.ui.PersonViewModel
import com.nightly.app.ui.screens.FriendsScreen
import com.nightly.app.ui.screens.LicensesScreen
import com.nightly.app.ui.screens.MainScreen
import com.nightly.app.ui.screens.OnboardingScreen
import com.nightly.app.ui.screens.PersonScreen
import com.nightly.app.ui.screens.PrivacyScreen
import com.nightly.app.ui.screens.ProfileScreen
import com.nightly.app.ui.screens.SettingsScreen
import com.nightly.app.ui.screens.SignInScreen
import com.nightly.app.ui.screens.SourcesScreen
import com.nightly.app.ui.theme.LocalDarkTheme
import com.nightly.app.ui.theme.NightlyTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

private data class Start(val settings: AppSettings, val session: SessionState)

class MainActivity : ComponentActivity() {
    /** Removing the splash screen resets the bar icons, so their style is applied again after that. */
    var styleBars: () -> Unit = { enableEdgeToEdge() }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false

        val app = (application as NightlyApp).container
        val start = combine(app.settings.settings, app.repository.session, ::Start)
            .stateIn(lifecycleScope, SharingStarted.Eagerly, null)
        splash.setKeepOnScreenCondition { start.value.let { it == null || it.session == SessionState.Loading } }
        animateExit(splash)

        setContent {
            val current by start.collectAsStateWithLifecycle()
            current?.let { NightlyTheme(it.settings) { NightlyRoot(app, it.settings, it.session) } }
        }
    }

    private fun animateExit(splash: SplashScreen) {
        splash.setOnExitAnimationListener { provider ->
            val fade = ObjectAnimator.ofFloat(provider.view, "alpha", 1f, 0f)
            // Some phones do not hand over an icon.
            val icon = runCatching { provider.iconView }.getOrNull()
            val shrink = icon?.let {
                listOf(ObjectAnimator.ofFloat(it, "scaleX", 1f, 0.5f), ObjectAnimator.ofFloat(it, "scaleY", 1f, 0.5f))
            }.orEmpty()
            fade.doOnEnd {
                provider.remove()
                styleBars()
            }
            (shrink + fade).forEach {
                it.interpolator = AnticipateInterpolator()
                it.duration = 450
                it.start()
            }
        }
    }
}

@Serializable internal data object MainKey : NavKey
@Serializable internal data object ProfileKey : NavKey
@Serializable internal data object SettingsKey : NavKey
@Serializable internal data object FriendsKey : NavKey
@Serializable internal data object PrivacyKey : NavKey
@Serializable internal data object SourcesKey : NavKey
@Serializable internal data object LicensesKey : NavKey
@Serializable internal data class PersonKey(val userId: String, val name: String, val avatarUrl: String?) : NavKey

@Composable
private fun NightlyRoot(app: AppContainer, settings: AppSettings, session: SessionState) {
    val activity = LocalActivity.current as? MainActivity
    val dark = LocalDarkTheme.current
    SideEffect {
        // The theme can be set in the app, so the bar icons follow that instead of the phone.
        val clear = androidx.compose.ui.graphics.Color.Transparent.toArgb()
        val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
        activity?.styleBars = { activity.enableEdgeToEdge(style, style) }
        activity?.styleBars()
    }
    val account = viewModel { AccountViewModel(app) }
    val scope = rememberCoroutineScope()
    // View models outlive a sign-out. A new number per sign-in keeps one person's data away from the next.
    var visit by rememberSaveable { mutableIntStateOf(0) }

    when {
        session == SessionState.Loading -> Unit
        session == SessionState.SignedOut -> {
            val state by account.state.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) {
                visit++
                activity?.let { SyncWorker.cancel(it) }
            }
            SignInScreen(state.busy, state.error) { activity?.let(account::signIn) }
        }
        !settings.onboarded -> OnboardingScreen(account, settings) {
            scope.launch { app.settings.setOnboarded(true) }
        }
        else -> Navigation(app, settings, account, visit)
    }
}

@Composable
private fun Navigation(app: AppContainer, settings: AppSettings, account: AccountViewModel, visit: Int) {
    val activity = LocalActivity.current
    val stack = rememberNavBackStack(MainKey)
    LaunchedEffect(Unit) { if (!app.repository.isDemo) activity?.let { SyncWorker.schedule(it) } }

    // A quick double tap would otherwise open the same page twice, or close the last one.
    fun open(key: NavKey) {
        if (stack.lastOrNull() != key) stack.add(key)
    }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    val main = viewModel(key = "main-$visit") { MainViewModel(app) }

    NavDisplay(
        backStack = stack,
        onBack = back,
        entryProvider = entryProvider {
            entry<MainKey> {
                MainScreen(
                    main,
                    settings.goalMinutes,
                    openPerson = { open(PersonKey(it.userId, it.name, it.avatarUrl)) },
                    openProfile = { open(ProfileKey) },
                    openFriends = { open(FriendsKey) },
                    openSources = { open(SourcesKey) },
                )
            }
            entry<PersonKey> { key ->
                val person = viewModel(key = "person-$visit-${key.userId}") { PersonViewModel(app, key.userId) }
                val state by person.state.collectAsStateWithLifecycle()
                LaunchedEffect(key) { person.load() }
                PersonScreen(key.userId, key.name, key.avatarUrl, state, person::load, back)
            }
            entry<ProfileKey> {
                ProfileScreen(
                    account,
                    back,
                    openSettings = { open(SettingsKey) },
                    openFriends = { open(FriendsKey) },
                    openPrivacy = { open(PrivacyKey) },
                    openSources = { open(SourcesKey) },
                )
            }
            entry<FriendsKey> {
                val friends = viewModel(key = "friends-$visit") { FriendsViewModel(app) }
                LaunchedEffect(Unit) { friends.load() }
                FriendsScreen(friends, back)
            }
            entry<PrivacyKey> { PrivacyScreen(account, back) }
            entry<SourcesKey> { SourcesScreen(account, settings, back) }
            entry<SettingsKey> { SettingsScreen(account, settings, back) { open(LicensesKey) } }
            entry<LicensesKey> { LicensesScreen(back) }
        },
    )
}
