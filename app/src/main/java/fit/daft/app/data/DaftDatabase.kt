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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data class GpsTrackPoint(
    val sec: Int,
    val lat: Double,
    val lon: Double,
    val eleM: Double = 0.0,
)

@Serializable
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
    val gpsTrackJson: String = "",
    val elevationGainM: Int = 0,
    val stravaActivityId: String? = null,
    val intervalsActivityId: String? = null,
    val nostrEventId: String? = null,
)

@Serializable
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

@Serializable
@Entity(tableName = "health_days")
data class HealthDayEntity(
    @PrimaryKey val dayIso: String,
    val hrvMs: Int? = null,
    val restingHr: Int? = null,
    val sleepSeconds: Int? = null,
    val bodyBattery: Int? = null,
)

@Serializable
@Entity(tableName = "custom_workouts")
data class CustomWorkoutEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val description: String,
    val stepsJson: String,
    val createdAtMs: Long,
)

@Serializable
@Entity(tableName = "nostr_follows")
data class NostrFollowEntity(
    @PrimaryKey val pubkeyHex: String,
    val npub: String,
    val alias: String,
    val addedAtMs: Long,
)

@Serializable
@Entity(tableName = "nostr_feed_events")
data class NostrFeedEventEntity(
    @PrimaryKey val eventId: String,
    val pubkeyHex: String,
    val authorName: String,
    val createdAtSec: Long,
    val rideName: String,
    val summaryText: String,
    val durationSec: Int,
    val avgPower: Int,
    val normalizedPower: Int,
    val tss: Double,
    val distanceKm: Double,
    val relayUrl: String,
)

@Serializable
@Entity(tableName = "nostr_relays")
data class NostrRelayEntity(
    @PrimaryKey val url: String,
    val readEnabled: Boolean = true,
    val writeEnabled: Boolean = true,
)

@Dao
interface RideDao {
    @Query("SELECT * FROM rides ORDER BY timestampMs DESC")
    fun observeRides(): Flow<List<RideRecordEntity>>

    @Query("SELECT * FROM rides ORDER BY timestampMs DESC")
    suspend fun getAllRidesOnce(): List<RideRecordEntity>

    @Query("SELECT * FROM rides WHERE id = :id LIMIT 1")
    fun observeRide(id: Long): Flow<RideRecordEntity?>

    @Query("SELECT * FROM rides WHERE id = :id LIMIT 1")
    suspend fun getRideById(id: Long): RideRecordEntity?

    @Query("SELECT * FROM rides WHERE stravaActivityId = :externalId LIMIT 1")
    suspend fun findByStravaId(externalId: String): RideRecordEntity?

    @Query("SELECT * FROM rides WHERE intervalsActivityId = :externalId LIMIT 1")
    suspend fun findByIntervalsId(externalId: String): RideRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRide(ride: RideRecordEntity): Long

    @Query("UPDATE rides SET rpe = :rpe, notes = :notes WHERE id = :id")
    suspend fun updateRideFeedback(id: Long, rpe: Int?, notes: String)

    @Query("UPDATE rides SET stravaActivityId = :stravaId WHERE id = :id")
    suspend fun setStravaId(id: Long, stravaId: String)

    @Query("UPDATE rides SET intervalsActivityId = :intervalsId WHERE id = :id")
    suspend fun setIntervalsId(id: Long, intervalsId: String)

    @Query("UPDATE rides SET nostrEventId = :eventId WHERE id = :id")
    suspend fun setNostrEventId(id: Long, eventId: String)

    @Query("DELETE FROM rides WHERE id = :id")
    suspend fun deleteRide(id: Long)
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM planned_workouts ORDER BY dayIso ASC")
    fun observePlan(): Flow<List<PlannedWorkoutEntity>>

    @Query("SELECT * FROM planned_workouts ORDER BY dayIso ASC")
    suspend fun getAllPlansOnce(): List<PlannedWorkoutEntity>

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

    @Query("SELECT * FROM health_days ORDER BY dayIso DESC")
    suspend fun getAllHealthOnce(): List<HealthDayEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHealthDay(day: HealthDayEntity)

    @Query("DELETE FROM health_days WHERE dayIso = :dayIso")
    suspend fun deleteHealthDay(dayIso: String)
}

@Dao
interface CustomWorkoutDao {
    @Query("SELECT * FROM custom_workouts ORDER BY createdAtMs DESC")
    fun observeCustomWorkouts(): Flow<List<CustomWorkoutEntity>>

    @Query("SELECT * FROM custom_workouts ORDER BY createdAtMs DESC")
    suspend fun getAllCustomOnce(): List<CustomWorkoutEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomWorkout(workout: CustomWorkoutEntity)

    @Query("DELETE FROM custom_workouts WHERE id = :id")
    suspend fun deleteCustomWorkout(id: String)
}

@Dao
interface NostrDao {
    @Query("SELECT * FROM nostr_follows ORDER BY addedAtMs DESC")
    fun observeFollows(): Flow<List<NostrFollowEntity>>

    @Query("SELECT * FROM nostr_follows ORDER BY addedAtMs DESC")
    suspend fun getFollowsOnce(): List<NostrFollowEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFollow(follow: NostrFollowEntity)

    @Query("DELETE FROM nostr_follows WHERE pubkeyHex = :pubkeyHex")
    suspend fun deleteFollow(pubkeyHex: String)

    @Query("SELECT * FROM nostr_feed_events ORDER BY createdAtSec DESC LIMIT 100")
    fun observeFeedEvents(): Flow<List<NostrFeedEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeedEvents(events: List<NostrFeedEventEntity>)

    @Query("DELETE FROM nostr_feed_events WHERE pubkeyHex = :pubkeyHex")
    suspend fun deleteEventsForPubkey(pubkeyHex: String)

    @Query("SELECT * FROM nostr_relays ORDER BY url ASC")
    fun observeRelays(): Flow<List<NostrRelayEntity>>

    @Query("SELECT * FROM nostr_relays ORDER BY url ASC")
    suspend fun getRelaysOnce(): List<NostrRelayEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRelay(relay: NostrRelayEntity)

    @Query("DELETE FROM nostr_relays WHERE url = :url")
    suspend fun deleteRelay(url: String)
}

@Database(
    entities = [
        RideRecordEntity::class,
        PlannedWorkoutEntity::class,
        HealthDayEntity::class,
        CustomWorkoutEntity::class,
        NostrFollowEntity::class,
        NostrFeedEventEntity::class,
        NostrRelayEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class DaftDatabase : RoomDatabase() {
    abstract fun rideDao(): RideDao
    abstract fun planDao(): PlanDao
    abstract fun healthDao(): HealthDao
    abstract fun customWorkoutDao(): CustomWorkoutDao
    abstract fun nostrDao(): NostrDao

    companion object {
        @Volatile
        private var INSTANCE: DaftDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE rides ADD COLUMN gpsTrackJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE rides ADD COLUMN elevationGainM INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE rides ADD COLUMN stravaActivityId TEXT")
                db.execSQL("ALTER TABLE rides ADD COLUMN intervalsActivityId TEXT")
                db.execSQL("ALTER TABLE rides ADD COLUMN nostrEventId TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS nostr_follows (
                        pubkeyHex TEXT NOT NULL PRIMARY KEY,
                        npub TEXT NOT NULL,
                        alias TEXT NOT NULL,
                        addedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS nostr_feed_events (
                        eventId TEXT NOT NULL PRIMARY KEY,
                        pubkeyHex TEXT NOT NULL,
                        authorName TEXT NOT NULL,
                        createdAtSec INTEGER NOT NULL,
                        rideName TEXT NOT NULL,
                        summaryText TEXT NOT NULL,
                        durationSec INTEGER NOT NULL,
                        avgPower INTEGER NOT NULL,
                        normalizedPower INTEGER NOT NULL,
                        tss REAL NOT NULL,
                        distanceKm REAL NOT NULL,
                        relayUrl TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS nostr_relays (
                        url TEXT NOT NULL PRIMARY KEY,
                        readEnabled INTEGER NOT NULL,
                        writeEnabled INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        fun getInstance(context: Context): DaftDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DaftDatabase::class.java,
                    "daft_fit_local.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
