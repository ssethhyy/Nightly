package com.nightly.app.data

import com.nightly.app.domain.SleepNight
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class SessionState { Loading, SignedOut, SignedIn }

@Serializable
data class Profile(
    val id: String,
    @SerialName("display_name") val name: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("friend_code") val friendCode: String,
)

@Serializable
data class PrivacySettings(
    @SerialName("share_duration") val duration: Boolean = true,
    @SerialName("share_schedule") val schedule: Boolean = false,
    @SerialName("share_stages") val stages: Boolean = true,
    @SerialName("share_restlessness") val restlessness: Boolean = true,
    @SerialName("share_vitals") val vitals: Boolean = false,
    @SerialName("share_history") val history: Boolean = true,
)

/** One row of the leaderboard. [score] is null while that person is asleep or has not synced yet. */
@Serializable
data class Standing(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val name: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_me") val isMe: Boolean,
    val score: Int? = null,
    val nights: Int = 0,
    @SerialName("asleep_seconds") val asleepSeconds: Int? = null,
)

@Serializable
data class Friend(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val name: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val state: FriendState,
)

@Serializable
enum class FriendState {
    @SerialName("friend") Friend,
    @SerialName("sent") Sent,
    @SerialName("received") Received,
}

data class NightScore(val night: LocalDate, val score: Int)

data class PersonSleep(
    val userId: String,
    val name: String,
    val avatarUrl: String?,
    val isMe: Boolean,
    val sleep: SleepNight?,
    val history: List<NightScore>,
    val shares: PrivacySettings,
)

enum class FriendRequestResult { Sent, NowFriends }

interface NightlyRepository {
    /** True while the app runs on made-up data because no Supabase project is configured. */
    val isDemo: Boolean
    val session: Flow<SessionState>

    suspend fun signInWithGoogle(idToken: String, nonce: String)
    suspend fun signOut()
    suspend fun deleteAccount()

    suspend fun myProfile(): Profile
    suspend fun updateName(name: String)
    suspend fun updateAvatar(jpeg: ByteArray)
    suspend fun privacy(): PrivacySettings
    suspend fun updatePrivacy(settings: PrivacySettings)

    /** @param days 1 for a single night, more for an average over that many nights */
    suspend fun leaderboard(night: LocalDate, days: Int): List<Standing>
    suspend fun personSleep(userId: String, night: LocalDate): PersonSleep
    suspend fun saveSleep(nights: List<SleepNight>)

    suspend fun friends(): List<Friend>
    suspend fun requestFriend(code: String): FriendRequestResult
    suspend fun acceptFriend(userId: String)
    suspend fun removeFriend(userId: String)
}
