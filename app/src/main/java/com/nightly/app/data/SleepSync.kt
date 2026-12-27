package com.nightly.app.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nightly.app.NightlyApp
import com.nightly.app.domain.GarminSleep
import com.nightly.app.domain.HealthSleep
import com.nightly.app.domain.NightClock
import com.nightly.app.domain.ScoreSource
import com.nightly.app.domain.SleepMerger
import com.nightly.app.domain.SleepNight
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SyncResult {
    /** @property warning set when one of two sources failed but the other one still had data */
    data class Synced(val warning: String? = null) : SyncResult
    data class NothingYet(val warning: String? = null) : SyncResult
    data object NoSource : SyncResult
    data class Failed(val message: String) : SyncResult
}

/** Reads sleep from every connected source, combines it with Garmin first, and uploads the result. */
class SleepSync(
    private val garmin: GarminClient,
    private val health: HealthConnectSource,
    private val settings: SettingsStore,
    private val repository: NightlyRepository,
) {
    private val lock = Mutex()

    /** @param days how many nights to look back. The default also picks up a late sync from yesterday. */
    suspend fun sync(days: Int = 2): SyncResult = lock.withLock {
        if (repository.isDemo) return SyncResult.Synced()
        runCatchingCancellable { syncLocked(days) }.getOrElse { SyncResult.Failed(it.userMessage()) }
    }

    private suspend fun syncLocked(days: Int): SyncResult {
        val lastNight = NightClock.lastNight()
        val from = lastNight.minusDays(days - 1L)
        val key = settings.garminKey()
        val healthConnected = health.status() == HealthConnectStatus.Connected
        if (key == null && !healthConnected) return SyncResult.NoSource

        val fromGarmin = key?.let { runCatchingCancellable { readGarmin(it, from, lastNight) } }
        val fromHealth = if (healthConnected) {
            runCatchingCancellable { health.sleep(from, lastNight) }
        } else {
            null
        }
        val results = listOfNotNull(fromGarmin, fromHealth)
        val problem = results.firstNotNullOfOrNull { it.exceptionOrNull() }?.userMessage()
        if (problem != null && results.all { it.isFailure }) return SyncResult.Failed(problem)

        val nights = combine(fromGarmin?.getOrNull().orEmpty(), fromHealth?.getOrNull().orEmpty(), from, lastNight)
        // If Garmin is connected but had nothing for a night, do not replace a Garmin score saved earlier.
        val safe = if (key == null) nights else nights.filterNot { wouldDowngrade(it) }
        repository.saveSleep(safe)
        settings.setLastSync(System.currentTimeMillis())
        return if (nights.any { it.night == lastNight }) SyncResult.Synced(problem) else SyncResult.NothingYet(problem)
    }

    private suspend fun readGarmin(key: String, from: LocalDate, to: LocalDate): List<GarminSleep> {
        val earlier = if (from < to) garmin.sleep(key, from, to.minusDays(1)) else emptyList()
        return earlier + listOfNotNull(garmin.sleep(key, to))
    }

    private suspend fun wouldDowngrade(night: SleepNight): Boolean {
        if (night.scoreSource == ScoreSource.Garmin) return false
        val saved = repository.personSleep(repository.myProfile().id, night.night).sleep
        return saved?.scoreSource == ScoreSource.Garmin
    }

    companion object {
        /** Used right after connecting a source, so the weekly average starts full. */
        const val BACKFILL_DAYS = 7

        fun combine(
            garmin: List<GarminSleep>,
            health: List<HealthSleep>,
            from: LocalDate,
            to: LocalDate,
        ): List<SleepNight> = generateSequence(from) { it.plusDays(1) }
            .takeWhile { it <= to }
            .mapNotNull { night ->
                SleepMerger.merge(garmin.firstOrNull { it.night == night }, health.filter { it.night == night })
            }
            .toList()
    }
}

/** Uploads new sleep in the background, so friends see it without the app being opened. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as NightlyApp).container
        val session = container.repository.session.first { it != SessionState.Loading }
        if (session != SessionState.SignedIn) return Result.success()
        val canRead = container.settings.garminKey() != null || container.health.canReadInBackground()
        if (!canRead) return Result.success()
        // A failure is left for the next hourly run. Retrying sooner would only use up Garmin's request limit.
        container.sync.sync()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("sleep-sync", ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork("sleep-sync")
        }
    }
}
