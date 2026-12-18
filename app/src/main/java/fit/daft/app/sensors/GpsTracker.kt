package fit.daft.app.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import fit.daft.app.data.GpsTrackPoint
import fit.daft.app.files.WorkoutAndRideCodecs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

data class GpsTelemetryState(
    val enabled: Boolean = false,
    val hasFix: Boolean = false,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val altitudeM: Double = 0.0,
    val speedMps: Double = 0.0,
    val accuracyM: Float = 0f,
    val distanceMeters: Double = 0.0,
    val elevationGainM: Int = 0,
    val statusNote: String? = null,
)

/**
 * Foreground-only Android LocationManager GPS tracker for outdoor rides.
 */
class GpsTracker(private val context: Context) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val _state = MutableStateFlow(GpsTelemetryState())
    val state: StateFlow<GpsTelemetryState> = _state.asStateFlow()

    private var lastLocation: Location? = null
    private var elevationGainAccum = 0.0
    private val trackPoints = mutableListOf<GpsTrackPoint>()

    private val listener = LocationListener { loc ->
        val prev = lastLocation
        var deltaM = 0.0
        if (prev != null) {
            val d = WorkoutAndRideCodecs.haversineMeters(prev.latitude, prev.longitude, loc.latitude, loc.longitude)
            if (d in 1.0..150.0) deltaM = d
            if (loc.hasAltitude() && prev.hasAltitude() && loc.altitude > prev.altitude + 0.5) {
                elevationGainAccum += (loc.altitude - prev.altitude)
            }
        }
        lastLocation = loc
        val speed = if (loc.hasSpeed()) loc.speed.toDouble().coerceAtLeast(0.0) else deltaM
        _state.update {
            it.copy(
                hasFix = true,
                latitude = loc.latitude,
                longitude = loc.longitude,
                altitudeM = if (loc.hasAltitude()) loc.altitude else it.altitudeM,
                speedMps = speed,
                accuracyM = loc.accuracy,
                distanceMeters = it.distanceMeters + deltaM,
                elevationGainM = elevationGainAccum.roundToInt(),
                statusNote = "GPS ±${loc.accuracy.roundToInt()}m",
            )
        }
    }

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasLocationPermission()) {
            _state.update { it.copy(enabled = false, statusNote = "Location permission required for outdoor GPS") }
            return
        }
        val mgr = locationManager
        if (mgr == null) {
            _state.update { it.copy(enabled = false, statusNote = "GPS hardware unavailable") }
            return
        }
        runCatching {
            val provider = when {
                mgr.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                mgr.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> LocationManager.GPS_PROVIDER
            }
            mgr.requestLocationUpdates(provider, 1000L, 1.5f, listener, Looper.getMainLooper())
            _state.update { it.copy(enabled = true, statusNote = "Searching for GPS satellites…") }
        }.onFailure { err ->
            _state.update { it.copy(enabled = false, statusNote = err.message ?: "Unable to start GPS") }
        }
    }

    fun recordPoint(elapsedSec: Int) {
        val cur = _state.value
        if (cur.enabled && cur.hasFix) {
            trackPoints.add(GpsTrackPoint(elapsedSec, cur.latitude, cur.longitude, cur.altitudeM))
        }
    }

    fun snapshotTrackPoints(): List<GpsTrackPoint> = trackPoints.toList()

    fun resetSession() {
        lastLocation = null
        elevationGainAccum = 0.0
        trackPoints.clear()
        _state.update { it.copy(distanceMeters = 0.0, elevationGainM = 0) }
    }

    fun stop() {
        runCatching { locationManager?.removeUpdates(listener) }
        _state.update { it.copy(enabled = false, hasFix = false, statusNote = null) }
    }
}
