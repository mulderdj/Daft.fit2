package fit.daft.app.sync

import android.net.Uri
import android.util.Base64
import fit.daft.app.data.DaftRepository
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.domain.HealthDayRecord
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.WorkoutStep
import fit.daft.app.files.WorkoutAndRideCodecs
import fit.daft.app.security.KeystoreVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class ConnectorStatusState(
    val stravaConfigured: Boolean = false,
    val stravaClientId: String = "",
    val stravaConnected: Boolean = false,
    val stravaAthleteName: String? = null,
    val intervalsConfigured: Boolean = false,
    val intervalsClientId: String = "",
    val intervalsConnected: Boolean = false,
    val intervalsAthleteName: String? = null,
    val isSyncing: Boolean = false,
    val lastSyncSummary: String? = null,
)

class ConnectorsManager(
    private val vault: KeystoreVault,
) {
    companion object {
        const val REDIRECT_URI = "daftfit://oauth/callback"
        private const val STRAVA_AUTH_URL = "https://www.strava.com/oauth/authorize"
        private const val STRAVA_TOKEN_URL = "https://www.strava.com/oauth/token"
        private const val STRAVA_API = "https://www.strava.com/api/v3"

        private const val INTERVALS_AUTH_URL = "https://intervals.icu/oauth/authorize"
        private const val INTERVALS_TOKEN_URL = "https://intervals.icu/api/oauth/token"
        private const val INTERVALS_API = "https://intervals.icu/api/v1"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var pendingOAuthState: String? = null

    private val _status = MutableStateFlow(loadInitialStatus())
    val status: StateFlow<ConnectorStatusState> = _status.asStateFlow()

    private fun stravaClientId(): String = vault.getString(KeystoreVault.KEY_STRAVA_CLIENT_ID).orEmpty().trim()
    private fun stravaClientSecret(): String = vault.getString(KeystoreVault.KEY_STRAVA_CLIENT_SECRET).orEmpty().trim()
    private fun intervalsClientId(): String = vault.getString(KeystoreVault.KEY_INTERVALS_CLIENT_ID).orEmpty().trim()
    private fun intervalsClientSecret(): String = vault.getString(KeystoreVault.KEY_INTERVALS_CLIENT_SECRET).orEmpty().trim()

    private fun loadInitialStatus(): ConnectorStatusState {
        val sId = stravaClientId()
        val sSecret = stravaClientSecret()
        val iId = intervalsClientId()
        val iSecret = intervalsClientSecret()
        val stravaToken = vault.getString(KeystoreVault.KEY_STRAVA_ACCESS)
        val intervalsToken = vault.getString(KeystoreVault.KEY_INTERVALS_ACCESS)
        return ConnectorStatusState(
            stravaConfigured = sId.isNotEmpty() && sSecret.isNotEmpty(),
            stravaClientId = sId,
            stravaConnected = !stravaToken.isNullOrBlank(),
            stravaAthleteName = vault.getString(KeystoreVault.KEY_STRAVA_ATHLETE),
            intervalsConfigured = iId.isNotEmpty() && iSecret.isNotEmpty(),
            intervalsClientId = iId,
            intervalsConnected = !intervalsToken.isNullOrBlank(),
            intervalsAthleteName = vault.getString(KeystoreVault.KEY_INTERVALS_ATHLETE_NAME),
        )
    }

    fun saveStravaCredentials(clientId: String, clientSecret: String): Boolean {
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        if (cleanId.isEmpty() || cleanSecret.isEmpty()) return false
        vault.putString(KeystoreVault.KEY_STRAVA_CLIENT_ID, cleanId)
        vault.putString(KeystoreVault.KEY_STRAVA_CLIENT_SECRET, cleanSecret)
        _status.update {
            it.copy(
                stravaConfigured = true,
                stravaClientId = cleanId,
            )
        }
        return true
    }

    fun saveIntervalsCredentials(clientId: String, clientSecret: String): Boolean {
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        if (cleanId.isEmpty() || cleanSecret.isEmpty()) return false
        vault.putString(KeystoreVault.KEY_INTERVALS_CLIENT_ID, cleanId)
        vault.putString(KeystoreVault.KEY_INTERVALS_CLIENT_SECRET, cleanSecret)
        _status.update {
            it.copy(
                intervalsConfigured = true,
                intervalsClientId = cleanId,
            )
        }
        return true
    }

    private fun newCsrfState(providerPrefix: String): String {
        val rand = Base64.encodeToString(KeystoreVault.randomBytes(18), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return "$providerPrefix:$rand".also { pendingOAuthState = it }
    }

    fun buildStravaAuthUri(): Result<Uri> {
        val clientId = stravaClientId()
        if (clientId.isEmpty() || stravaClientSecret().isEmpty()) {
            return Result.failure(
                IllegalStateException("Enter your Strava Client ID and Client Secret in Settings first."),
            )
        }
        val state = newCsrfState("strava")
        val uri = Uri.parse(STRAVA_AUTH_URL).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("approval_prompt", "auto")
            .appendQueryParameter("scope", "read,activity:read_all,activity:write")
            .appendQueryParameter("state", state)
            .build()
        return Result.success(uri)
    }

    fun buildIntervalsAuthUri(): Result<Uri> {
        val clientId = intervalsClientId()
        if (clientId.isEmpty() || intervalsClientSecret().isEmpty()) {
            return Result.failure(
                IllegalStateException("Enter your Intervals.icu Client ID and Client Secret in Settings first."),
            )
        }
        val state = newCsrfState("intervals")
        val uri = Uri.parse(INTERVALS_AUTH_URL).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", "ACTIVITY:WRITE,CALENDAR:WRITE,WELLNESS:READ")
            .appendQueryParameter("state", state)
            .build()
        return Result.success(uri)
    }

    suspend fun handleOAuthCallback(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        if (uri.scheme != "daftfit" || uri.host != "oauth") {
            return@withContext Result.failure(IllegalArgumentException("Unrecognized OAuth redirect"))
        }
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            pendingOAuthState = null
            return@withContext Result.failure(IllegalStateException("Authorization declined: $error"))
        }
        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val expected = pendingOAuthState
        pendingOAuthState = null
        val stateMatches = expected != null && !state.isNullOrBlank() && MessageDigest.isEqual(
            state.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
        if (code.isNullOrBlank() || !stateMatches) {
            return@withContext Result.failure(SecurityException("OAuth state validation failed — please try connecting again."))
        }

        when {
            state.startsWith("strava:") -> exchangeStravaCode(code)
            state.startsWith("intervals:") -> exchangeIntervalsCode(code)
            else -> Result.failure(IllegalArgumentException("Unknown OAuth provider"))
        }
    }

    private fun exchangeStravaCode(code: String): Result<String> = runCatching {
        val clientId = stravaClientId()
        val clientSecret = stravaClientSecret()
        require(clientId.isNotEmpty() && clientSecret.isNotEmpty()) { "Strava credentials not configured" }
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .add("code", code)
            .add("grant_type", "authorization_code")
            .build()
        val req = Request.Builder().url(STRAVA_TOKEN_URL).post(form).build()
        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Strava token exchange failed (HTTP ${resp.code})")
            val obj = json.parseToJsonElement(bodyStr).jsonObject
            val access = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: error("Missing Strava access_token")
            val refresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val expiresAt = obj["expires_at"]?.jsonPrimitive?.longOrNull ?: (System.currentTimeMillis() / 1000L + 18000L)
            val athleteObj = obj["athlete"] as? JsonObject
            val name = listOfNotNull(
                athleteObj?.get("firstname")?.jsonPrimitive?.contentOrNull,
                athleteObj?.get("lastname")?.jsonPrimitive?.contentOrNull,
            ).joinToString(" ").ifBlank { "Strava Athlete" }

            vault.putString(KeystoreVault.KEY_STRAVA_ACCESS, access)
            if (refresh.isNotBlank()) vault.putString(KeystoreVault.KEY_STRAVA_REFRESH, refresh)
            vault.putString(KeystoreVault.KEY_STRAVA_EXPIRES_AT, expiresAt.toString())
            vault.putString(KeystoreVault.KEY_STRAVA_ATHLETE, name)
            _status.update {
                it.copy(
                    stravaConnected = true,
                    stravaAthleteName = name,
                    lastSyncSummary = "Connected to Strava as $name",
                )
            }
            "Connected Strava ($name)"
        }
    }

    private fun exchangeIntervalsCode(code: String): Result<String> = runCatching {
        val clientId = intervalsClientId()
        val clientSecret = intervalsClientSecret()
        require(clientId.isNotEmpty() && clientSecret.isNotEmpty()) { "Intervals.icu credentials not configured" }
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .build()
        val req = Request.Builder().url(INTERVALS_TOKEN_URL).post(form).build()
        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Intervals.icu token exchange failed (HTTP ${resp.code})")
            val obj = json.parseToJsonElement(bodyStr).jsonObject
            val access = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: error("Missing Intervals.icu access_token")
            val athleteObj = obj["athlete"] as? JsonObject
            val athleteId = athleteObj?.get("id")?.jsonPrimitive?.contentOrNull
                ?: obj["athlete_id"]?.jsonPrimitive?.contentOrNull
                ?: "0"
            val name = athleteObj?.get("name")?.jsonPrimitive?.contentOrNull ?: "Athlete $athleteId"

            vault.putString(KeystoreVault.KEY_INTERVALS_ACCESS, access)
            vault.putString(KeystoreVault.KEY_INTERVALS_ATHLETE_ID, athleteId)
            vault.putString(KeystoreVault.KEY_INTERVALS_ATHLETE_NAME, name)
            _status.update {
                it.copy(
                    intervalsConnected = true,
                    intervalsAthleteName = name,
                    lastSyncSummary = "Connected to Intervals.icu as $name",
                )
            }
            "Connected Intervals.icu ($name)"
        }
    }

    private fun getValidStravaToken(): String? {
        val token = vault.getString(KeystoreVault.KEY_STRAVA_ACCESS) ?: return null
        val expiresAt = vault.getString(KeystoreVault.KEY_STRAVA_EXPIRES_AT)?.toLongOrNull() ?: 0L
        val nowSec = System.currentTimeMillis() / 1000L
        if (expiresAt > nowSec + 120L) return token

        val refresh = vault.getString(KeystoreVault.KEY_STRAVA_REFRESH) ?: return token
        val clientId = stravaClientId()
        val clientSecret = stravaClientSecret()
        if (clientId.isEmpty() || clientSecret.isEmpty()) return token
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .build()
        return runCatching {
            client.newCall(Request.Builder().url(STRAVA_TOKEN_URL).post(form).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use token
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val nextAccess = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: return@use token
                val nextRefresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull ?: refresh
                val nextExp = obj["expires_at"]?.jsonPrimitive?.longOrNull ?: (nowSec + 18000L)
                vault.putString(KeystoreVault.KEY_STRAVA_ACCESS, nextAccess)
                vault.putString(KeystoreVault.KEY_STRAVA_REFRESH, nextRefresh)
                vault.putString(KeystoreVault.KEY_STRAVA_EXPIRES_AT, nextExp.toString())
                nextAccess
            }
        }.getOrDefault(token)
    }

    suspend fun uploadRideToStrava(ride: RideRecordEntity): Result<String> = withContext(Dispatchers.IO) {
        val token = getValidStravaToken()
            ?: return@withContext Result.failure(IllegalStateException("Connect Strava in Settings first."))
        runCatching {
            val fitBytes = WorkoutAndRideCodecs.exportFit(ride)
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("data_type", "fit")
                .addFormDataPart("name", ride.name)
                .addFormDataPart("description", ride.notes.ifBlank { "Recorded with DAFT.fit Android" })
                .addFormDataPart(
                    "file",
                    "daft_${ride.id}.fit",
                    fitBytes.toRequestBody("application/octet-stream".toMediaType()),
                )
                .build()
            val req = Request.Builder()
                .url("$STRAVA_API/uploads")
                .header("Authorization", "Bearer $token")
                .post(multipart)
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Strava upload failed (HTTP ${resp.code})")
                val obj = json.parseToJsonElement(body).jsonObject
                obj["activity_id"]?.jsonPrimitive?.contentOrNull
                    ?: obj["id"]?.jsonPrimitive?.contentOrNull
                    ?: "uploaded"
            }
        }
    }

    suspend fun syncStravaActivities(repository: DaftRepository, ftp: Int): Result<Int> = withContext(Dispatchers.IO) {
        val token = getValidStravaToken()
            ?: return@withContext Result.failure(IllegalStateException("Strava is not connected."))
        _status.update { it.copy(isSyncing = true) }
        val result = runCatching {
            val req = Request.Builder()
                .url("$STRAVA_API/athlete/activities?per_page=15")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Strava sync failed (HTTP ${resp.code})")
                val arr = json.parseToJsonElement(body).jsonArray
                var imported = 0
                for (el in arr) {
                    val obj = el.jsonObject
                    val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (!type.contains("Ride", ignoreCase = true)) continue
                    val extId = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                    if (repository.findRideByStravaId(extId) != null) continue

                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Strava Ride"
                    val startDate = obj["start_date"]?.jsonPrimitive?.contentOrNull
                    val tsMs = startDate?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                        ?: System.currentTimeMillis()
                    val dayIso = startDate?.take(10) ?: LocalDate.now().toString()
                    val durSec = obj["moving_time"]?.jsonPrimitive?.intOrNull ?: obj["elapsed_time"]?.jsonPrimitive?.intOrNull ?: 0
                    val distKm = ((obj["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0) / 1000.0 * 100.0).roundToInt() / 100.0
                    val avgW = obj["average_watts"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
                    val npW = obj["weighted_average_watts"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: avgW
                    val maxW = obj["max_watts"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: npW
                    val kj = obj["kilojoules"]?.jsonPrimitive?.doubleOrNull ?: (avgW * durSec / 1000.0)
                    val avgHr = obj["average_heartrate"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
                    val maxHr = obj["max_heartrate"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: avgHr
                    val elev = obj["total_elevation_gain"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
                    val ifVal = if (ftp > 0 && npW > 0) (npW.toDouble() / ftp) else 0.0
                    val tssVal = if (ifVal > 0 && durSec > 0) (durSec * npW * ifVal) / (ftp * 36.0) else 0.0

                    repository.saveRide(
                        RideRecordEntity(
                            name = name,
                            dayIso = dayIso,
                            timestampMs = tsMs,
                            durationSec = durSec,
                            distanceKm = distKm,
                            avgPower = avgW,
                            maxPower = maxW,
                            normalizedPower = npW,
                            intensityFactor = (ifVal * 100.0).roundToInt() / 100.0,
                            tss = (tssVal * 10.0).roundToInt() / 10.0,
                            workKj = (kj * 10.0).roundToInt() / 10.0,
                            avgHr = avgHr,
                            maxHr = maxHr,
                            avgCadence = obj["average_cadence"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0,
                            xPower = npW,
                            bikeScore = (tssVal * 10.0).roundToInt() / 10.0,
                            matchesBurned = 0,
                            minWBalPct = 100,
                            zoneSecondsCsv = "0,0,0,0,0,0,0",
                            bestWattsJson = "",
                            powerTraceCsv = "",
                            hrTraceCsv = "",
                            wBalTraceCsv = "",
                            elevationGainM = elev,
                            stravaActivityId = extId,
                        ),
                    )
                    imported++
                }
                imported
            }
        }
        _status.update {
            it.copy(
                isSyncing = false,
                lastSyncSummary = result.fold(
                    onSuccess = { n -> "Strava sync complete ($n new rides)" },
                    onFailure = { e -> e.message ?: "Strava sync failed" },
                ),
            )
        }
        result
    }

    suspend fun uploadRideToIntervals(ride: RideRecordEntity): Result<String> = withContext(Dispatchers.IO) {
        val token = vault.getString(KeystoreVault.KEY_INTERVALS_ACCESS)
            ?: return@withContext Result.failure(IllegalStateException("Connect Intervals.icu in Settings first."))
        val athleteId = vault.getString(KeystoreVault.KEY_INTERVALS_ATHLETE_ID) ?: "0"
        runCatching {
            val fitBytes = WorkoutAndRideCodecs.exportFit(ride)
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("name", ride.name)
                .addFormDataPart(
                    "file",
                    "daft_${ride.id}.fit",
                    fitBytes.toRequestBody("application/octet-stream".toMediaType()),
                )
                .build()
            val req = Request.Builder()
                .url("$INTERVALS_API/athlete/$athleteId/activities")
                .header("Authorization", "Bearer $token")
                .post(multipart)
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Intervals.icu upload failed (HTTP ${resp.code})")
                val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                obj?.get("id")?.jsonPrimitive?.contentOrNull ?: "uploaded"
            }
        }
    }

    suspend fun syncIntervalsIcu(repository: DaftRepository): Result<String> = withContext(Dispatchers.IO) {
        val token = vault.getString(KeystoreVault.KEY_INTERVALS_ACCESS)
            ?: return@withContext Result.failure(IllegalStateException("Intervals.icu is not connected."))
        val athleteId = vault.getString(KeystoreVault.KEY_INTERVALS_ATHLETE_ID) ?: "0"
        _status.update { it.copy(isSyncing = true) }

        val result = runCatching {
            val today = LocalDate.now()
            val past14 = today.minusDays(14).toString()
            val next14 = today.plusDays(14).toString()
            val todayIso = today.toString()

            var wellnessCount = 0
            var planCount = 0
            var ridesCount = 0

            // 1. Wellness (HRV, resting HR, sleep)
            fetchJsonArray("$INTERVALS_API/athlete/$athleteId/wellness?oldest=$past14&newest=$todayIso", token)?.forEach { el ->
                val obj = el.jsonObject
                val day = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val hrv = obj["hrv"]?.jsonPrimitive?.doubleOrNull?.roundToInt()
                val rhr = obj["restingHR"]?.jsonPrimitive?.intOrNull
                val sleepSec = obj["sleepSecs"]?.jsonPrimitive?.intOrNull
                if (hrv != null || rhr != null || sleepSec != null) {
                    repository.upsertHealthDay(
                        HealthDayRecord(dayIso = day, hrvMs = hrv, restingHr = rhr, sleepSeconds = sleepSec),
                    )
                    wellnessCount++
                }
            }

            // 2. Planned workouts on calendar
            fetchJsonArray("$INTERVALS_API/athlete/$athleteId/events?oldest=$todayIso&newest=$next14&category=WORKOUT", token)?.forEach { el ->
                val obj = el.jsonObject
                val day = obj["start_date_local"]?.jsonPrimitive?.contentOrNull?.take(10) ?: return@forEach
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Intervals Workout"
                val dur = obj["moving_time"]?.jsonPrimitive?.intOrNull ?: 3600
                val tss = obj["icu_training_load"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 60
                val extId = "icu-plan-${obj["id"]?.jsonPrimitive?.contentOrNull ?: name.hashCode()}"
                val w = StructuredWorkout(
                    id = extId,
                    name = name,
                    category = "Intervals.icu",
                    description = obj["description"]?.jsonPrimitive?.contentOrNull?.take(200) ?: "Synced from Intervals.icu",
                    steps = listOf(
                        WorkoutStep((dur * 0.15).roundToInt().coerceAtLeast(300), 0.55, 0.70, 88, cue = "Warm-up"),
                        WorkoutStep((dur * 0.70).roundToInt().coerceAtLeast(600), 0.82, 0.82, 90, cue = name),
                        WorkoutStep((dur * 0.15).roundToInt().coerceAtLeast(300), 0.60, 0.45, 85, cue = "Cool-down"),
                    ),
                    isCustom = true,
                )
                repository.saveCustomWorkout(w)
                repository.scheduleWorkout(day, w.copy(steps = w.steps))
                planCount++
            }

            // 3. Recent completed rides
            fetchJsonArray("$INTERVALS_API/athlete/$athleteId/activities?oldest=$past14&newest=$todayIso", token)?.forEach { el ->
                val obj = el.jsonObject
                val extId = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                if (repository.findRideByIntervalsId(extId) != null) return@forEach
                val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!type.contains("Ride", ignoreCase = true) && type.isNotBlank()) return@forEach

                val dayIso = obj["start_date_local"]?.jsonPrimitive?.contentOrNull?.take(10) ?: todayIso
                val dur = obj["moving_time"]?.jsonPrimitive?.intOrNull ?: 0
                val avgW = obj["icu_average_watts"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
                val npW = obj["icu_weighted_avg_watts"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: avgW
                val tss = obj["icu_training_load"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val ifVal = (obj["icu_intensity"]?.jsonPrimitive?.doubleOrNull ?: 0.0) / 100.0

                repository.saveRide(
                    RideRecordEntity(
                        name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Intervals.icu Ride",
                        dayIso = dayIso,
                        timestampMs = System.currentTimeMillis(),
                        durationSec = dur,
                        distanceKm = ((obj["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0) / 1000.0 * 100.0).roundToInt() / 100.0,
                        avgPower = avgW,
                        maxPower = npW,
                        normalizedPower = npW,
                        intensityFactor = (ifVal * 100.0).roundToInt() / 100.0,
                        tss = (tss * 10.0).roundToInt() / 10.0,
                        workKj = (avgW * dur / 1000.0 * 10.0).roundToInt() / 10.0,
                        avgHr = obj["average_heartrate"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0,
                        maxHr = obj["max_heartrate"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0,
                        avgCadence = obj["average_cadence"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0,
                        xPower = npW,
                        bikeScore = (tss * 10.0).roundToInt() / 10.0,
                        matchesBurned = 0,
                        minWBalPct = 100,
                        zoneSecondsCsv = "0,0,0,0,0,0,0",
                        bestWattsJson = "",
                        powerTraceCsv = "",
                        hrTraceCsv = "",
                        wBalTraceCsv = "",
                        intervalsActivityId = extId,
                    ),
                )
                ridesCount++
            }
            "Synced Intervals.icu: $ridesCount rides · $planCount plans · $wellnessCount wellness days"
        }

        _status.update {
            it.copy(
                isSyncing = false,
                lastSyncSummary = result.fold(onSuccess = { it }, onFailure = { e -> e.message ?: "Intervals.icu sync failed" }),
            )
        }
        result
    }

    private fun fetchJsonArray(url: String, bearerToken: String): JsonArray? {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearerToken")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            runCatching { json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray }.getOrNull()
        }
    }

    fun disconnectStrava() {
        vault.remove(
            KeystoreVault.KEY_STRAVA_ACCESS,
            KeystoreVault.KEY_STRAVA_REFRESH,
            KeystoreVault.KEY_STRAVA_EXPIRES_AT,
            KeystoreVault.KEY_STRAVA_ATHLETE,
        )
        _status.update { it.copy(stravaConnected = false, stravaAthleteName = null, lastSyncSummary = "Disconnected Strava") }
    }

    fun disconnectIntervals() {
        vault.remove(
            KeystoreVault.KEY_INTERVALS_ACCESS,
            KeystoreVault.KEY_INTERVALS_ATHLETE_ID,
            KeystoreVault.KEY_INTERVALS_ATHLETE_NAME,
        )
        _status.update { it.copy(intervalsConnected = false, intervalsAthleteName = null, lastSyncSummary = "Disconnected Intervals.icu") }
    }
}
