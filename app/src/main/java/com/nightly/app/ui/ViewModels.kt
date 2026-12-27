package com.nightly.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nightly.app.AppContainer
import com.nightly.app.data.Friend
import com.nightly.app.data.FriendRequestResult
import com.nightly.app.data.FriendState
import com.nightly.app.data.GoogleSignIn
import com.nightly.app.data.GoogleSignInResult
import com.nightly.app.data.HealthConnectStatus
import com.nightly.app.data.PersonSleep
import com.nightly.app.data.PrivacySettings
import com.nightly.app.data.Profile
import com.nightly.app.data.SleepSync
import com.nightly.app.data.Standing
import com.nightly.app.data.SyncResult
import com.nightly.app.data.runCatchingCancellable
import com.nightly.app.data.userMessage
import com.nightly.app.domain.NightClock
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BoardPeriod(val label: String, val days: Int) {
    LastNight("Last night", 1),
    Week("7-day average", 7),
}

data class RankedStanding(val standing: Standing, val rank: Int?)

/** People with the same score share a rank, so two people can both wear the crown. */
fun List<Standing>.ranked(): List<RankedStanding> = map { row ->
    RankedStanding(row, row.score?.let { score -> 1 + count { (it.score ?: -1) > score } })
}

data class MainState(
    val night: LocalDate = NightClock.lastNight(),
    val profile: Profile? = null,
    val boards: Map<BoardPeriod, List<RankedStanding>> = emptyMap(),
    val mine: PersonSleep? = null,
    val requests: Int = 0,
    val hasSource: Boolean = true,
    val refreshing: Boolean = false,
    val syncing: Boolean = false,
    val error: String? = null,
    val syncProblem: String? = null,
    /** Goes up each time new sleep arrives, which sets off the ripple. */
    val celebrations: Int = 0,
)

class MainViewModel(private val app: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(MainState())
    val state = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val isDemo = app.repository.isDemo

    /** Called each time the app comes to the front. */
    fun onResume() {
        viewModelScope.launch {
            load()
            val settings = app.settings.settings.first()
            val stale = System.currentTimeMillis() - settings.lastSyncMillis > SYNC_AFTER_MILLIS
            if (!isDemo && _state.value.hasSource && (stale || _state.value.mine?.sleep == null)) sync(quiet = true)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            if (_state.value.hasSource) sync(quiet = true) else load()
            _state.update { it.copy(refreshing = false) }
        }
    }

    fun syncNow() {
        viewModelScope.launch { sync(quiet = false) }
    }

    private suspend fun sync(quiet: Boolean) {
        if (_state.value.syncing) return
        _state.update { it.copy(syncing = true) }
        val before = _state.value.mine?.sleep
        val result = app.sync.sync()
        load()
        val after = _state.value.mine?.sleep
        val isNew = after != null && after.score != before?.score
        val problem = when (result) {
            is SyncResult.Synced -> result.warning
            is SyncResult.NothingYet -> result.warning
            is SyncResult.Failed -> result.message
            SyncResult.NoSource -> null
        }
        _state.update {
            it.copy(
                syncing = false,
                syncProblem = problem,
                celebrations = it.celebrations + if (isNew || (!quiet && result is SyncResult.Synced)) 1 else 0,
            )
        }
        if (!quiet) {
            _messages.send(
                when (result) {
                    is SyncResult.Synced -> problem ?: if (isDemo) "This is sample data" else "Your sleep is up to date"
                    is SyncResult.NothingYet -> problem ?: "No sleep from last night yet. Sync your watch first."
                    is SyncResult.Failed -> result.message
                    SyncResult.NoSource -> "Connect Garmin or Health Connect first"
                },
            )
        }
    }

    private suspend fun load() {
        val night = NightClock.lastNight()
        val hasSource = isDemo || app.hasSource()
        // Yesterday's board must not show up as today's while the new one loads.
        _state.update { if (it.night != night) MainState(profile = it.profile, celebrations = it.celebrations) else it }
        runCatchingCancellable {
            coroutineScope {
                val profile = async { app.repository.myProfile() }
                val last = async { app.repository.leaderboard(night, BoardPeriod.LastNight.days) }
                val week = async { app.repository.leaderboard(night, BoardPeriod.Week.days) }
                val friends = async { app.repository.friends() }
                val me = profile.await()
                val mine = app.repository.personSleep(me.id, night)
                // The board may have loaded just before the profile got its Google picture.
                fun List<Standing>.withMyPicture() = map { if (it.isMe) it.copy(avatarUrl = me.avatarUrl) else it }
                _state.update {
                    it.copy(
                        night = night,
                        profile = me,
                        boards = mapOf(
                            BoardPeriod.LastNight to last.await().withMyPicture().ranked(),
                            BoardPeriod.Week to week.await().withMyPicture().ranked(),
                        ),
                        mine = mine,
                        requests = friends.await().count { f -> f.state == FriendState.Received },
                        hasSource = hasSource,
                        error = null,
                    )
                }
            }
        }.onFailure { e -> _state.update { it.copy(error = e.userMessage(), hasSource = hasSource) } }
    }

    private companion object {
        const val SYNC_AFTER_MILLIS = 15 * 60 * 1000L
    }
}

suspend fun AppContainer.hasSource(): Boolean =
    settings.settings.first().garminConnected || health.status() == HealthConnectStatus.Connected

data class PersonState(val person: PersonSleep? = null, val error: String? = null)

class PersonViewModel(private val app: AppContainer, private val userId: String) : ViewModel() {
    private val _state = MutableStateFlow(PersonState())
    val state = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = runCatchingCancellable { app.repository.personSleep(userId, NightClock.lastNight()) }
                .fold({ PersonState(person = it) }, { PersonState(error = it.userMessage()) })
        }
    }
}

data class FriendsState(
    val friends: List<Friend>? = null,
    val myCode: String? = null,
    val sending: Boolean = false,
    val codeError: String? = null,
    val error: String? = null,
)

class FriendsViewModel(private val app: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(FriendsState())
    val state = _state.asStateFlow()
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch { reload() }
    }

    fun clearCodeError() = _state.update { it.copy(codeError = null) }

    fun request(code: String, onSent: () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(sending = true, codeError = null) }
            runCatchingCancellable { app.repository.requestFriend(code) }
                .onSuccess {
                    onSent()
                    reload()
                    _messages.send(if (it == FriendRequestResult.NowFriends) "You are now friends" else "Request sent")
                }
                .onFailure { e -> _state.update { it.copy(codeError = e.userMessage()) } }
            _state.update { it.copy(sending = false) }
        }
    }

    fun accept(friend: Friend) = change("You and ${friend.name} are now friends") {
        app.repository.acceptFriend(friend.userId)
    }

    fun remove(friend: Friend) = change(
        when (friend.state) {
            FriendState.Friend -> "${friend.name} was removed"
            FriendState.Sent -> "Request cancelled"
            FriendState.Received -> "Request declined"
        },
    ) { app.repository.removeFriend(friend.userId) }

    private fun change(done: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            val result = runCatchingCancellable { action() }
            reload()
            _messages.send(result.fold({ done }, { it.userMessage() }))
        }
    }

    private suspend fun reload() {
        runCatchingCancellable { app.repository.friends() to app.repository.myProfile().friendCode }
            .onSuccess { (friends, code) -> _state.update { it.copy(friends = friends, myCode = code, error = null) } }
            .onFailure { e -> _state.update { it.copy(error = e.userMessage()) } }
    }
}

data class AccountState(
    val profile: Profile? = null,
    val privacy: PrivacySettings? = null,
    val health: HealthConnectStatus = HealthConnectStatus.NotConnected,
    val garminBusy: Boolean = false,
    val garminError: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

/** Sign-in, profile, privacy, sleep sources and settings. */
class AccountViewModel(private val app: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(AccountState())
    val state = _state.asStateFlow()
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val settings = app.settings
    val isDemo = app.repository.isDemo

    fun load() {
        viewModelScope.launch {
            refreshHealth()
            runCatchingCancellable { app.repository.myProfile() to app.repository.privacy() }
                .onSuccess { (profile, privacy) ->
                    _state.update { it.copy(profile = profile, privacy = privacy, error = null) }
                }
                .onFailure { e -> _state.update { it.copy(error = e.userMessage()) } }
        }
    }

    fun signIn(activity: Context) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            val error = when (val result = GoogleSignIn.request(activity)) {
                is GoogleSignInResult.Success ->
                    runCatchingCancellable { app.repository.signInWithGoogle(result.idToken, result.nonce) }
                        .exceptionOrNull()?.let { "Could not sign in to Nightly. ${it.userMessage()}" }
                GoogleSignInResult.Cancelled -> null
                is GoogleSignInResult.Failed -> result.message
            }
            _state.update { it.copy(busy = false, error = error) }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            app.repository.signOut()
            app.settings.clearAccount()
            _state.value = AccountState()
        }
    }

    fun deleteAccount() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatchingCancellable { app.repository.deleteAccount() }
                .onSuccess {
                    app.settings.clearAccount()
                    _state.value = AccountState()
                }
                .onFailure { e ->
                    _state.update { it.copy(busy = false) }
                    _messages.send(e.userMessage())
                }
        }
    }

    fun rename(name: String) {
        viewModelScope.launch {
            runCatchingCancellable { app.repository.updateName(name.trim()) }
                .onSuccess { _state.update { it.copy(profile = it.profile?.copy(name = name.trim())) } }
                .onFailure { _messages.send(it.userMessage()) }
        }
    }

    fun changePicture(context: Context, uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatchingCancellable {
                app.repository.updateAvatar(withContext(Dispatchers.IO) { squareJpeg(context, uri) })
                app.repository.myProfile()
            }
                .onSuccess { profile -> _state.update { it.copy(profile = profile) } }
                .onFailure { _messages.send("That picture could not be used. Try another one.") }
            _state.update { it.copy(busy = false) }
        }
    }

    fun setPrivacy(privacy: PrivacySettings) {
        val before = _state.value.privacy
        _state.update { it.copy(privacy = privacy) }
        viewModelScope.launch {
            runCatchingCancellable { app.repository.updatePrivacy(privacy) }.onFailure { e ->
                // The switch has to show what friends can really see.
                _state.update { it.copy(privacy = before) }
                _messages.send(e.userMessage())
            }
        }
    }

    fun connectGarmin(key: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(garminBusy = true, garminError = null) }
            runCatchingCancellable { app.garmin.checkKey(key.trim()) }
                .onSuccess {
                    app.settings.setGarminKey(key.trim())
                    onDone()
                    _messages.send("Garmin is connected")
                    backfill()
                }
                .onFailure { e -> _state.update { it.copy(garminError = e.userMessage()) } }
            _state.update { it.copy(garminBusy = false) }
        }
    }

    fun disconnectGarmin() {
        viewModelScope.launch {
            app.settings.setGarminKey(null)
            _messages.send("Garmin is disconnected. Remember to delete the key on Garmin Connect too.")
        }
    }

    fun healthPermissions(): Set<String> = app.health.permissionsToRequest()

    fun onHealthPermissionResult() {
        viewModelScope.launch {
            refreshHealth()
            if (_state.value.health == HealthConnectStatus.Connected) {
                _messages.send("Health Connect is connected")
                backfill()
            } else {
                _messages.send("Nightly needs access to sleep to use Health Connect")
            }
        }
    }

    fun update(change: suspend () -> Unit) {
        viewModelScope.launch { change() }
    }

    private suspend fun refreshHealth() {
        val status = app.health.status()
        _state.update { it.copy(health = status) }
    }

    private suspend fun backfill() {
        val result = app.sync.sync(SleepSync.BACKFILL_DAYS)
        if (result is SyncResult.Failed) _messages.send(result.message)
    }

    private fun squareJpeg(context: Context, uri: Uri): ByteArray {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = AVATAR_PIXELS / minOf(info.size.width, info.size.height).toFloat()
            decoder.setTargetSize(
                maxOf(AVATAR_PIXELS, (info.size.width * scale).toInt()),
                maxOf(AVATAR_PIXELS, (info.size.height * scale).toInt()),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val square = Bitmap.createBitmap(
            bitmap,
            (bitmap.width - AVATAR_PIXELS) / 2,
            (bitmap.height - AVATAR_PIXELS) / 2,
            AVATAR_PIXELS,
            AVATAR_PIXELS,
        )
        return ByteArrayOutputStream().also { square.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }

    private companion object {
        const val AVATAR_PIXELS = 512
    }
}

