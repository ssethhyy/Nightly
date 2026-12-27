package com.nightly.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nightly.app.R
import com.nightly.app.data.PrivacySettings
import com.nightly.app.data.Standing
import com.nightly.app.domain.SleepInsights
import com.nightly.app.ui.BoardPeriod
import com.nightly.app.ui.MainState
import com.nightly.app.ui.MainViewModel
import com.nightly.app.ui.RankedStanding
import com.nightly.app.ui.components.HapticButton
import com.nightly.app.ui.components.HapticUtil
import com.nightly.app.ui.components.InsightCards
import com.nightly.app.ui.components.NightSky
import com.nightly.app.ui.components.NightlyFloatingToolbar
import com.nightly.app.ui.components.NoticeCard
import com.nightly.app.ui.components.ScoreHero
import com.nightly.app.ui.components.SectionTitle
import com.nightly.app.ui.components.SegmentedPicker
import com.nightly.app.ui.components.SleepReport
import com.nightly.app.ui.components.SleepingZs
import com.nightly.app.ui.components.StandingCard
import com.nightly.app.ui.components.TipList
import com.nightly.app.ui.components.ToolbarFab
import com.nightly.app.ui.components.ToolbarItem
import com.nightly.app.ui.components.WeekChart
import com.nightly.app.ui.components.liquidRipple
import com.nightly.app.ui.components.progressiveEdgeBlur
import com.nightly.app.ui.components.starryNight
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val HOME = 0
private const val LEADERBOARD = 1
private const val SLEEP = 2
private const val HOME_LIMIT = 5

class MainActions(
    val openPerson: (Standing) -> Unit,
    val openProfile: () -> Unit,
    val openFriends: () -> Unit,
    val openSources: () -> Unit,
    val refresh: () -> Unit,
    val sync: () -> Unit,
)

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    goalMinutes: Int,
    openPerson: (Standing) -> Unit,
    openProfile: () -> Unit,
    openFriends: () -> Unit,
    openSources: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val view = LocalView.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(state.celebrations) { if (state.celebrations > 0) HapticUtil.success(view) }
    MainContent(
        state,
        viewModel.isDemo,
        goalMinutes,
        MainActions(openPerson, openProfile, openFriends, openSources, viewModel::refresh, viewModel::syncNow),
        snackbar,
    )
}

@Composable
fun MainContent(
    state: MainState,
    isDemo: Boolean,
    goalMinutes: Int,
    actions: MainActions,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    initialPage: Int = HOME,
) {
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage) { 3 }
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val padding = PaddingValues(start = 16.dp, end = 16.dp, top = statusBar + 20.dp, bottom = navigationBar + 112.dp)

    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect { HapticUtil.tick(view) }
    }

    Surface(Modifier.fillMaxSize(), color = scheme.surface) {
        Box(contentAlignment = Alignment.BottomCenter) {
            HorizontalPager(
                pager,
                Modifier
                    .fillMaxSize()
                    .liquidRipple(state.celebrations)
                    .progressiveEdgeBlur(statusBar * 1.3f, navigationBar + 96.dp, scheme.surface),
            ) { page ->
                val pull = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = actions.refresh,
                    state = pull,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            pull,
                            state.refreshing,
                            Modifier.align(Alignment.TopCenter).padding(top = statusBar),
                        )
                    },
                ) {
                    when (page) {
                        HOME -> HomePage(state, isDemo, padding, actions) {
                            scope.launch { pager.animateScrollToPage(LEADERBOARD) }
                        }
                        LEADERBOARD -> LeaderboardPage(state, padding, actions)
                        SLEEP -> SleepPage(state, goalMinutes, padding, actions)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SnackbarHost(snackbar)
                NightlyFloatingToolbar(
                    items = listOf(
                        ToolbarItem(R.drawable.rounded_home_24, R.drawable.rounded_home_fill1_24, "Home"),
                        ToolbarItem(
                            R.drawable.rounded_leaderboard_24,
                            R.drawable.rounded_leaderboard_fill1_24,
                            "Leaderboard",
                            if (state.requests > 0) "${state.requests} friend requests" else null,
                        ),
                        ToolbarItem(R.drawable.rounded_bedtime_24, R.drawable.rounded_bedtime_fill1_24, "Sleep"),
                    ),
                    selectedIndex = pager.targetPage,
                    onSelect = { scope.launch { pager.animateScrollToPage(it) } },
                    fab = when (pager.targetPage) {
                        HOME -> ToolbarFab(R.drawable.rounded_person_fill1_24, "Your profile", onClick = actions.openProfile)
                        LEADERBOARD -> ToolbarFab(R.drawable.rounded_person_add_24, "Friends", onClick = actions.openFriends)
                        else -> ToolbarFab(R.drawable.rounded_sync_24, "Sync sleep", state.syncing, actions.sync)
                    },
                )
            }
        }
    }
}

@Composable
private fun Page(padding: PaddingValues, content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            // Keeps lines and cards at a readable width on tablets and unfolded phones.
            Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun PageHeader(title: String, subtitle: String) {
    Column(Modifier.padding(start = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Text(subtitle, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            title,
            style = MaterialTheme.typography.displaySmallEmphasized,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun HomePage(
    state: MainState,
    isDemo: Boolean,
    padding: PaddingValues,
    actions: MainActions,
    seeMore: () -> Unit,
) {
    val board = state.boards[BoardPeriod.LastNight]
    Page(padding) {
        item { PageHeader("Last night", greeting(state.profile?.name)) }
        if (isDemo) {
            item {
                NoticeCard(
                    R.drawable.rounded_info_24,
                    "You are looking at sample data",
                    "Follow SETUP.md to connect your Supabase project. This note then goes away.",
                )
            }
        }
        problems(state, actions)
        board(board?.take(HOME_LIMIT), state, BoardPeriod.LastNight, actions)
        if (board != null && board.size > 1) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    HapticButton(
                        text = "See more",
                        onClick = seeMore,
                        icon = R.drawable.rounded_arrow_forward_24,
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun LeaderboardPage(state: MainState, padding: PaddingValues, actions: MainActions) {
    var period by rememberSaveable { mutableStateOf(BoardPeriod.LastNight) }
    Page(padding) {
        item { PageHeader("Leaderboard", state.night.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))) }
        item {
            SegmentedPicker(
                BoardPeriod.entries, period, { period = it }, { it.label }, Modifier.padding(bottom = 8.dp),
            )
        }
        if (state.requests > 0) {
            item {
                NoticeCard(
                    R.drawable.rounded_group_24,
                    if (state.requests == 1) "1 friend request" else "${state.requests} friend requests",
                    "Accept to compare your sleep.",
                    action = "Review",
                    onAction = actions.openFriends,
                )
            }
        }
        problems(state, actions, showSource = false)
        board(state.boards[period], state, period, actions)
    }
}

/** Anything that stops the numbers from being right, with a way to fix it. */
private fun LazyListScope.problems(state: MainState, actions: MainActions, showSource: Boolean = true) {
    if (state.error != null) {
        item {
            NoticeCard(
                R.drawable.rounded_cloud_off_24, "Could not load", state.error,
                isError = true, action = "Try again", onAction = actions.refresh,
            )
        }
    }
    if (!state.hasSource && showSource) {
        item {
            NoticeCard(
                R.drawable.rounded_watch_24,
                "Connect your sleep",
                "Add Garmin or Health Connect to get a score and join the leaderboard.",
                action = "Connect",
                onAction = actions.openSources,
            )
        }
    } else if (state.syncProblem != null && showSource) {
        item {
            NoticeCard(
                R.drawable.rounded_error_24, "Sleep could not be synced", state.syncProblem,
                isError = true, action = "Sleep sources", onAction = actions.openSources,
            )
        }
    }
}

private fun LazyListScope.board(
    rows: List<RankedStanding>?,
    state: MainState,
    period: BoardPeriod,
    actions: MainActions,
) {
    if (rows == null) {
        if (state.error == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 72.dp), contentAlignment = Alignment.Center) {
                    ContainedLoadingIndicator()
                }
            }
        }
        return
    }
    items(rows, key = { it.standing.userId }) { row ->
        StandingCard(
            row.standing,
            row.rank,
            average = period == BoardPeriod.Week,
            onClick = { actions.openPerson(row.standing) },
            modifier = Modifier.animateItem(),
        )
    }
    if (rows.size <= 1) {
        item {
            NoticeCard(
                R.drawable.rounded_person_add_24,
                "It is quiet in here",
                "Add friends with their code to see who slept best.",
                action = "Add friends",
                onAction = actions.openFriends,
            )
        }
    }
}

@Composable
private fun SleepPage(state: MainState, goalMinutes: Int, padding: PaddingValues, actions: MainActions) {
    val mine = state.mine
    val sleep = mine?.sleep
    Page(padding) {
        item { PageHeader("Your sleep", state.night.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))) }
        problems(state, actions)
        if (sleep != null) {
            item { ScoreHero(sleep, Modifier.padding(vertical = 8.dp)) }
            item {
                val shares = PrivacySettings(schedule = true, vitals = true)
                SleepReport(sleep, mine.history, shares, openSources = actions.openSources)
            }
            item {
                SectionTitle("What it means")
                InsightCards(SleepInsights.summarize(sleep))
            }
        } else if (mine != null) {
            item {
                NoSleepYet(
                    "me",
                    if (state.hasSource) "No sleep from last night yet" else "No sleep to show",
                    if (state.hasSource) "Sync your watch, then tap the sync button." else "Connect a source to get started.",
                )
            }
            if (mine.history.isNotEmpty()) {
                item {
                    SectionTitle("Past week")
                    WeekChart(mine.history, state.night)
                }
            }
        } else if (state.error == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 72.dp), contentAlignment = Alignment.Center) {
                    ContainedLoadingIndicator()
                }
            }
        }
        if (mine != null) {
            item {
                SectionTitle("Tips for tonight")
                TipList(remember(sleep, goalMinutes) { SleepInsights.tipsForTonight(sleep, goalMinutes) })
            }
        }
    }
}

@Composable
fun NoSleepYet(seed: String, title: String, body: String, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.extraLarge, contentColor = NightSky.text) {
        Column(
            Modifier.starryNight(seed, 90).padding(horizontal = 32.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SleepingZs(NightSky.text)
            Text(title, style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                color = NightSky.quiet,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun greeting(name: String?): String {
    val hello = when (LocalTime.now().hour) {
        in 4..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    val first = name?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() }
    return if (first != null) "$hello, $first" else hello
}
