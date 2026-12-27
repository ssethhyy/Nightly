package com.nightly.app.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.nightly.app.domain.HealthSleep
import com.nightly.app.domain.SleepMerger
import com.nightly.app.domain.SleepStage
import com.nightly.app.domain.StageSegment
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class HealthConnectStatus { Unavailable, NeedsUpdate, NotConnected, Connected }

class HealthConnectSource(private val context: Context) {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun status(): HealthConnectStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE ->
            if (SLEEP_PERMISSION in granted()) HealthConnectStatus.Connected else HealthConnectStatus.NotConnected
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectStatus.NeedsUpdate
        else -> HealthConnectStatus.Unavailable
    }

    suspend fun canReadInBackground(): Boolean =
        status() == HealthConnectStatus.Connected && BACKGROUND_PERMISSION in granted()

    /** Only sleep is required. The rest makes the details richer. */
    fun permissionsToRequest(): Set<String> = buildSet {
        addAll(FOREGROUND_PERMISSIONS)
        val background = client.features.getFeatureStatus(
            HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND,
        )
        if (background == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE) add(BACKGROUND_PERMISSION)
    }

    /** Every sleep session that ended between [from] and [to], both included, with vitals for the main one. */
    suspend fun sleep(from: LocalDate, to: LocalDate): List<HealthSleep> {
        val zone = ZoneId.systemDefault()
        val granted = granted()
        val records = mutableListOf<SleepSessionRecord>()
        var page: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = SleepSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(
                        from.minusDays(1).atTime(LocalTime.NOON).atZone(zone).toInstant(),
                        to.plusDays(1).atStartOfDay(zone).toInstant(),
                    ),
                    pageToken = page,
                ),
            )
            records += response.records
            page = response.pageToken
        } while (page != null)

        return records.map { it.toHealthSleep(zone) }
            .filter { it.night in from..to }
            .groupBy { it.night }
            .flatMap { (_, sessions) ->
                val main = SleepMerger.pickSession(sessions)
                sessions.map { if (it === main) withVitals(it, granted) else it }
            }
    }

    private suspend fun granted() = client.permissionController.getGrantedPermissions()

    private fun SleepSessionRecord.toHealthSleep(zone: ZoneId): HealthSleep {
        val offset = endZoneOffset ?: zone.rules.getOffset(endTime)
        val mapped = stages
            .sortedBy { it.startTime }
            .mapNotNull { stage ->
                val type = when (stage.stage) {
                    SleepSessionRecord.STAGE_TYPE_DEEP -> SleepStage.Deep
                    SleepSessionRecord.STAGE_TYPE_LIGHT -> SleepStage.Light
                    SleepSessionRecord.STAGE_TYPE_REM -> SleepStage.Rem
                    SleepSessionRecord.STAGE_TYPE_AWAKE,
                    SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
                    SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
                    -> SleepStage.Awake
                    else -> null
                }
                type?.let { StageSegment(it, stage.startTime.epochSecond, stage.endTime.epochSecond) }
            }
        // Some apps only write "sleeping" or "awake", which is not enough for a timeline.
        val detailed = mapped.any { it.stage == SleepStage.Deep || it.stage == SleepStage.Rem }
        return HealthSleep(
            night = endTime.atOffset(offset).toLocalDate(),
            startedAt = startTime,
            endedAt = endTime,
            offset = offset,
            packageName = metadata.dataOrigin.packageName,
            stages = if (detailed) mapped else emptyList(),
        )
    }

    private suspend fun withVitals(sleep: HealthSleep, granted: Set<String>): HealthSleep {
        val range = TimeRangeFilter.between(sleep.startedAt, sleep.endedAt)
        // Vitals are a bonus, so a failure here must not lose the night itself.
        val heartRate = optional(HEART_RATE_PERMISSION in granted) {
            client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_AVG), range))[HeartRateRecord.BPM_AVG]
                ?.toFloat()
        }
        val spo2 = optional(SPO2_PERMISSION in granted) {
            client.readRecords(ReadRecordsRequest(OxygenSaturationRecord::class, range)).records
                .map { it.percentage.value }.averageOrNull()
        }
        val respiration = optional(RESPIRATION_PERMISSION in granted) {
            client.readRecords(ReadRecordsRequest(RespiratoryRateRecord::class, range)).records
                .map { it.rate }.averageOrNull()
        }
        return sleep.copy(avgHeartRate = heartRate, avgSpo2 = spo2, avgRespiration = respiration)
    }

    private suspend fun optional(allowed: Boolean, read: suspend () -> Float?): Float? =
        if (allowed) runCatchingCancellable { read() }.getOrNull() else null

    private fun List<Double>.averageOrNull(): Float? = if (isEmpty()) null else average().toFloat()

    companion object {
        val SLEEP_PERMISSION = HealthPermission.getReadPermission(SleepSessionRecord::class)
        private val HEART_RATE_PERMISSION = HealthPermission.getReadPermission(HeartRateRecord::class)
        private val SPO2_PERMISSION = HealthPermission.getReadPermission(OxygenSaturationRecord::class)
        private val RESPIRATION_PERMISSION = HealthPermission.getReadPermission(RespiratoryRateRecord::class)
        private val FOREGROUND_PERMISSIONS =
            setOf(SLEEP_PERMISSION, HEART_RATE_PERMISSION, SPO2_PERMISSION, RESPIRATION_PERMISSION)
        private const val BACKGROUND_PERMISSION = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
    }
}
