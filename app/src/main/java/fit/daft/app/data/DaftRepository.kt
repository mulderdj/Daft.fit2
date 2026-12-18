package fit.daft.app.data

import fit.daft.app.domain.HealthDayRecord
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.WorkoutStep
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class DaftRepository(
    private val db: DaftDatabase,
    private val prefs: UserPreferencesRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }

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

    fun observeRide(id: Long): Flow<RideRecordEntity?> = db.rideDao().observeRide(id)

    suspend fun saveRide(ride: RideRecordEntity): Long = db.rideDao().insertRide(ride)

    suspend fun updateRideFeedback(id: Long, rpe: Int?, notes: String) =
        db.rideDao().updateRideFeedback(id, rpe, notes)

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
