package com.nightly.app.data

import com.nightly.app.domain.Restlessness
import com.nightly.app.domain.ScoreSource
import com.nightly.app.domain.SleepNight
import com.nightly.app.domain.SleepSource
import com.nightly.app.domain.SleepStage
import com.nightly.app.domain.StageSegment
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionSource
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

class SupabaseRepository(private val supabase: SupabaseClient) : NightlyRepository {
    override val isDemo = false

    private val savedSession = CoroutineScope(SupervisorJob() + Dispatchers.Default).async {
        runCatchingCancellable { openSavedSession() }
    }

    override val session: Flow<SessionState> = flow {
        emit(SessionState.Loading)
        savedSession.await()
        emitAll(supabase.auth.sessionStatus.map(::toSessionState))
    }.distinctUntilChanged()

    /** Signs in with what is on the phone, so the app also opens offline. Supabase renews it meanwhile. */
    private suspend fun openSavedSession() {
        val saved = supabase.auth.sessionManager.loadSessionOrNull() ?: return
        supabase.auth.importSession(saved, autoRefresh = false, source = SessionSource.Storage)
        supabase.auth.importSession(saved, autoRefresh = true, source = SessionSource.Storage)
        if (saved.expiresAt > Clock.System.now()) return
        // Requests need a new token here. A poor connection must not hold up the app for long, though.
        withTimeoutOrNull(RENEWAL_WAIT_MILLIS) {
            supabase.auth.sessionStatus.first {
                it !is SessionStatus.Authenticated || it.session.accessToken != saved.accessToken
            }
        }
    }

    private fun toSessionState(status: SessionStatus): SessionState =
        when (status) {
            is SessionStatus.Authenticated -> SessionState.SignedIn
            // The stored session is still there, it just could not be refreshed yet (usually offline).
            is SessionStatus.RefreshFailure -> SessionState.SignedIn
            is SessionStatus.NotAuthenticated -> SessionState.SignedOut
            SessionStatus.Initializing -> SessionState.Loading
        }

    private val myId: String
        get() = supabase.auth.currentUserOrNull()?.id
            ?: if (supabase.auth.sessionStatus.value is SessionStatus.RefreshFailure) {
                throw IOException("The session could not be renewed")
            } else {
                error("Not signed in")
            }

    override suspend fun signInWithGoogle(idToken: String, nonce: String) {
        supabase.auth.signInWith(IDToken) {
            this.idToken = idToken
            this.nonce = nonce
            provider = Google
        }
    }

    override suspend fun signOut() {
        // Signing out must work offline too, so the local session is cleared either way.
        runCatchingCancellable { supabase.auth.signOut() }.onFailure { supabase.auth.clearSession() }
    }

    override suspend fun deleteAccount() {
        // Files are not covered by the database cascade. The account goes even if there was no picture.
        runCatchingCancellable { supabase.storage.from(AVATARS).delete(avatarPath()) }
        supabase.postgrest.rpc("delete_account")
        supabase.auth.clearSession()
    }

    override suspend fun myProfile(): Profile {
        val profile = supabase.from("profiles").select { filter { eq("id", myId) } }.decodeSingle<Profile>()
        if (profile.avatarUrl != null) return profile
        // The backend copies the Google picture for new accounts. This covers the ones it missed.
        val picture = googlePicture(supabase.auth.currentUserOrNull()?.userMetadata) ?: return profile
        return runCatchingCancellable { saveAvatarUrl(picture) }
            .fold({ profile.copy(avatarUrl = picture) }, { profile })
    }

    override suspend fun updateName(name: String) {
        supabase.from("profiles").update({ set("display_name", name) }) { filter { eq("id", myId) } }
    }

    override suspend fun updateAvatar(jpeg: ByteArray) {
        val bucket = supabase.storage.from(AVATARS)
        bucket.upload(avatarPath(), jpeg) {
            upsert = true
            contentType = ContentType.Image.JPEG
        }
        // The address stays the same, so a version is added to get past image caches.
        val url = "${bucket.publicUrl(avatarPath())}?v=${Instant.now().epochSecond}"
        saveAvatarUrl(url)
    }

    private suspend fun saveAvatarUrl(url: String) {
        supabase.from("profiles").update({ set("avatar_url", url) }) { filter { eq("id", myId) } }
    }

    override suspend fun privacy(): PrivacySettings =
        supabase.from("privacy_settings").select { filter { eq("user_id", myId) } }.decodeSingle()

    override suspend fun updatePrivacy(settings: PrivacySettings) {
        supabase.from("privacy_settings").update({
            set("share_duration", settings.duration)
            set("share_schedule", settings.schedule)
            set("share_stages", settings.stages)
            set("share_restlessness", settings.restlessness)
            set("share_vitals", settings.vitals)
            set("share_history", settings.history)
        }) { filter { eq("user_id", myId) } }
    }

    override suspend fun leaderboard(night: LocalDate, days: Int): List<Standing> =
        supabase.postgrest.rpc(
            "get_leaderboard",
            buildJsonObject {
                put("p_night", night.toString())
                put("p_days", days)
            },
        ).decodeList()

    override suspend fun personSleep(userId: String, night: LocalDate): PersonSleep =
        supabase.postgrest.rpc(
            "get_sleep_detail",
            buildJsonObject {
                put("p_user", userId)
                put("p_night", night.toString())
            },
        ).decodeAs<PersonSleepDto>().toDomain()

    override suspend fun saveSleep(nights: List<SleepNight>) {
        if (nights.isEmpty()) return
        val userId = myId
        supabase.from("sleep_sessions").upsert(nights.map { it.toRow(userId) }) { onConflict = "user_id,night" }
    }

    override suspend fun friends(): List<Friend> = supabase.postgrest.rpc("get_friends").decodeList()

    override suspend fun requestFriend(code: String): FriendRequestResult {
        val result = supabase.postgrest.rpc("request_friend", buildJsonObject { put("p_code", code) }).decodeAs<String>()
        return if (result == "accepted") FriendRequestResult.NowFriends else FriendRequestResult.Sent
    }

    override suspend fun acceptFriend(userId: String) {
        supabase.postgrest.rpc("accept_friend", buildJsonObject { put("p_user", userId) })
    }

    override suspend fun removeFriend(userId: String) {
        supabase.postgrest.rpc("remove_friend", buildJsonObject { put("p_user", userId) })
    }

    private fun avatarPath() = "$myId/avatar.jpg"

    private companion object {
        const val AVATARS = "avatars"
        const val RENEWAL_WAIT_MILLIS = 4_000L
    }
}

internal fun googlePicture(metadata: JsonObject?): String? =
    listOf("avatar_url", "picture")
        .firstNotNullOfOrNull { (metadata?.get(it) as? JsonPrimitive)?.contentOrNull }
        ?.takeIf { it.startsWith("https://") && it.length <= 1000 }

@Serializable
internal data class StageDto(val stage: String, val start: Long, val end: Long)

@Serializable
internal data class SleepRow(
    @SerialName("user_id") val userId: String,
    val night: String,
    val score: Int,
    @SerialName("score_source") val scoreSource: String,
    val source: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String,
    @SerialName("utc_offset_minutes") val utcOffsetMinutes: Int,
    @SerialName("asleep_seconds") val asleepSeconds: Int,
    // No defaults here: a null has to be sent, or an old value would survive the upsert.
    @SerialName("deep_seconds") val deepSeconds: Int?,
    @SerialName("light_seconds") val lightSeconds: Int?,
    @SerialName("rem_seconds") val remSeconds: Int?,
    @SerialName("awake_seconds") val awakeSeconds: Int?,
    @SerialName("awake_count") val awakeCount: Int?,
    val restlessness: String?,
    @SerialName("avg_heart_rate") val avgHeartRate: Float?,
    @SerialName("avg_spo2") val avgSpo2: Float?,
    @SerialName("avg_respiration") val avgRespiration: Float?,
    val stages: List<StageDto>,
)

internal fun SleepNight.toRow(userId: String) = SleepRow(
    userId = userId,
    night = night.toString(),
    score = score,
    scoreSource = scoreSource.key,
    source = source.key,
    startedAt = requireNotNull(startedAt).toString(),
    endedAt = requireNotNull(endedAt).toString(),
    utcOffsetMinutes = offset.totalSeconds / 60,
    asleepSeconds = requireNotNull(asleepSeconds),
    deepSeconds = deepSeconds,
    lightSeconds = lightSeconds,
    remSeconds = remSeconds,
    awakeSeconds = awakeSeconds,
    awakeCount = awakeCount,
    restlessness = restlessness?.key,
    avgHeartRate = avgHeartRate,
    avgSpo2 = avgSpo2,
    avgRespiration = avgRespiration,
    stages = stages.map { StageDto(it.stage.key, it.start, it.end) },
)

@Serializable
internal data class PersonSleepDto(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val name: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_me") val isMe: Boolean,
    val sleep: SleepDto? = null,
    val history: List<HistoryDto> = emptyList(),
    val shares: SharesDto,
) {
    @Serializable
    data class HistoryDto(val night: String, val score: Int)

    @Serializable
    data class SharesDto(
        val duration: Boolean,
        val schedule: Boolean,
        val stages: Boolean,
        val restlessness: Boolean,
        val vitals: Boolean,
        val history: Boolean,
    )

    @Serializable
    data class SleepDto(
        val night: String,
        val score: Int,
        @SerialName("score_source") val scoreSource: String,
        val source: String,
        @SerialName("started_at") val startedAt: String? = null,
        @SerialName("ended_at") val endedAt: String? = null,
        @SerialName("utc_offset_minutes") val utcOffsetMinutes: Int = 0,
        @SerialName("asleep_seconds") val asleepSeconds: Int? = null,
        @SerialName("deep_seconds") val deepSeconds: Int? = null,
        @SerialName("light_seconds") val lightSeconds: Int? = null,
        @SerialName("rem_seconds") val remSeconds: Int? = null,
        @SerialName("awake_seconds") val awakeSeconds: Int? = null,
        @SerialName("awake_count") val awakeCount: Int? = null,
        val restlessness: String? = null,
        @SerialName("avg_heart_rate") val avgHeartRate: Float? = null,
        @SerialName("avg_spo2") val avgSpo2: Float? = null,
        @SerialName("avg_respiration") val avgRespiration: Float? = null,
        val stages: List<StageDto> = emptyList(),
    )

    fun toDomain() = PersonSleep(
        userId = userId,
        name = name,
        avatarUrl = avatarUrl,
        isMe = isMe,
        sleep = sleep?.let { s ->
            SleepNight(
                night = LocalDate.parse(s.night),
                score = s.score,
                scoreSource = ScoreSource.fromKey(s.scoreSource),
                source = SleepSource.fromKey(s.source),
                startedAt = s.startedAt?.let { OffsetDateTime.parse(it).toInstant() },
                endedAt = s.endedAt?.let { OffsetDateTime.parse(it).toInstant() },
                offset = ZoneOffset.ofTotalSeconds(s.utcOffsetMinutes * 60),
                asleepSeconds = s.asleepSeconds,
                deepSeconds = s.deepSeconds,
                lightSeconds = s.lightSeconds,
                remSeconds = s.remSeconds,
                awakeSeconds = s.awakeSeconds,
                awakeCount = s.awakeCount,
                restlessness = Restlessness.fromKey(s.restlessness),
                avgHeartRate = s.avgHeartRate,
                avgSpo2 = s.avgSpo2,
                avgRespiration = s.avgRespiration,
                stages = s.stages.mapNotNull { dto ->
                    SleepStage.fromKey(dto.stage)?.let { StageSegment(it, dto.start, dto.end) }
                },
            )
        },
        history = history.map { NightScore(LocalDate.parse(it.night), it.score) },
        shares = PrivacySettings(
            shares.duration, shares.schedule, shares.stages, shares.restlessness, shares.vitals, shares.history,
        ),
    )
}
