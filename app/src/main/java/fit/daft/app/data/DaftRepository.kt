package fit.daft.app.data

import fit.daft.app.domain.HealthDayRecord
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.WorkoutStep
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DaftBackupSnapshot(
    val version: Int = 1,
    val exportedAtMs: Long,
    val rides: List<RideRecordEntity>,
    val plannedWorkouts: List<PlannedWorkoutEntity>,
    val healthDays: List<HealthDayEntity>,
    val customWorkouts: List<CustomWorkoutEntity>,
    val nostrFollows: List<NostrFollowEntity>,
    val nostrRelays: List<NostrRelayEntity>,
)

class DaftRepository(
    private val db: DaftDatabase,
    private val prefs: UserPreferencesRepository,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val profile: Flow<RiderProfile> = prefs.profileFlow
    val rides: Flow<List<RideRecordEntity>> = db.rideDao().observeRides()
    val plannedWorkouts: Flow<List<PlannedWorkoutEntity>> = db.planDao().observePlan()
    val healthDays: Flow<List<HealthDayRecord>> = db.healthDao().observeHealthDays().map { list ->
        list.map { HealthDayRecord(it.dayIso, it.hrvMs, it.restingHr, it.sleepSeconds, it.bodyBattery) }
    }
    val customWorkouts: Flow<List<StructuredWorkout>> = db.customWorkoutDao().observeCustomWorkouts().map { list ->
        list.map { entity ->
            val steps = runCatching { json.decodeFromString<List<WorkoutStep>>(entity.stepsJson) }.getOrDefault(emptyList())
            StructuredWorkout(
                id = entity.id,
                name = entity.name,
                category = entity.category,
                description = entity.description,
                steps = steps,
                isCustom = true,
            )
        }
    }
    val nostrFollows: Flow<List<NostrFollowEntity>> = db.nostrDao().observeFollows()
    val nostrFeedEvents: Flow<List<NostrFeedEventEntity>> = db.nostrDao().observeFeedEvents()
    val nostrRelays: Flow<List<NostrRelayEntity>> = db.nostrDao().observeRelays()

    fun observeRide(id: Long): Flow<RideRecordEntity?> = db.rideDao().observeRide(id)

    suspend fun getRideById(id: Long): RideRecordEntity? = db.rideDao().getRideById(id)

    suspend fun findRideByStravaId(externalId: String): RideRecordEntity? = db.rideDao().findByStravaId(externalId)

    suspend fun findRideByIntervalsId(externalId: String): RideRecordEntity? = db.rideDao().findByIntervalsId(externalId)

    suspend fun saveRide(ride: RideRecordEntity): Long = db.rideDao().insertRide(ride)

    suspend fun updateRideFeedback(id: Long, rpe: Int?, notes: String) =
        db.rideDao().updateRideFeedback(id, rpe, notes)

    suspend fun markStravaSynced(rideId: Long, stravaId: String) = db.rideDao().setStravaId(rideId, stravaId)

    suspend fun markIntervalsSynced(rideId: Long, intervalsId: String) = db.rideDao().setIntervalsId(rideId, intervalsId)

    suspend fun markNostrShared(rideId: Long, eventId: String) = db.rideDao().setNostrEventId(rideId, eventId)

    suspend fun deleteRide(id: Long) = db.rideDao().deleteRide(id)

    suspend fun scheduleWorkout(dayIso: String, workout: StructuredWorkout): Long =
        db.planDao().insertPlan(
            PlannedWorkoutEntity(
                dayIso = dayIso,
                workoutId = workout.id,
                workoutName = workout.name,
                category = workout.category,
                estimatedTss = workout.estimatedTss(),
                durationSec = workout.totalDurationSec,
            ),
        )

    suspend fun markPlanCompleted(planId: Long, rideId: Long) = db.planDao().markCompleted(planId, rideId)

    suspend fun movePlan(planId: Long, newDayIso: String) = db.planDao().movePlan(planId, newDayIso)

    suspend fun deletePlan(planId: Long) = db.planDao().deletePlan(planId)

    suspend fun upsertHealthDay(record: HealthDayRecord) =
        db.healthDao().upsertHealthDay(
            HealthDayEntity(
                dayIso = record.dayIso,
                hrvMs = record.hrvMs,
                restingHr = record.restingHr,
                sleepSeconds = record.sleepSeconds,
                bodyBattery = record.bodyBattery,
            ),
        )

    suspend fun saveCustomWorkout(workout: StructuredWorkout) {
        db.customWorkoutDao().insertCustomWorkout(
            CustomWorkoutEntity(
                id = workout.id,
                name = workout.name,
                category = workout.category,
                description = workout.description,
                stepsJson = json.encodeToString(workout.steps),
                createdAtMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteCustomWorkout(id: String) = db.customWorkoutDao().deleteCustomWorkout(id)

    suspend fun updateProfile(update: (RiderProfile) -> RiderProfile) = prefs.updateProfile(update)

    suspend fun ensureDefaultRelays() {
        val current = db.nostrDao().getRelaysOnce()
        if (current.isEmpty()) {
            listOf(
                "wss://relay.damus.io",
                "wss://nos.lol",
                "wss://relay.nostr.band",
            ).forEach { url ->
                db.nostrDao().upsertRelay(NostrRelayEntity(url = url, readEnabled = true, writeEnabled = true))
            }
        }
    }

    suspend fun getRelaysOnce(): List<NostrRelayEntity> = db.nostrDao().getRelaysOnce()

    suspend fun addRelay(url: String) = db.nostrDao().upsertRelay(NostrRelayEntity(url = url))

    suspend fun removeRelay(url: String) = db.nostrDao().deleteRelay(url)

    suspend fun getFollowsOnce(): List<NostrFollowEntity> = db.nostrDao().getFollowsOnce()

    suspend fun addFollow(pubkeyHex: String, npub: String, alias: String) {
        db.nostrDao().upsertFollow(
            NostrFollowEntity(
                pubkeyHex = pubkeyHex,
                npub = npub,
                alias = alias.ifBlank { npub.take(12) + "…" },
                addedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun removeFollow(pubkeyHex: String) {
        db.nostrDao().deleteFollow(pubkeyHex)
        db.nostrDao().deleteEventsForPubkey(pubkeyHex)
    }

    suspend fun upsertNostrFeedEvents(events: List<NostrFeedEventEntity>) {
        if (events.isNotEmpty()) db.nostrDao().upsertFeedEvents(events)
    }

    suspend fun createBackupSnapshotJson(): String {
        val snapshot = DaftBackupSnapshot(
            exportedAtMs = System.currentTimeMillis(),
            rides = db.rideDao().getAllRidesOnce(),
            plannedWorkouts = db.planDao().getAllPlansOnce(),
            healthDays = db.healthDao().getAllHealthOnce(),
            customWorkouts = db.customWorkoutDao().getAllCustomOnce(),
            nostrFollows = db.nostrDao().getFollowsOnce(),
            nostrRelays = db.nostrDao().getRelaysOnce(),
        )
        return json.encodeToString(snapshot)
    }

    suspend fun restoreBackupSnapshotJson(rawJson: String): Int {
        val snapshot = json.decodeFromString<DaftBackupSnapshot>(rawJson)
        var restoredCount = 0
        val existingTimestamps = db.rideDao().getAllRidesOnce().map { it.timestampMs }.toSet()
        snapshot.rides.forEach { ride ->
            if (ride.timestampMs !in existingTimestamps) {
                db.rideDao().insertRide(ride.copy(id = 0))
                restoredCount++
            }
        }
        snapshot.customWorkouts.forEach {
            db.customWorkoutDao().insertCustomWorkout(it)
            restoredCount++
        }
        snapshot.healthDays.forEach {
            db.healthDao().upsertHealthDay(it)
            restoredCount++
        }
        snapshot.plannedWorkouts.forEach {
            db.planDao().insertPlan(it.copy(id = 0))
            restoredCount++
        }
        snapshot.nostrFollows.forEach { db.nostrDao().upsertFollow(it) }
        snapshot.nostrRelays.forEach {
            if (it.url.startsWith("wss://")) db.nostrDao().upsertRelay(it)
        }
        return restoredCount
    }

    suspend fun getProfileOnce(): RiderProfile = prefs.profileFlow.first()
}

fun encodeBestWatts(map: Map<Int, Int>): String =
    map.entries.joinToString(",") { "${it.key}:${it.value}" }

fun decodeBestWatts(raw: String): Map<Int, Int> {
    if (raw.isBlank()) return emptyMap()
    return raw.split(",").mapNotNull { entry ->
        val parts = entry.split(":")
        val k = parts.getOrNull(0)?.toIntOrNull()
        val v = parts.getOrNull(1)?.toIntOrNull()
        if (k != null && v != null) k to v else null
    }.toMap()
}

fun downsampleInts(series: List<Int>, maxPoints: Int = 240): String {
    if (series.isEmpty()) return ""
    if (series.size <= maxPoints) return series.joinToString(",")
    val step = series.size.toDouble() / maxPoints
    return (0 until maxPoints).joinToString(",") { idx ->
        series[(idx * step).toInt().coerceIn(0, series.lastIndex)].toString()
    }
}

fun decodeIntCsv(raw: String): List<Int> =
    if (raw.isBlank()) emptyList() else raw.split(",").mapNotNull { it.toIntOrNull() }

private val gpsJson = Json { ignoreUnknownKeys = true }

fun encodeGpsTrack(points: List<GpsTrackPoint>, maxPoints: Int = 500): String {
    if (points.isEmpty()) return ""
    val sampled = if (points.size <= maxPoints) {
        points
    } else {
        val step = points.size.toDouble() / maxPoints
        (0 until maxPoints).map { idx -> points[(idx * step).toInt().coerceIn(0, points.lastIndex)] }
    }
    return gpsJson.encodeToString(sampled)
}

fun decodeGpsTrack(raw: String): List<GpsTrackPoint> =
    if (raw.isBlank()) emptyList()
    else runCatching { gpsJson.decodeFromString<List<GpsTrackPoint>>(raw) }.getOrDefault(emptyList())
