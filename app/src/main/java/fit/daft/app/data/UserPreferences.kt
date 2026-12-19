package fit.daft.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import fit.daft.app.domain.BeaconPrivacyMode
import fit.daft.app.domain.MetricTileId
import fit.daft.app.domain.SportType
import fit.daft.app.domain.TileGridDensity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "daft_fit_prefs")

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    OUTDOOR("Outdoor"),
}

enum class ShadeStyle(val label: String, val shortLabel: String) {
    SWISS("Swiss Tonal", "SWISS"),
    HARD("Hard Shade", "HARD"),
}

enum class DaftPalette(val label: String) {
    DAFT("TRAC Vermilion"),
    SLATE("Slate Cobalt"),
    CARBON("Carbon Volt"),
    FOREST("Alpine Forest"),
    CRIMSON("Velodrome Crimson"),
}

data class RiderProfile(
    val name: String = "Rider",
    val ftp: Int = 250,
    val weightKg: Double = 75.0,
    val wPrimeJ: Int = 20000,
    val maxHr: Int = 188,
    val restingHr: Int = 56,
    val thresholdPaceSecPerKm: Int = 270, // 4:30 /km
    val runningFtpW: Int = 280,
    val activeSport: SportType = SportType.CYCLING,
    val tileLayoutCycling: List<MetricTileId> = MetricTileId.defaultCycling,
    val tileLayoutRunning: List<MetricTileId> = MetricTileId.defaultRunning,
    val tileGridDensity: TileGridDensity = TileGridDensity.BALANCED_2,
    val backupFolderUri: String? = null,
    val beaconPrivacy: BeaconPrivacyMode = BeaconPrivacyMode.COARSE,
    val beaconIncludeTelemetry: Boolean = true,
    val womenProfileTable: Boolean = false,
    val useModelCpForWBal: Boolean = true,
    val ttsEnabled: Boolean = true,
    val gpsEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val shadeStyle: ShadeStyle = ShadeStyle.SWISS,
    val palette: DaftPalette = DaftPalette.DAFT,
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val NAME = stringPreferencesKey("rider_name")
        val FTP = intPreferencesKey("rider_ftp")
        val WEIGHT = doublePreferencesKey("rider_weight")
        val WPRIME = intPreferencesKey("rider_wprime")
        val MAX_HR = intPreferencesKey("rider_max_hr")
        val REST_HR = intPreferencesKey("rider_rest_hr")
        val THRESHOLD_PACE = intPreferencesKey("threshold_pace_sec_km")
        val RUNNING_FTP = intPreferencesKey("running_ftp_w")
        val ACTIVE_SPORT = stringPreferencesKey("active_sport")
        val TILES_CYCLING = stringPreferencesKey("tiles_cycling")
        val TILES_RUNNING = stringPreferencesKey("tiles_running")
        val TILE_DENSITY = stringPreferencesKey("tile_density")
        val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val BEACON_PRIVACY = stringPreferencesKey("beacon_privacy")
        val BEACON_TELEMETRY = booleanPreferencesKey("beacon_include_telemetry")
        val WOMEN_TABLE = booleanPreferencesKey("women_table")
        val USE_MODEL_CP = booleanPreferencesKey("use_model_cp")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val GPS_ENABLED = booleanPreferencesKey("gps_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHADE_STYLE = stringPreferencesKey("shade_style")
        val PALETTE = stringPreferencesKey("palette")
    }

    private fun readProfile(prefs: androidx.datastore.preferences.core.Preferences): RiderProfile = RiderProfile(
        name = prefs[Keys.NAME] ?: "Rider",
        ftp = prefs[Keys.FTP] ?: 250,
        weightKg = prefs[Keys.WEIGHT] ?: 75.0,
        wPrimeJ = prefs[Keys.WPRIME] ?: 20000,
        maxHr = prefs[Keys.MAX_HR] ?: 188,
        restingHr = prefs[Keys.REST_HR] ?: 56,
        thresholdPaceSecPerKm = prefs[Keys.THRESHOLD_PACE] ?: 270,
        runningFtpW = prefs[Keys.RUNNING_FTP] ?: 280,
        activeSport = prefs[Keys.ACTIVE_SPORT]?.let { runCatching { SportType.valueOf(it) }.getOrNull() } ?: SportType.CYCLING,
        tileLayoutCycling = MetricTileId.decodeList(prefs[Keys.TILES_CYCLING], MetricTileId.defaultCycling),
        tileLayoutRunning = MetricTileId.decodeList(prefs[Keys.TILES_RUNNING], MetricTileId.defaultRunning),
        tileGridDensity = prefs[Keys.TILE_DENSITY]?.let { runCatching { TileGridDensity.valueOf(it) }.getOrNull() } ?: TileGridDensity.BALANCED_2,
        backupFolderUri = prefs[Keys.BACKUP_FOLDER_URI]?.takeIf { it.isNotBlank() },
        beaconPrivacy = prefs[Keys.BEACON_PRIVACY]?.let { runCatching { BeaconPrivacyMode.valueOf(it) }.getOrNull() } ?: BeaconPrivacyMode.COARSE,
        beaconIncludeTelemetry = prefs[Keys.BEACON_TELEMETRY] ?: true,
        womenProfileTable = prefs[Keys.WOMEN_TABLE] ?: false,
        useModelCpForWBal = prefs[Keys.USE_MODEL_CP] ?: true,
        ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
        gpsEnabled = prefs[Keys.GPS_ENABLED] ?: false,
        themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.LIGHT,
        shadeStyle = prefs[Keys.SHADE_STYLE]?.let { runCatching { ShadeStyle.valueOf(it) }.getOrNull() } ?: ShadeStyle.SWISS,
        palette = prefs[Keys.PALETTE]?.let { runCatching { DaftPalette.valueOf(it) }.getOrNull() } ?: DaftPalette.DAFT,
    )

    val profileFlow: Flow<RiderProfile> = context.dataStore.data.map(::readProfile)

    suspend fun updateProfile(update: (RiderProfile) -> RiderProfile) {
        context.dataStore.edit { prefs ->
            val current = readProfile(prefs)
            val next = update(current)
            prefs[Keys.NAME] = next.name
            prefs[Keys.FTP] = next.ftp.coerceIn(50, 600)
            prefs[Keys.WEIGHT] = next.weightKg.coerceIn(35.0, 200.0)
            prefs[Keys.WPRIME] = next.wPrimeJ.coerceIn(5000, 60000)
            prefs[Keys.MAX_HR] = next.maxHr.coerceIn(120, 230)
            prefs[Keys.REST_HR] = next.restingHr.coerceIn(30, 120)
            prefs[Keys.THRESHOLD_PACE] = next.thresholdPaceSecPerKm.coerceIn(150, 600)
            prefs[Keys.RUNNING_FTP] = next.runningFtpW.coerceIn(80, 600)
            prefs[Keys.ACTIVE_SPORT] = next.activeSport.name
            prefs[Keys.TILES_CYCLING] = MetricTileId.encodeList(next.tileLayoutCycling)
            prefs[Keys.TILES_RUNNING] = MetricTileId.encodeList(next.tileLayoutRunning)
            prefs[Keys.TILE_DENSITY] = next.tileGridDensity.name
            if (next.backupFolderUri.isNullOrBlank()) {
                prefs.remove(Keys.BACKUP_FOLDER_URI)
            } else {
                prefs[Keys.BACKUP_FOLDER_URI] = next.backupFolderUri
            }
            prefs[Keys.BEACON_PRIVACY] = next.beaconPrivacy.name
            prefs[Keys.BEACON_TELEMETRY] = next.beaconIncludeTelemetry
            prefs[Keys.WOMEN_TABLE] = next.womenProfileTable
            prefs[Keys.USE_MODEL_CP] = next.useModelCpForWBal
            prefs[Keys.TTS_ENABLED] = next.ttsEnabled
            prefs[Keys.GPS_ENABLED] = next.gpsEnabled
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.SHADE_STYLE] = next.shadeStyle.name
            prefs[Keys.PALETTE] = next.palette.name
        }
    }
}
