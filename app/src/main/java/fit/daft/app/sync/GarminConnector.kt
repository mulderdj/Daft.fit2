package fit.daft.app.sync

import android.content.Context
import android.net.Uri
import android.util.Base64
import fit.daft.app.data.DaftRepository
import fit.daft.app.data.RiderProfile
import fit.daft.app.domain.HealthDayRecord
import fit.daft.app.domain.RunningMetricsEngine
import fit.daft.app.domain.SportType
import fit.daft.app.files.WorkoutAndRideCodecs
import fit.daft.app.security.KeystoreVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class GarminConnectorState(
    val configured: Boolean = false,
    val clientId: String = "",
    val connected: Boolean = false,
    val userName: String? = null,
    val isBusy: Boolean = false,
    val lastStatus: String? = null,
)

/**
 * Garmin Connect mobile-native integration with ZERO keys bundled in the APK:
 * 1) Runtime OAuth 2.0 PKCE (S256) credentials entered by user in Settings & stored in KeystoreVault.
 * 2) Direct Garmin Connect file import via Android Storage Access Framework (SAF):
 *    - Garmin .fit activity files (cycling & running)
 *    - Garmin Connect .json wellness/daily-summary exports (Body Battery, HRV, Resting HR, Sleep)
 */
class GarminConnector(private val vault: KeystoreVault) {
    companion object {
        const val REDIRECT_URI = ConnectorsManager.REDIRECT_URI
        private const val GARMIN_AUTH_URL = "https://connect.garmin.com/oauth2Confirm"
        private const val GARMIN_TOKEN_URL = "https://diauth.garmin.com/di-oauth2-service/oauth/token"
        private const val MAX_IMPORT_BYTES = 20 * 1024 * 1024
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var pendingState: String? = null

    @Volatile
    private var pendingCodeVerifier: String? = null

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<GarminConnectorState> = _state.asStateFlow()

    private fun clientId(): String = vault.getString(KeystoreVault.KEY_GARMIN_CLIENT_ID).orEmpty().trim()
    private fun clientSecret(): String = vault.getString(KeystoreVault.KEY_GARMIN_CLIENT_SECRET).orEmpty().trim()

    private fun loadInitial(): GarminConnectorState {
        val id = clientId()
        val secret = clientSecret()
        val token = vault.getString(KeystoreVault.KEY_GARMIN_ACCESS)
        return GarminConnectorState(
            configured = id.isNotEmpty() && secret.isNotEmpty(),
            clientId = id,
            connected = !token.isNullOrBlank(),
            userName = vault.getString(KeystoreVault.KEY_GARMIN_USER_NAME),
        )
    }

    fun saveCredentials(clientId: String, clientSecret: String): Boolean {
        val cId = clientId.trim()
        val cSec = clientSecret.trim()
        if (cId.isEmpty() || cSec.isEmpty()) return false
        vault.putString(KeystoreVault.KEY_GARMIN_CLIENT_ID, cId)
        vault.putString(KeystoreVault.KEY_GARMIN_CLIENT_SECRET, cSec)
        _state.update {
            it.copy(
                configured = true,
                clientId = cId,
                lastStatus = "Saved Garmin OAuth credentials in Keystore vault",
            )
        }
        return true
    }

    fun buildAuthUri(): Result<Uri> {
        val cId = clientId()
        if (cId.isEmpty() || clientSecret().isEmpty()) {
            return Result.failure(
                IllegalStateException("Enter your Garmin Developer Client ID & Secret first, or use Health Connect / FIT import."),
            )
        }
        val verifier = Base64.encodeToString(
            KeystoreVault.randomBytes(32),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val challengeHash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(
            challengeHash,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val stateRand = Base64.encodeToString(
            KeystoreVault.randomBytes(18),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val fullState = "garmin:$stateRand"
        pendingCodeVerifier = verifier
        pendingState = fullState

        val uri = Uri.parse(GARMIN_AUTH_URL).buildUpon()
            .appendQueryParameter("client_id", cId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", fullState)
            .build()
        return Result.success(uri)
    }

    suspend fun handleOAuthCallback(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            pendingState = null
            pendingCodeVerifier = null
            return@withContext Result.failure(IllegalStateException("Garmin authorization declined: $error"))
        }
        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val expected = pendingState
        val verifier = pendingCodeVerifier
        pendingState = null
        pendingCodeVerifier = null

        val stateOk = expected != null && !state.isNullOrBlank() && MessageDigest.isEqual(
            state.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
        if (code.isNullOrBlank() || verifier.isNullOrBlank() || !stateOk) {
            return@withContext Result.failure(SecurityException("Garmin PKCE state verification failed."))
        }

        runCatching {
            val form = FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("client_id", clientId())
                .add("client_secret", clientSecret())
                .add("code", code)
                .add("code_verifier", verifier)
                .add("redirect_uri", REDIRECT_URI)
                .build()
            val req = Request.Builder().url(GARMIN_TOKEN_URL).post(form).build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Garmin token exchange failed (HTTP ${resp.code})")
                val obj = json.parseToJsonElement(body).jsonObject
                val access = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: error("Missing Garmin access_token")
                val refresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L
                val expiresAt = (System.currentTimeMillis() / 1000L) + expiresIn
                val label = "Garmin Connect"

                vault.putString(KeystoreVault.KEY_GARMIN_ACCESS, access)
                if (refresh.isNotBlank()) vault.putString(KeystoreVault.KEY_GARMIN_REFRESH, refresh)
                vault.putString(KeystoreVault.KEY_GARMIN_EXPIRES_AT, expiresAt.toString())
                vault.putString(KeystoreVault.KEY_GARMIN_USER_NAME, label)

                _state.update {
                    it.copy(
                        connected = true,
                        userName = label,
                        lastStatus = "Connected Garmin Connect via PKCE",
                    )
                }
                "Connected Garmin Connect"
            }
        }
    }

    fun disconnect() {
        vault.remove(
            KeystoreVault.KEY_GARMIN_ACCESS,
            KeystoreVault.KEY_GARMIN_REFRESH,
            KeystoreVault.KEY_GARMIN_EXPIRES_AT,
            KeystoreVault.KEY_GARMIN_USER_NAME,
        )
        _state.update { it.copy(connected = false, userName = null, lastStatus = "Disconnected Garmin Connect") }
    }

    /**
     * Imports either a Garmin Connect .fit activity file or a Garmin Connect .json wellness export
     * (Body Battery, HRV, Resting HR, Sleep) via zero-permission SAF URI.
     */
    suspend fun importGarminFileFromUri(
        context: Context,
        uri: Uri,
        displayName: String,
        repository: DaftRepository,
        profile: RiderProfile,
    ): Result<String> = withContext(Dispatchers.IO) {
        _state.update { it.copy(isBusy = true) }
        val result = runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                val bytes = stream.readBytes()
                require(bytes.size <= MAX_IMPORT_BYTES) { "Garmin file exceeds 20 MB limit" }
                bytes
            } ?: error("Could not open selected Garmin file.")

            val lower = displayName.lowercase()
            val isFit = lower.endsWith(".fit") ||
                (raw.size >= 12 && String(raw, 8, 4, Charsets.US_ASCII) == ".FIT")

            if (isFit) {
                val parsed = WorkoutAndRideCodecs.parseFit(
                    bytes = raw,
                    fallbackName = displayName,
                    ftp = profile.ftp,
                    weightKg = profile.weightKg,
                    wPrimeJ = profile.wPrimeJ.toDouble(),
                )
                val looksLikeRun = lower.contains("run") || lower.contains("tread") ||
                    (parsed.avgPower == 0 && parsed.distanceKm > 0.5 && parsed.durationSec > 60 &&
                        (parsed.distanceKm / (parsed.durationSec / 3600.0)) < 21.0)
                val finalRide = if (looksLikeRun) {
                    val speedMps = if (parsed.durationSec > 0) (parsed.distanceKm * 1000.0) / parsed.durationSec else 0.0
                    val avgPace = RunningMetricsEngine.speedMpsToPaceSecPerKm(speedMps)
                    val rTss = RunningMetricsEngine.computeRunTss(
                        durationSec = parsed.durationSec,
                        gapSecPerKm = avgPace,
                        thresholdPaceSecPerKm = profile.thresholdPaceSecPerKm,
                        avgHr = parsed.avgHr,
                        restingHr = profile.restingHr,
                        maxHr = profile.maxHr,
                    )
                    parsed.copy(
                        sportType = if (lower.contains("tread")) SportType.TREADMILL_RUN.name else SportType.OUTDOOR_RUN.name,
                        avgPaceSecPerKm = avgPace,
                        gapSecPerKm = avgPace,
                        tss = (rTss * 10.0).roundToInt() / 10.0,
                    )
                } else parsed
                repository.saveRide(finalRide)
                "Imported Garmin FIT: ${finalRide.name} (${finalRide.sportType.lowercase()})"
            } else {
                val text = String(raw, Charsets.UTF_8)
                val count = importGarminWellnessJson(text, repository)
                require(count > 0) { "No Garmin wellness records (Body Battery / HRV / Sleep / RHR) found in JSON." }
                "Imported $count Garmin wellness day(s)"
            }
        }
        _state.update {
            it.copy(
                isBusy = false,
                lastStatus = result.fold(onSuccess = { it }, onFailure = { e -> e.message ?: "Garmin import failed" }),
            )
        }
        result
    }

    private suspend fun importGarminWellnessJson(rawJson: String, repository: DaftRepository): Int {
        val root = json.parseToJsonElement(rawJson)
        val existingByDay = repository.healthDays.first().associateBy { it.dayIso }.toMutableMap()
        val objects = collectJsonObjects(root)
        var imported = 0

        for (obj in objects) {
            val day = obj.str("calendarDate")
                ?: obj.str("date")
                ?: obj.str("dayIso")
                ?: obj.str("summaryDate")
                ?: continue
            if (runCatching { LocalDate.parse(day.take(10)) }.isFailure) continue
            val dayIso = day.take(10)

            val bb = obj.int("bodyBatteryMostRecentValue")
                ?: obj.int("bodyBatteryHighestValue")
                ?: obj.int("bodyBattery")
                ?: obj.int("chargedValue")
            val rhr = obj.int("restingHeartRate")
                ?: obj.int("restingHr")
                ?: obj.int("minAvgHeartRate")
            val hrv = obj.int("lastNightAvg")
                ?: obj.int("hrvMs")
                ?: obj.int("hrv")
                ?: obj.int("weeklyAvg")
            val sleepSec = obj.int("sleepingSeconds")
                ?: obj.int("sleepTimeSeconds")
                ?: obj.int("sleepSeconds")

            if (bb != null || rhr != null || hrv != null || sleepSec != null) {
                val prev = existingByDay[dayIso] ?: HealthDayRecord(dayIso = dayIso)
                val merged = prev.copy(
                    bodyBattery = bb?.coerceIn(1, 100) ?: prev.bodyBattery,
                    restingHr = rhr?.coerceIn(28, 130) ?: prev.restingHr,
                    hrvMs = hrv?.coerceIn(5, 250) ?: prev.hrvMs,
                    sleepSeconds = sleepSec?.coerceIn(0, 64_800) ?: prev.sleepSeconds,
                )
                repository.upsertHealthDay(merged)
                existingByDay[dayIso] = merged
                imported++
            }
        }
        return imported
    }

    private fun collectJsonObjects(el: JsonElement): List<JsonObject> = when (el) {
        is JsonObject -> listOf(el) + el.values.flatMap { child ->
            if (child is JsonArray || child is JsonObject) collectJsonObjects(child) else emptyList()
        }
        is JsonArray -> el.flatMap { collectJsonObjects(it) }
        else -> emptyList()
    }

    private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonObject.int(key: String): Int? =
        this[key]?.jsonPrimitive?.intOrNull ?: this[key]?.jsonPrimitive?.doubleOrNull?.roundToInt()
}
