package fit.daft.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "daft_fit_prefs")

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    OUTDOOR("Outdoor"),
}

enum class DaftPalette(val label: String) {
    DAFT("DAFT"),
    SLATE("Slate"),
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
    val womenProfileTable: Boolean = false,
    val useModelCpForWBal: Boolean = true,
    val ttsEnabled: Boolean = true,
    val gpsEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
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
        val WOMEN_TABLE = booleanPreferencesKey("women_table")
        val USE_MODEL_CP = booleanPreferencesKey("use_model_cp")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val GPS_ENABLED = booleanPreferencesKey("gps_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PALETTE = stringPreferencesKey("palette")
    }

    val profileFlow: Flow<RiderProfile> = context.dataStore.data.map { prefs ->
        RiderProfile(
            name = prefs[Keys.NAME] ?: "Rider",
            ftp = prefs[Keys.FTP] ?: 250,
            weightKg = prefs[Keys.WEIGHT] ?: 75.0,
            wPrimeJ = prefs[Keys.WPRIME] ?: 20000,
            maxHr = prefs[Keys.MAX_HR] ?: 188,
            restingHr = prefs[Keys.REST_HR] ?: 56,
            womenProfileTable = prefs[Keys.WOMEN_TABLE] ?: false,
            useModelCpForWBal = prefs[Keys.USE_MODEL_CP] ?: true,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            gpsEnabled = prefs[Keys.GPS_ENABLED] ?: false,
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            palette = prefs[Keys.PALETTE]?.let { runCatching { DaftPalette.valueOf(it) }.getOrNull() } ?: DaftPalette.DAFT,
        )
    }

    suspend fun updateProfile(update: (RiderProfile) -> RiderProfile) {
        context.dataStore.edit { prefs ->
            val current = RiderProfile(
                name = prefs[Keys.NAME] ?: "Rider",
                ftp = prefs[Keys.FTP] ?: 250,
                weightKg = prefs[Keys.WEIGHT] ?: 75.0,
                wPrimeJ = prefs[Keys.WPRIME] ?: 20000,
                maxHr = prefs[Keys.MAX_HR] ?: 188,
                restingHr = prefs[Keys.REST_HR] ?: 56,
                womenProfileTable = prefs[Keys.WOMEN_TABLE] ?: false,
                useModelCpForWBal = prefs[Keys.USE_MODEL_CP] ?: true,
                ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
                gpsEnabled = prefs[Keys.GPS_ENABLED] ?: false,
                themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
                palette = prefs[Keys.PALETTE]?.let { runCatching { DaftPalette.valueOf(it) }.getOrNull() } ?: DaftPalette.DAFT,
            )
            val next = update(current)
            prefs[Keys.NAME] = next.name
            prefs[Keys.FTP] = next.ftp.coerceIn(50, 600)
            prefs[Keys.WEIGHT] = next.weightKg.coerceIn(35.0, 200.0)
            prefs[Keys.WPRIME] = next.wPrimeJ.coerceIn(5000, 60000)
            prefs[Keys.MAX_HR] = next.maxHr.coerceIn(120, 230)
            prefs[Keys.REST_HR] = next.restingHr.coerceIn(30, 120)
            prefs[Keys.WOMEN_TABLE] = next.womenProfileTable
            prefs[Keys.USE_MODEL_CP] = next.useModelCpForWBal
            prefs[Keys.TTS_ENABLED] = next.ttsEnabled
            prefs[Keys.GPS_ENABLED] = next.gpsEnabled
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.PALETTE] = next.palette.name
        }
    }
}
