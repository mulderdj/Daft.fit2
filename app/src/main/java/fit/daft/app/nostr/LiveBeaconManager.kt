package fit.daft.app.nostr

import fit.daft.app.data.NostrRelayEntity
import fit.daft.app.domain.BeaconPrivacyMode
import fit.daft.app.domain.RunningMetricsEngine
import fit.daft.app.domain.SportType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.UUID
import kotlin.math.round

data class LiveBeaconState(
    val active: Boolean = false,
    val sessionId: String = "",
    val privacyMode: BeaconPrivacyMode = BeaconPrivacyMode.STATS_ONLY,
    val includeTelemetry: Boolean = true,
    val pulseCount: Int = 0,
    val lastPublishedMs: Long = 0L,
    val lastEventId: String? = null,
    val shareText: String = "",
    val statusMessage: String? = null,
)

/**
 * Privacy-first opt-in Live Beacon publisher.
 * Publishes replaceable Nostr kind:30315 live activity status pulses with strict
 * coordinate rounding/stripping according to BeaconPrivacyMode, and automatically
 * emits an "ended" status when the session stops.
 */
class LiveBeaconManager(
    private val nostrManager: NostrRelayManager,
) {
    companion object {
        const val KIND_LIVE_STATUS = 30315
        const val PULSE_INTERVAL_MS = 20_000L
    }

    private val _state = MutableStateFlow(LiveBeaconState())
    val state: StateFlow<LiveBeaconState> = _state.asStateFlow()

    fun startBeacon(privacy: BeaconPrivacyMode, includeTelemetry: Boolean) {
        val sid = UUID.randomUUID().toString().take(8)
        _state.value = LiveBeaconState(
            active = true,
            sessionId = sid,
            privacyMode = privacy,
            includeTelemetry = includeTelemetry,
            pulseCount = 0,
            statusMessage = "Live Beacon active (${privacy.label})",
        )
    }

    fun updateSettings(privacy: BeaconPrivacyMode, includeTelemetry: Boolean) {
        _state.update {
            it.copy(
                privacyMode = privacy,
                includeTelemetry = includeTelemetry,
                statusMessage = if (it.active) "Beacon privacy: ${privacy.label}" else it.statusMessage,
            )
        }
    }

    fun sanitizeCoords(lat: Double?, lon: Double?, mode: BeaconPrivacyMode): Pair<Double, Double>? {
        if (lat == null || lon == null || (lat == 0.0 && lon == 0.0)) return null
        return when (mode) {
            BeaconPrivacyMode.STATS_ONLY -> null
            BeaconPrivacyMode.COARSE -> (round(lat * 100.0) / 100.0) to (round(lon * 100.0) / 100.0)
            BeaconPrivacyMode.EXACT -> (round(lat * 100_000.0) / 100_000.0) to (round(lon * 100_000.0) / 100_000.0)
        }
    }

    suspend fun publishPulseIfDue(
        sport: SportType,
        elapsedSec: Int,
        distanceKm: Double,
        powerWatts: Int,
        paceSecPerKm: Int,
        hrBpm: Int,
        lat: Double?,
        lon: Double?,
        relays: List<NostrRelayEntity>,
        force: Boolean = false,
    ) {
        val cur = _state.value
        if (!cur.active) return
        val now = System.currentTimeMillis()
        if (!force && (now - cur.lastPublishedMs) < PULSE_INTERVAL_MS) return

        val coords = sanitizeCoords(lat, lon, cur.privacyMode)
        val summary = buildSummaryText(
            status = "LIVE",
            sport = sport,
            elapsedSec = elapsedSec,
            distanceKm = distanceKm,
            powerWatts = powerWatts,
            paceSecPerKm = paceSecPerKm,
            hrBpm = hrBpm,
            includeTelemetry = cur.includeTelemetry,
            coords = coords,
        )

        val tags = buildList {
            add(listOf("d", "daft-beacon"))
            add(listOf("status", "live"))
            add(listOf("session", cur.sessionId))
            add(listOf("sport", sport.name.lowercase(Locale.US)))
            add(listOf("t", "daftfit"))
            add(listOf("expiration", ((now / 1000L) + 1800L).toString()))
            if (coords != null) {
                add(listOf("g", String.format(Locale.US, "%.5f", coords.first), String.format(Locale.US, "%.5f", coords.second)))
            }
        }

        val hasIdentity = nostrManager.identity.value.hasIdentity
        if (hasIdentity && relays.any { it.writeEnabled && it.url.startsWith("wss://") }) {
            val res = nostrManager.publishCustomEvent(KIND_LIVE_STATUS, tags, summary, relays)
            res.onSuccess { (evId, relayCount) ->
                _state.update {
                    it.copy(
                        pulseCount = it.pulseCount + 1,
                        lastPublishedMs = now,
                        lastEventId = evId,
                        shareText = summary,
                        statusMessage = "Live pulse #${it.pulseCount + 1} sent to $relayCount relay(s)",
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        lastPublishedMs = now,
                        shareText = summary,
                        statusMessage = "Beacon local only (${err.message ?: "relays unreachable"})",
                    )
                }
            }
        } else {
            _state.update {
                it.copy(
                    pulseCount = it.pulseCount + 1,
                    lastPublishedMs = now,
                    shareText = summary,
                    statusMessage = "Live Beacon ready (LAN PhoneLink / Share link; add Nostr key to broadcast)",
                )
            }
        }
    }

    suspend fun stopBeacon(
        sport: SportType,
        elapsedSec: Int,
        distanceKm: Double,
        relays: List<NostrRelayEntity>,
    ) {
        val cur = _state.value
        if (!cur.active) return
        val endedSummary = "DAFT.fit ${sport.label} finished — ${formatDuration(elapsedSec)} · ${String.format(Locale.US, "%.1f", distanceKm)} km"
        if (nostrManager.identity.value.hasIdentity && relays.any { it.writeEnabled && it.url.startsWith("wss://") }) {
            val tags = listOf(
                listOf("d", "daft-beacon"),
                listOf("status", "ended"),
                listOf("session", cur.sessionId),
                listOf("sport", sport.name.lowercase(Locale.US)),
            )
            nostrManager.publishCustomEvent(KIND_LIVE_STATUS, tags, endedSummary, relays)
        }
        _state.update {
            it.copy(
                active = false,
                shareText = endedSummary,
                statusMessage = "Live Beacon stopped",
            )
        }
    }

    private fun buildSummaryText(
        status: String,
        sport: SportType,
        elapsedSec: Int,
        distanceKm: Double,
        powerWatts: Int,
        paceSecPerKm: Int,
        hrBpm: Int,
        includeTelemetry: Boolean,
        coords: Pair<Double, Double>?,
    ): String = buildString {
        append("[$status] DAFT.fit ${sport.label} · ${formatDuration(elapsedSec)} · ${String.format(Locale.US, "%.1f", distanceKm)} km")
        if (includeTelemetry) {
            if (sport.isRunning && paceSecPerKm > 0) {
                append(" · ${RunningMetricsEngine.formatPace(paceSecPerKm)}/km")
            } else if (!sport.isRunning && powerWatts > 0) {
                append(" · ${powerWatts}W")
            }
            if (hrBpm > 0) append(" · ${hrBpm} bpm")
        }
        if (coords != null) {
            append(" · Loc ${String.format(Locale.US, "%.3f,%.3f", coords.first, coords.second)}")
        }
    }

    private fun formatDuration(sec: Int): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }
}
