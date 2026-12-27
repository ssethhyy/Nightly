package com.nightly.app.ui.screens

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nightly.app.BuildConfig
import com.nightly.app.R
import com.nightly.app.data.AppSettings
import com.nightly.app.data.Friend
import com.nightly.app.data.FriendState
import com.nightly.app.data.GarminClient
import com.nightly.app.data.HealthConnectStatus
import com.nightly.app.data.PrivacySettings
import com.nightly.app.data.ThemeMode
import com.nightly.app.domain.formatDuration
import com.nightly.app.ui.AccountState
import com.nightly.app.ui.AccountViewModel
import com.nightly.app.ui.FriendsViewModel
import com.nightly.app.ui.components.Avatar
import com.nightly.app.ui.components.HapticButton
import com.nightly.app.ui.components.HapticUtil
import com.nightly.app.ui.components.IconToggleItem
import com.nightly.app.ui.components.ListRow
import com.nightly.app.ui.components.NavRow
import com.nightly.app.ui.components.NoticeCard
import com.nightly.app.ui.components.RoundedCardContainer
import com.nightly.app.ui.components.SectionTitle
import com.nightly.app.ui.components.SegmentedPicker
import com.nightly.app.ui.components.ShapedIcon
import com.nightly.app.ui.components.SubPage
import kotlinx.coroutines.launch

/** Scrolling body shared by the pages in this file. */
@Composable
private fun PageColumn(padding: PaddingValues, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            content = content,
        )
    }
}

// ---------------------------------------------------------------- Profile

@Composable
fun ProfileScreen(
    viewModel: AccountViewModel,
    onBack: () -> Unit,
    openSettings: () -> Unit,
    openFriends: () -> Unit,
    openPrivacy: () -> Unit,
    openSources: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val view = LocalView.current
    var editing by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.changePicture(context, uri)
    }
    LaunchedEffect(viewModel) {
        viewModel.load()
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    SubPage(
        "Profile",
        onBack,
        snackbar,
        actions = {
            IconButton(
                onClick = {
                    HapticUtil.tap(view)
                    openSettings()
                },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.padding(end = 8.dp),
            ) { Icon(painterResource(R.drawable.rounded_settings_24), "Settings") }
        },
    ) { padding ->
        PageColumn(padding) {
            state.error?.let {
                NoticeCard(
                    R.drawable.rounded_cloud_off_24, "Could not load", it,
                    isError = true, action = "Try again", onAction = viewModel::load,
                )
            }
            val profile = state.profile ?: return@PageColumn
            Column(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Avatar(
                        profile.name, profile.avatarUrl, profile.id,
                        size = 144.dp, shape = MaterialShapes.Cookie12Sided.toShape(),
                    )
                    IconButton(
                        onClick = {
                            HapticUtil.tap(view)
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledIconButtonColors(),
                        enabled = !state.busy,
                    ) {
                        if (state.busy) {
                            LoadingIndicator(Modifier.size(28.dp))
                        } else {
                            Icon(painterResource(R.drawable.rounded_photo_camera_24), "Change picture")
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        profile.name,
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        textAlign = TextAlign.Center,
                    )
                    IconButton(onClick = { editing = true }, shapes = IconButtonDefaults.shapes()) {
                        Icon(painterResource(R.drawable.rounded_edit_24), "Change name")
                    }
                }
            }
            FriendCodeCard(profile.friendCode)
            SectionTitle("Your Nightly")
            RoundedCardContainer {
                NavRow(R.drawable.rounded_group_24, "Friends", "Add people and answer requests", openFriends)
                NavRow(R.drawable.rounded_watch_24, "Sleep sources", "Garmin and Health Connect", openSources)
                NavRow(R.drawable.rounded_lock_24, "Privacy", "Choose what friends can see", openPrivacy)
            }
        }
    }

    if (editing) {
        NameDialog(state.profile?.name.orEmpty(), onDismiss = { editing = false }) {
            editing = false
            viewModel.rename(it)
        }
    }
}

@Composable
private fun NameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your name") },
        text = {
            OutlinedTextField(
                name,
                { name = it.take(40) },
                singleLine = true,
                supportingText = { Text("Friends see this on the leaderboard") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
        },
        confirmButton = { TextButton({ onSave(name) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

private fun displayCode(code: String) = code.chunked(4).joinToString("-")

@Composable
private fun FriendCodeCard(code: String) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(scheme.primaryContainer, MaterialTheme.shapes.large)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Your friend code", style = MaterialTheme.typography.titleMedium, color = scheme.onPrimaryContainer)
        Text(
            displayCode(code),
            style = MaterialTheme.typography.headlineLargeEmphasized,
            color = scheme.onPrimaryContainer,
        )
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HapticButton(
                "Copy",
                {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Nightly friend code", displayCode(code))))
                    }
                },
                icon = R.drawable.rounded_content_copy_24,
                container = scheme.secondaryContainer,
                content = scheme.onSecondaryContainer,
            )
            HapticButton(
                "Share",
                {
                    val text = "Compare your sleep with me on Nightly. My friend code is ${displayCode(code)}"
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, null))
                },
                icon = R.drawable.rounded_share_24,
            )
        }
    }
}

// ---------------------------------------------------------------- Friends

@Composable
fun FriendsScreen(viewModel: FriendsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var code by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<Friend?>(null) }
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    val complete = code.count { it.isLetterOrDigit() } == 8
    val send = { if (complete && !state.sending) viewModel.request(code) { code = "" } }

    SubPage("Friends", onBack, snackbar) { padding ->
        PageColumn(padding) {
            OutlinedTextField(
                code,
                {
                    code = it.uppercase().take(12)
                    viewModel.clearCodeError()
                },
                Modifier.fillMaxWidth(),
                label = { Text("Friend's code") },
                placeholder = { Text("ABCD-2345") },
                singleLine = true,
                isError = state.codeError != null,
                supportingText = { Text(state.codeError ?: "They find it on their profile") },
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(onSend = { send() }),
            )
            HapticButton(
                if (state.sending) "Sending" else "Send request",
                send,
                Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = R.drawable.rounded_person_add_24,
                enabled = complete && !state.sending,
            )
            state.myCode?.let { FriendCodeCard(it) }

            state.error?.let {
                NoticeCard(
                    R.drawable.rounded_cloud_off_24, "Could not load", it, Modifier.padding(top = 12.dp),
                    isError = true, action = "Try again", onAction = viewModel::load,
                )
            }
            val friends = state.friends
            if (friends == null && state.error == null) {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    ContainedLoadingIndicator()
                }
            }
            FriendGroup("Requests for you", friends.orEmpty().filter { it.state == FriendState.Received }) { friend ->
                Row {
                    IconButton({ viewModel.remove(friend) }, shapes = IconButtonDefaults.shapes()) {
                        Icon(painterResource(R.drawable.rounded_close_24), "Decline ${friend.name}")
                    }
                    IconButton(
                        { viewModel.accept(friend) },
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledIconButtonColors(),
                    ) { Icon(painterResource(R.drawable.rounded_check_24), "Accept ${friend.name}") }
                }
            }
            FriendGroup("Waiting for an answer", friends.orEmpty().filter { it.state == FriendState.Sent }) { friend ->
                TextButton({ viewModel.remove(friend) }) { Text("Cancel") }
            }
            FriendGroup("Your friends", friends.orEmpty().filter { it.state == FriendState.Friend }) { friend ->
                IconButton({ removing = friend }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.rounded_close_24), "Remove ${friend.name}")
                }
            }
        }
    }

    removing?.let { friend ->
        ConfirmDialog(
            "Remove ${friend.name}?",
            "You will no longer see each other's sleep.",
            "Remove",
            onDismiss = { removing = null },
        ) {
            removing = null
            viewModel.remove(friend)
        }
    }
}

@Composable
private fun FriendGroup(title: String, friends: List<Friend>, trailing: @Composable (Friend) -> Unit) {
    if (friends.isEmpty()) return
    SectionTitle(title)
    RoundedCardContainer {
        friends.forEach { friend ->
            ListRow(
                friend.name,
                leading = { Avatar(friend.name, friend.avatarUrl, friend.userId, size = 44.dp) },
                trailing = { trailing(friend) },
            )
        }
    }
}

@Composable
private fun ConfirmDialog(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onConfirm) { Text(confirm, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- Privacy

@Composable
fun PrivacyScreen(viewModel: AccountViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.load()
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }
    SubPage("Privacy", onBack, snackbar) { padding ->
        PageColumn(padding) {
            state.error?.let {
                NoticeCard(
                    R.drawable.rounded_cloud_off_24, "Could not load", it,
                    isError = true, action = "Try again", onAction = viewModel::load,
                )
            }
            PrivacyOptions(state.privacy, viewModel::setPrivacy)
        }
    }
}

@Composable
fun PrivacyOptions(privacy: PrivacySettings?, onChange: (PrivacySettings) -> Unit) {
    Text(
        "Only friends you accepted can see your sleep. Hidden details stay private to you.",
        Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val p = privacy ?: return
    RoundedCardContainer {
        ListRow(
            "Sleep score",
            description = "Always shared, so everyone can compete",
            leading = { ShapedIcon(R.drawable.rounded_leaderboard_24) },
            trailing = {
                Icon(
                    painterResource(R.drawable.rounded_lock_24),
                    "Cannot be hidden",
                    Modifier.padding(end = 14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
        IconToggleItem(R.drawable.rounded_bedtime_24, "Time asleep", p.duration, { onChange(p.copy(duration = it)) })
        IconToggleItem(
            R.drawable.rounded_schedule_24, "Bedtime and wake-up", p.schedule, { onChange(p.copy(schedule = it)) },
            "The clock times you slept",
        )
        IconToggleItem(
            R.drawable.rounded_tune_24, "Sleep stages", p.stages, { onChange(p.copy(stages = it)) },
            "Deep, light, REM and awake, with the timeline",
        )
        IconToggleItem(
            R.drawable.rounded_air_24, "Restlessness", p.restlessness, { onChange(p.copy(restlessness = it)) },
            "Includes how often you woke up",
        )
        IconToggleItem(
            R.drawable.rounded_favorite_24, "Vitals", p.vitals, { onChange(p.copy(vitals = it)) },
            "Heart rate, blood oxygen and breathing",
        )
        IconToggleItem(
            R.drawable.rounded_trending_up_24, "Past nights", p.history, { onChange(p.copy(history = it)) },
            "Needed to take part in the 7-day average",
        )
    }
}

// ---------------------------------------------------------------- Sleep sources

@Composable
fun SourcesScreen(viewModel: AccountViewModel, settings: AppSettings, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.load()
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }
    SubPage("Sleep sources", onBack, snackbar) { padding ->
        PageColumn(padding) { SourceOptions(viewModel, state, settings) }
    }
}

@Composable
fun SourceOptions(viewModel: AccountViewModel, state: AccountState, settings: AppSettings) {
    Text(
        "With a Garmin watch, connect both. Garmin gives your real sleep score, and Health Connect adds the " +
            "stage timeline that Garmin's API leaves out.",
        Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    GarminSource(viewModel, state, settings.garminConnected)
    HealthConnectCard(viewModel, state.health)
    SectionTitle("Help")
    RoundedCardContainer {
        GuideSection(
            R.drawable.rounded_key_24,
            "How to get a Garmin key",
            listOf(
                "Tap Get a key and sign in to Garmin Connect.",
                "Select Create Key and accept the terms.",
                "Choose how long it lasts. One year means the least upkeep.",
                "Copy the key, come back and paste it here. Garmin only shows it once.",
            ),
        )
        GuideSection(
            R.drawable.rounded_health_and_safety_24,
            "How to get the stage timeline from Garmin",
            listOf(
                "Open the Garmin Connect app and go to Settings.",
                "Look for Health Connect and turn on sharing for sleep.",
                "Come back here and connect Health Connect.",
            ),
        )
        GuideSection(
            R.drawable.rounded_watch_24,
            "I use a different watch",
            listOf(
                "Most sleep apps can share with Health Connect, such as Samsung Health, Fitbit and Oura.",
                "Turn that on in your watch's app, then connect Health Connect here.",
                "Health Connect has no sleep score, so Nightly works one out from your time asleep, stages and wake-ups.",
            ),
        )
    }
}

@Composable
private fun SourceCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun SourceHeader(icon: Int, title: String, status: String, connected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ShapedIcon(
            icon,
            Modifier.size(48.dp),
            container = if (connected) scheme.primary else scheme.secondaryContainer,
            content = if (connected) scheme.onPrimary else scheme.onSecondaryContainer,
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            Text(status, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        if (connected) Icon(painterResource(R.drawable.rounded_check_24), "Connected", tint = scheme.primary)
    }
}

@Composable
private fun GarminSource(viewModel: AccountViewModel, state: AccountState, connected: Boolean) {
    val uri = LocalUriHandler.current
    // Not saved across process death on purpose: a key should not end up in saved state.
    var key by remember { mutableStateOf("") }
    SourceCard {
        SourceHeader(
            R.drawable.rounded_watch_24,
            "Garmin",
            if (connected) "Connected. Used first for your score." else "Best choice if you have a Garmin watch",
            connected,
        )
        if (connected) {
            TextButton(viewModel::disconnectGarmin) { Text("Disconnect") }
        } else {
            OutlinedTextField(
                key,
                { key = it },
                Modifier.fillMaxWidth(),
                label = { Text("Personal API key") },
                singleLine = true,
                isError = state.garminError != null,
                supportingText = {
                    Text(state.garminError ?: "Encrypted on this phone and only ever sent to Garmin")
                },
                shape = MaterialTheme.shapes.medium,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HapticButton(
                    "Get a key",
                    { uri.openUri(GarminClient.KEY_PAGE) },
                    icon = R.drawable.rounded_open_in_new_24,
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                HapticButton(
                    if (state.garminBusy) "Checking" else "Connect",
                    { viewModel.connectGarmin(key) { key = "" } },
                    enabled = key.isNotBlank() && !state.garminBusy,
                )
            }
        }
    }
}

@Composable
private fun HealthConnectCard(viewModel: AccountViewModel, status: HealthConnectStatus) {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        viewModel.onHealthPermissionResult()
    }
    SourceCard {
        SourceHeader(
            R.drawable.rounded_health_and_safety_24,
            "Health Connect",
            when (status) {
                HealthConnectStatus.Connected -> "Connected"
                HealthConnectStatus.NotConnected -> "Sleep from almost any watch or app"
                HealthConnectStatus.NeedsUpdate -> "Health Connect has to be installed or updated"
                HealthConnectStatus.Unavailable -> "Not available on this phone"
            },
            status == HealthConnectStatus.Connected,
        )
        when (status) {
            HealthConnectStatus.NotConnected ->
                HapticButton("Connect", { request.launch(viewModel.healthPermissions()) })
            HealthConnectStatus.NeedsUpdate -> HapticButton(
                "Open Play Store",
                {
                    val page = "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"
                    context.startActivity(Intent(Intent.ACTION_VIEW, page.toUri()))
                },
            )
            HealthConnectStatus.Connected -> TextButton(
                { context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) },
            ) { Text("Manage access") }
            HealthConnectStatus.Unavailable -> Unit
        }
    }
}

@Composable
private fun GuideSection(icon: Int, title: String, steps: List<String>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        if (expanded) 180f else 0f,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "arrow",
    )
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        ListRow(
            title,
            leading = { ShapedIcon(icon) },
            trailing = {
                Icon(
                    painterResource(R.drawable.rounded_keyboard_arrow_down_24),
                    if (expanded) "Collapse" else "Expand",
                    Modifier.graphicsLayer { rotationZ = rotation },
                )
            },
            onClick = { expanded = !expanded },
        )
        AnimatedVisibility(expanded) {
            Column(
                Modifier.padding(start = 72.dp, end = 20.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                steps.forEachIndexed { index, step ->
                    Text(
                        "${index + 1}. $step",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(viewModel: AccountViewModel, settings: AppSettings, onBack: () -> Unit, openLicenses: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val store = viewModel.settings
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    SubPage("Settings", onBack, snackbar) { padding ->
        PageColumn(padding) {
            SectionTitle("Appearance", Modifier.padding(top = 0.dp))
            SegmentedPicker(
                ThemeMode.entries,
                settings.theme,
                { viewModel.update { store.setTheme(it) } },
                { if (it == ThemeMode.System) "Automatic" else it.name },
                Modifier.padding(bottom = 8.dp),
            )
            RoundedCardContainer {
                IconToggleItem(
                    R.drawable.rounded_palette_24, "Wallpaper colours", settings.dynamicColor,
                    { viewModel.update { store.setDynamicColor(it) } }, "Match your phone instead of Nightly's own colours",
                )
                IconToggleItem(
                    R.drawable.rounded_contrast_24, "Pitch black", settings.pitchBlack,
                    { viewModel.update { store.setPitchBlack(it) } }, "Black background in dark mode, saves power on OLED",
                )
                IconToggleItem(
                    R.drawable.rounded_blur_on_24, "Blur", settings.blur,
                    { viewModel.update { store.setBlur(it) } }, "Softens content behind the bars. Off in battery saver.",
                )
                IconToggleItem(
                    R.drawable.rounded_vibration_24, "Vibration", settings.haptics,
                    { viewModel.update { store.setHaptics(it) } }, "Small taps when you press things",
                )
            }

            SectionTitle("Sleep goal")
            GoalSlider(settings.goalMinutes) { viewModel.update { store.setGoalMinutes(it) } }

            SectionTitle("Account")
            RoundedCardContainer {
                ListRow(
                    "Sign out",
                    description = "Also forgets the Garmin key on this phone",
                    leading = { ShapedIcon(R.drawable.rounded_logout_24) },
                    onClick = { confirmSignOut = true },
                )
                ListRow(
                    "Delete account",
                    description = "Removes your profile, friends and all sleep data",
                    leading = {
                        ShapedIcon(
                            R.drawable.rounded_delete_24,
                            container = MaterialTheme.colorScheme.errorContainer,
                            content = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    },
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { confirmDelete = true },
                )
            }

            SectionTitle("About")
            RoundedCardContainer {
                ListRow("Nightly", description = "Version ${BuildConfig.VERSION_NAME}", leading = {
                    ShapedIcon(R.drawable.rounded_bedtime_fill1_24)
                })
                NavRow(R.drawable.rounded_info_24, "Licences", "Fonts, icons and design patterns", openLicenses)
            }
        }
    }

    if (confirmSignOut) {
        ConfirmDialog("Sign out?", "Your sleep stays saved for next time.", "Sign out", { confirmSignOut = false }) {
            confirmSignOut = false
            viewModel.signOut()
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            "Delete your account?",
            "Your profile, friends and all of your sleep data are removed for good. This cannot be undone.",
            "Delete",
            { confirmDelete = false },
        ) {
            confirmDelete = false
            viewModel.deleteAccount()
        }
    }
}

@Composable
private fun GoalSlider(minutes: Int, onChange: (Int) -> Unit) {
    val view = LocalView.current
    var value by remember(minutes) { mutableFloatStateOf(minutes.toFloat()) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(formatDuration(value.toInt() * 60), style = MaterialTheme.typography.headlineSmallEmphasized)
        Text(
            "Used for your bedtime tip. It does not change your score.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value,
            {
                val snapped = Math.round(it / 15f) * 15f
                if (snapped != value) HapticUtil.tick(view)
                value = snapped
            },
            onValueChangeFinished = { onChange(value.toInt()) },
            valueRange = 360f..600f,
        )
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    SubPage("Licences", onBack) { padding ->
        PageColumn(padding) {
            RoundedCardContainer {
                ListRow("Google Sans Flex", description = "© Google LLC. SIL Open Font License 1.1")
                ListRow("Material Symbols", description = "© Google LLC. Apache License 2.0")
                ListRow(
                    "android-common",
                    description = "© 2026 sameerasw.com. MIT License. The floating toolbar, card container, picker, " +
                        "blur and ripple are based on its patterns.",
                )
                ListRow("AndroidX, Kotlin, Ktor and Coil", description = "Apache License 2.0")
                ListRow("supabase-kt", description = "MIT License")
            }
        }
    }
}
