package com.nightly.app.data

import com.nightly.app.domain.Restlessness
import com.nightly.app.domain.ScoreSource
import com.nightly.app.domain.SleepNight
import com.nightly.app.domain.SleepSource
import com.nightly.app.domain.SleepStage
import com.nightly.app.domain.StageSegment
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Made-up people and nights, so the app can be tried before Supabase is set up. Nothing is saved or sent. */
class DemoRepository : NightlyRepository {
    private class Person(val id: String, val name: String, val score: Int?, val shares: PrivacySettings)

    private val me = "me"
    private var myName = "Alex"
    private var myPrivacy = PrivacySettings()
    private val people = mutableListOf(
        Person("1", "Maya", 94, PrivacySettings(schedule = true, vitals = true)),
        Person("2", "Leo", 88, PrivacySettings()),
        Person(me, "Alex", 83, PrivacySettings()),
        Person("3", "Priya", 71, PrivacySettings(stages = false)),
        Person("4", "Tom", 52, PrivacySettings()),
        Person("5", "Aiko", null, PrivacySettings()),
        Person("6", "Sam", null, PrivacySettings()),
    )
    private val requests = mutableListOf(
        Friend("7", "Noah", null, FriendState.Received),
        Friend("8", "Ines", null, FriendState.Sent),
    )

    override val isDemo = true
    override val session: Flow<SessionState> = MutableStateFlow(SessionState.SignedIn)

    override suspend fun signInWithGoogle(idToken: String, nonce: String) = Unit
    override suspend fun signOut() = Unit
    override suspend fun deleteAccount() = Unit

    override suspend fun myProfile() = Profile(me, myName, null, "SLEEPY24")
    override suspend fun updateName(name: String) {
        myName = name
    }
    override suspend fun updateAvatar(jpeg: ByteArray) = Unit
    override suspend fun privacy() = myPrivacy
    override suspend fun updatePrivacy(settings: PrivacySettings) {
        myPrivacy = settings
    }

    override suspend fun leaderboard(night: LocalDate, days: Int): List<Standing> = people
        .map { person ->
            val score = if (days == 1) person.score else history(person, night).map { it.score }.average().toInt()
            Standing(
                userId = person.id,
                name = nameOf(person),
                isMe = person.id == me,
                score = score,
                nights = if (days == 1) 1 else history(person, night).size,
                asleepSeconds = sleepOf(person, night)?.asleepSeconds,
            )
        }
        .sortedWith(compareByDescending<Standing> { it.score ?: -1 }.thenBy { it.name })

    override suspend fun personSleep(userId: String, night: LocalDate): PersonSleep {
        val person = people.first { it.id == userId }
        val mine = person.id == me
        val shares = if (mine) PrivacySettings(schedule = true, vitals = true) else person.shares
        val sleep = sleepOf(person, night)
        return PersonSleep(
            userId = person.id,
            name = nameOf(person),
            avatarUrl = null,
            isMe = mine,
            sleep = sleep?.let { hide(it, shares) },
            history = if (shares.history) history(person, night) else emptyList(),
            shares = shares,
        )
    }

    override suspend fun saveSleep(nights: List<SleepNight>) = Unit

    override suspend fun friends(): List<Friend> =
        requests + people.filter { it.id != me }.map { Friend(it.id, it.name, null, FriendState.Friend) }

    override suspend fun requestFriend(code: String): FriendRequestResult = FriendRequestResult.Sent

    override suspend fun acceptFriend(userId: String) {
        val request = requests.first { it.userId == userId }
        requests.remove(request)
        people += Person(userId, request.name, null, PrivacySettings())
    }

    override suspend fun removeFriend(userId: String) {
        requests.removeAll { it.userId == userId }
        people.removeAll { it.id == userId }
    }

    private fun nameOf(person: Person) = if (person.id == me) myName else person.name

    private fun history(person: Person, night: LocalDate): List<NightScore> {
        val random = Random(person.id.hashCode())
        val base = person.score ?: 76
        return (6 downTo 0).mapNotNull { back ->
            val score = (base + random.nextInt(-14, 8)).coerceIn(35, 98)
            when {
                back > 0 -> NightScore(night.minusDays(back.toLong()), score)
                person.score != null -> NightScore(night, person.score)
                else -> null
            }
        }
    }

    private fun hide(sleep: SleepNight, shares: PrivacySettings): SleepNight {
        val start = sleep.startedAt!!.epochSecond
        return sleep.copy(
            startedAt = sleep.startedAt.takeIf { shares.schedule },
            endedAt = sleep.endedAt.takeIf { shares.schedule },
            asleepSeconds = sleep.asleepSeconds.takeIf { shares.duration },
            deepSeconds = sleep.deepSeconds.takeIf { shares.stages },
            lightSeconds = sleep.lightSeconds.takeIf { shares.stages },
            remSeconds = sleep.remSeconds.takeIf { shares.stages },
            awakeSeconds = sleep.awakeSeconds.takeIf { shares.stages },
            awakeCount = sleep.awakeCount.takeIf { shares.restlessness },
            restlessness = sleep.restlessness.takeIf { shares.restlessness },
            avgHeartRate = sleep.avgHeartRate.takeIf { shares.vitals },
            avgSpo2 = sleep.avgSpo2.takeIf { shares.vitals },
            avgRespiration = sleep.avgRespiration.takeIf { shares.vitals },
            stages = when {
                !shares.stages -> emptyList()
                shares.schedule -> sleep.stages
                else -> sleep.stages.map { it.copy(start = it.start - start, end = it.end - start) }
            },
        )
    }

    private fun sleepOf(person: Person, night: LocalDate): SleepNight? {
        val score = person.score ?: return null
        val random = Random(person.id.hashCode())
        val offset = ZoneOffset.UTC
        val start = night.minusDays(1).atTime(LocalTime.of(22, 40)).plusMinutes(random.nextLong(0, 70))
            .toInstant(offset).epochSecond
        val stages = mutableListOf<StageSegment>()
        var time = start
        fun add(stage: SleepStage, minutes: Int) {
            if (minutes <= 0) return
            stages += StageSegment(stage, time, time + minutes * 60)
            time += minutes * 60
        }
        // Real nights run in cycles of about 90 minutes: deep sleep early on, REM sleep towards the morning.
        val cycles = if (score >= 70) 5 else 4
        repeat(cycles) { cycle ->
            add(SleepStage.Light, random.nextInt(14, 26))
            add(SleepStage.Deep, (38 - cycle * 11 + random.nextInt(-6, 7)) * score / 85)
            add(SleepStage.Light, random.nextInt(16, 34))
            add(SleepStage.Rem, (9 + cycle * 8 + random.nextInt(-3, 6)) * score / 85)
            if (random.nextInt(100) > score - 25) add(SleepStage.Awake, random.nextInt(2, 9 + (95 - score) / 5))
        }
        fun total(stage: SleepStage) = stages.filter { it.stage == stage }.sumOf { it.seconds }.toInt()
        val awake = stages.count { it.stage == SleepStage.Awake }
        return SleepNight(
            night = night,
            score = score,
            scoreSource = if (person.id == "2") ScoreSource.Nightly else ScoreSource.Garmin,
            source = if (person.id == "2") SleepSource.HealthConnect else SleepSource.Garmin,
            startedAt = java.time.Instant.ofEpochSecond(start),
            endedAt = java.time.Instant.ofEpochSecond(time),
            offset = offset,
            asleepSeconds = (time - start).toInt() - total(SleepStage.Awake),
            deepSeconds = total(SleepStage.Deep),
            lightSeconds = total(SleepStage.Light),
            remSeconds = total(SleepStage.Rem),
            awakeSeconds = total(SleepStage.Awake),
            awakeCount = awake,
            restlessness = when {
                awake <= 1 -> Restlessness.Calm
                awake <= 3 -> Restlessness.Some
                else -> Restlessness.Restless
            },
            avgHeartRate = 48f + random.nextInt(14),
            avgSpo2 = 94f + random.nextInt(4),
            avgRespiration = 13f + random.nextInt(4),
            stages = stages,
        )
    }

}
