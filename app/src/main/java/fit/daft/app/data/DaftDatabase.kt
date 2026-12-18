package fit.daft.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "rides")
data class RideRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val dayIso: String,
    val timestampMs: Long,
    val durationSec: Int,
    val distanceKm: Double,
    val avgPower: Int,
    val maxPower: Int,
    val normalizedPower: Int,
    val intensityFactor: Double,
    val tss: Double,
    val workKj: Double,
    val avgHr: Int,
    val maxHr: Int,
    val avgCadence: Int,
    val xPower: Int,
    val bikeScore: Double,
    val matchesBurned: Int,
    val minWBalPct: Int,
    val rpe: Int? = null,
    val notes: String = "",
    val workoutId: String? = null,
    val zoneSecondsCsv: String,
    val bestWattsJson: String,
    val powerTraceCsv: String,
    val hrTraceCsv: String,
    val wBalTraceCsv: String,
)

@Entity(tableName = "planned_workouts")
data class PlannedWorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dayIso: String,
    val workoutId: String,
    val workoutName: String,
    val category: String,
    val estimatedTss: Int,
    val durationSec: Int,
    val completedRideId: Long? = null,
)

@Entity(tableName = "health_days")
data class HealthDayEntity(
    @PrimaryKey val dayIso: String,
    val hrvMs: Int? = null,
    val restingHr: Int? = null,
    val sleepSeconds: Int? = null,
    val bodyBattery: Int? = null,
)

@Entity(tableName = "custom_workouts")
data class CustomWorkoutEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val description: String,
    val stepsJson: String,
    val createdAtMs: Long,
)

@Dao
interface RideDao {
    @Query("SELECT * FROM rides ORDER BY timestampMs DESC")
    fun observeRides(): Flow<List<RideRecordEntity>>

    @Query("SELECT * FROM rides WHERE id = :id LIMIT 1")
    fun observeRide(id: Long): Flow<RideRecordEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRide(ride: RideRecordEntity): Long

    @Query("UPDATE rides SET rpe = :rpe, notes = :notes WHERE id = :id")
    suspend fun updateRideFeedback(id: Long, rpe: Int?, notes: String)

    @Query("DELETE FROM rides WHERE id = :id")
    suspend fun deleteRide(id: Long)
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM planned_workouts ORDER BY dayIso ASC")
    fun observePlan(): Flow<List<PlannedWorkoutEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlan(item: PlannedWorkoutEntity): Long

    @Query("UPDATE planned_workouts SET completedRideId = :rideId WHERE id = :planId")
    suspend fun markCompleted(planId: Long, rideId: Long)

    @Query("UPDATE planned_workouts SET dayIso = :newDayIso WHERE id = :planId")
    suspend fun movePlan(planId: Long, newDayIso: String)

    @Query("DELETE FROM planned_workouts WHERE id = :planId")
    suspend fun deletePlan(planId: Long)
}

@Dao
interface HealthDao {
    @Query("SELECT * FROM health_days ORDER BY dayIso DESC")
    fun observeHealthDays(): Flow<List<HealthDayEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHealthDay(day: HealthDayEntity)

    @Query("DELETE FROM health_days WHERE dayIso = :dayIso")
    suspend fun deleteHealthDay(dayIso: String)
}

@Dao
interface CustomWorkoutDao {
    @Query("SELECT * FROM custom_workouts ORDER BY createdAtMs DESC")
    fun observeCustomWorkouts(): Flow<List<CustomWorkoutEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomWorkout(workout: CustomWorkoutEntity)

    @Query("DELETE FROM custom_workouts WHERE id = :id")
    suspend fun deleteCustomWorkout(id: String)
}

@Database(
    entities = [
        RideRecordEntity::class,
        PlannedWorkoutEntity::class,
        HealthDayEntity::class,
        CustomWorkoutEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DaftDatabase : RoomDatabase() {
    abstract fun rideDao(): RideDao
    abstract fun planDao(): PlanDao
    abstract fun healthDao(): HealthDao
    abstract fun customWorkoutDao(): CustomWorkoutDao

    companion object {
        @Volatile
        private var INSTANCE: DaftDatabase? = null

        fun getInstance(context: Context): DaftDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DaftDatabase::class.java,
                    "daft_fit_local.db",
                ).build().also { INSTANCE = it }
            }
    }
}
