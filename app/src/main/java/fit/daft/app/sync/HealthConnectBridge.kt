package fit.daft.app.sync

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import fit.daft.app.data.DaftRepository
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.domain.HealthDayRecord
import fit.daft.app.domain.SportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE,
}

data class HealthConnectState(
    val availability: HealthConnectAvailability = HealthConnectAvailability.UNAVAILABLE,
    val hasPermissions: Boolean = false,
    val isSyncing: Boolean = false,
    val lastSyncMessage: String? = null,
)

/**
 * Android Health Connect bridge (Jetpack Health Connect 1.1.0):
 * - Reads Sleep, Resting HR, and HRV RMSSD (including data pushed from Garmin Connect,
 *   Wear OS, Pixel Watch, Samsung Health, or Oura into Health Connect).
 * - Writes completed DAFT.fit Cycling & Running workouts as ExerciseSessionRecord.
 */
class HealthConnectBridge(private val context: Context) {
    companion object {
        val REQUIRED_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        )
    }

    private val _state = MutableStateFlow(HealthConnectState(availability = checkAvailability()))
    val state: StateFlow<HealthConnectState> = _state.asStateFlow()

    fun checkAvailability(): HealthConnectAvailability = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_REQUIRED
        else -> HealthConnectAvailability.UNAVAILABLE
    }

    private fun clientOrNull(): HealthConnectClient? =
        if (checkAvailability() == HealthConnectAvailability.AVAILABLE) {
            runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull()
        } else null

    suspend fun refreshStatus(): Boolean = withContext(Dispatchers.IO) {
        val avail = checkAvailability()
        if (avail != HealthConnectAvailability.AVAILABLE) {
            _state.update { it.copy(availability = avail, hasPermissions = false) }
            return@withContext false
        }
        val granted = runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            client.permissionController.getGrantedPermissions()
        }.getOrDefault(emptySet())
        val hasAnyReadOrWrite = granted.containsAll(REQUIRED_PERMISSIONS) ||
            (HealthPermission.getReadPermission(SleepSessionRecord::class) in granted) ||
            (HealthPermission.getWritePermission(ExerciseSessionRecord::class) in granted)
        _state.update { it.copy(availability = avail, hasPermissions = hasAnyReadOrWrite) }
        hasAnyReadOrWrite
    }

    suspend fun syncWellness(repository: DaftRepository): Result<Int> = withContext(Dispatchers.IO) {
        val client = clientOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Health Connect is not available on this device."))
        _state.update { it.copy(isSyncing = true) }

        val result = runCatching {
            val granted = client.permissionController.getGrantedPermissions()
            val end = Instant.now()
            val start = end.minus(Duration.ofDays(14))
            val zone = ZoneId.systemDefault()

            val existingByDay = repository.healthDays.first().associateBy { it.dayIso }.toMutableMap()
            val touchedDays = mutableSetOf<String>()

            if (HealthPermission.getReadPermission(SleepSessionRecord::class) in granted) {
                val resp = client.readRecords(
                    ReadRecordsRequest(
                        recordType = SleepSessionRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                    ),
                )
                val sleepByDay = mutableMapOf<String, Int>()
                resp.records.forEach { rec ->
                    val dayIso = rec.endTime.atZone(zone).toLocalDate().toString()
                    val secs = Duration.between(rec.startTime, rec.endTime).seconds.toInt().coerceIn(0, 64_800)
                    sleepByDay[dayIso] = (sleepByDay[dayIso] ?: 0) + secs
                }
                sleepByDay.forEach { (day, secs) ->
                    val prev = existingByDay[day] ?: HealthDayRecord(dayIso = day)
                    existingByDay[day] = prev.copy(sleepSeconds = secs)
                    touchedDays.add(day)
                }
            }

            if (HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted) {
                val resp = client.readRecords(
                    ReadRecordsRequest(
                        recordType = RestingHeartRateRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                    ),
                )
                resp.records.forEach { rec ->
                    val day = rec.time.atZone(zone).toLocalDate().toString()
                    val rhr = rec.beatsPerMinute.toInt().coerceIn(28, 130)
                    val prev = existingByDay[day] ?: HealthDayRecord(dayIso = day)
                    existingByDay[day] = prev.copy(restingHr = rhr)
                    touchedDays.add(day)
                }
            }

            if (HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class) in granted) {
                val resp = client.readRecords(
                    ReadRecordsRequest(
                        recordType = HeartRateVariabilityRmssdRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                    ),
                )
                val hrvBuckets = mutableMapOf<String, MutableList<Double>>()
                resp.records.forEach { rec ->
                    val day = rec.time.atZone(zone).toLocalDate().toString()
                    hrvBuckets.getOrPut(day) { mutableListOf() }.add(rec.heartRateVariabilityMillis)
                }
                hrvBuckets.forEach { (day, vals) ->
                    val avgHrv = vals.average().roundToInt().coerceIn(5, 250)
                    val prev = existingByDay[day] ?: HealthDayRecord(dayIso = day)
                    existingByDay[day] = prev.copy(hrvMs = avgHrv)
                    touchedDays.add(day)
                }
            }

            touchedDays.forEach { day ->
                existingByDay[day]?.let { repository.upsertHealthDay(it) }
            }
            touchedDays.size
        }

        _state.update {
            it.copy(
                isSyncing = false,
                hasPermissions = result.isSuccess || it.hasPermissions,
                lastSyncMessage = result.fold(
                    onSuccess = { n -> "Health Connect synced $n wellness days" },
                    onFailure = { e -> e.message ?: "Health Connect sync failed" },
                ),
            )
        }
        result
    }

    suspend fun writeExerciseSession(ride: RideRecordEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val client = clientOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Health Connect unavailable"))
        runCatching {
            val granted = client.permissionController.getGrantedPermissions()
            if (HealthPermission.getWritePermission(ExerciseSessionRecord::class) !in granted) {
                error("Health Connect write permission not granted")
            }
            val start = Instant.ofEpochMilli(ride.timestampMs)
            val end = start.plusSeconds(ride.durationSec.coerceAtLeast(10).toLong())
            val offset: ZoneOffset = ZoneId.systemDefault().rules.getOffset(start)
            val sport = runCatching { SportType.valueOf(ride.sportType) }.getOrDefault(SportType.CYCLING)
            val exType = when (sport) {
                SportType.CYCLING -> if (ride.gpsTrackJson.isBlank()) {
                    ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY
                } else {
                    ExerciseSessionRecord.EXERCISE_TYPE_BIKING
                }
                SportType.OUTDOOR_RUN -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
                SportType.TREADMILL_RUN -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL
            }
            val record = ExerciseSessionRecord(
                startTime = start,
                startZoneOffset = offset,
                endTime = end,
                endZoneOffset = offset,
                exerciseType = exType,
                title = ride.name.take(80),
                notes = ride.notes.ifBlank { "Recorded with DAFT.fit (${ride.tss.roundToInt()} TSS)" },
                metadata = Metadata.manualEntry(),
            )
            client.insertRecords(listOf(record))
            Unit
        }
    }
}
