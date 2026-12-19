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
    val sportType: String = "CYCLING",
    val avgPaceSecPerKm: Int = 0,
    val gapSecPerKm: Int = 0,
    val inclineAvgPct: Double = 0.0,
    val gearId: Long? = null,
    val beaconEventId: String? = null,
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

@Serializable
@Entity(tableName = "gear_items")
data class GearItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sportCategory: String, // "CYCLING" or "RUNNING"
    val brandModel: String = "",
    val isDefault: Boolean = false,
    val totalDistanceKm: Double = 0.0,
    val totalHours: Double = 0.0,
    val maxLifespanKm: Double = 0.0, // e.g. 600 km for running shoes, 0 = unlimited for bikes
    val retired: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(tableName = "gear_components")
data class GearComponentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gearId: Long,
    val name: String,
    val serviceIntervalKm: Double,
    val accumulatedKm: Double = 0.0,
    val lastServicedDayIso: String = "",
)

@Serializable
@Entity(tableName = "quest_claims")
data class QuestClaimEntity(
    @PrimaryKey val questKey: String,
    val claimedDayIso: String,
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

@Dao
interface GearDao {
    @Query("SELECT * FROM gear_items ORDER BY retired ASC, isDefault DESC, createdAtMs ASC")
    fun observeGearItems(): Flow<List<GearItemEntity>>

    @Query("SELECT * FROM gear_items ORDER BY createdAtMs ASC")
    suspend fun getAllGearOnce(): List<GearItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGear(item: GearItemEntity): Long

    @Query("UPDATE gear_items SET isDefault = 0 WHERE sportCategory = :sportCategory")
    suspend fun clearDefaultForSport(sportCategory: String)

    @Query("UPDATE gear_items SET isDefault = 1 WHERE id = :id")
    suspend fun setDefaultGear(id: Long)

    @Query("UPDATE gear_items SET retired = :retired, isDefault = CASE WHEN :retired = 1 THEN 0 ELSE isDefault END WHERE id = :id")
    suspend fun setGearRetired(id: Long, retired: Boolean)

    @Query("UPDATE gear_items SET totalDistanceKm = totalDistanceKm + :distanceKm, totalHours = totalHours + :hours WHERE id = :id")
    suspend fun addGearUsage(id: Long, distanceKm: Double, hours: Double)

    @Query("DELETE FROM gear_items WHERE id = :id")
    suspend fun deleteGear(id: Long)

    @Query("SELECT * FROM gear_components ORDER BY gearId ASC, id ASC")
    fun observeGearComponents(): Flow<List<GearComponentEntity>>

    @Query("SELECT * FROM gear_components ORDER BY id ASC")
    suspend fun getAllComponentsOnce(): List<GearComponentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComponent(component: GearComponentEntity): Long

    @Query("UPDATE gear_components SET accumulatedKm = accumulatedKm + :distanceKm WHERE gearId = :gearId")
    suspend fun addComponentDistanceForGear(gearId: Long, distanceKm: Double)

    @Query("UPDATE gear_components SET accumulatedKm = 0.0, lastServicedDayIso = :dayIso WHERE id = :componentId")
    suspend fun resetComponentService(componentId: Long, dayIso: String)

    @Query("DELETE FROM gear_components WHERE id = :componentId")
    suspend fun deleteComponent(componentId: Long)

    @Query("DELETE FROM gear_components WHERE gearId = :gearId")
    suspend fun deleteComponentsForGear(gearId: Long)
}

@Dao
interface QuestDao {
    @Query("SELECT * FROM quest_claims ORDER BY claimedDayIso DESC")
    fun observeClaims(): Flow<List<QuestClaimEntity>>

    @Query("SELECT * FROM quest_claims")
    suspend fun getAllClaimsOnce(): List<QuestClaimEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClaim(claim: QuestClaimEntity)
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
        GearItemEntity::class,
        GearComponentEntity::class,
        QuestClaimEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class DaftDatabase : RoomDatabase() {
    abstract fun rideDao(): RideDao
    abstract fun planDao(): PlanDao
    abstract fun healthDao(): HealthDao
    abstract fun customWorkoutDao(): CustomWorkoutDao
    abstract fun nostrDao(): NostrDao
    abstract fun gearDao(): GearDao
    abstract fun questDao(): QuestDao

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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE rides ADD COLUMN sportType TEXT NOT NULL DEFAULT 'CYCLING'")
                db.execSQL("ALTER TABLE rides ADD COLUMN avgPaceSecPerKm INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE rides ADD COLUMN gapSecPerKm INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE rides ADD COLUMN inclineAvgPct REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE rides ADD COLUMN gearId INTEGER")
                db.execSQL("ALTER TABLE rides ADD COLUMN beaconEventId TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS gear_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        sportCategory TEXT NOT NULL,
                        brandModel TEXT NOT NULL,
                        isDefault INTEGER NOT NULL,
                        totalDistanceKm REAL NOT NULL,
                        totalHours REAL NOT NULL,
                        maxLifespanKm REAL NOT NULL,
                        retired INTEGER NOT NULL,
                        createdAtMs INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS gear_components (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        gearId INTEGER NOT NULL,
                        name TEXT NOT NULL,
                        serviceIntervalKm REAL NOT NULL,
                        accumulatedKm REAL NOT NULL,
                        lastServicedDayIso TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS quest_claims (
                        questKey TEXT NOT NULL PRIMARY KEY,
                        claimedDayIso TEXT NOT NULL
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
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
