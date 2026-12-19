package fit.daft.app.domain

import kotlinx.serialization.Serializable

@Serializable
enum class SportType(val label: String, val shortLabel: String, val isRunning: Boolean) {
    CYCLING("Cycling", "RIDE", false),
    OUTDOOR_RUN("Outdoor Run", "RUN", true),
    TREADMILL_RUN("Treadmill", "TREAD", true),
}

enum class TileGridDensity(val label: String, val columns: Int) {
    BIG_1("Big 1-Col", 1),
    BALANCED_2("2-Up Grid", 2),
    COMPACT_3("3-Up Dense", 3),
}

enum class BeaconPrivacyMode(val label: String, val description: String) {
    STATS_ONLY("Stats Only", "Publishes live pace/power/HR with no location coordinates"),
    COARSE("Coarse (~1 km)", "Rounds GPS coordinates to ~1 km neighborhood precision"),
    EXACT("Exact GPS", "Publishes full GPS coordinates while beacon is active"),
}

enum class MetricTileId(val label: String, val unit: String) {
    HEART_RATE("Heart Rate", "bpm"),
    CADENCE("Cadence", "rpm"),
    RUN_CADENCE("Run Cadence", "spm"),
    PACE("Pace", "/km"),
    GAP("Grade-Adj Pace", "/km"),
    SPEED("Speed", "km/h"),
    INCLINE("Incline", "%"),
    ELAPSED("Elapsed", "time"),
    DISTANCE("Distance", "km"),
    ELEVATION("Elev Gain", "m"),
    TARGET("Target", ""),
    POWER_3S("Power 3s", "W"),
    NP("Norm Power", "W"),
    IF_SCORE("Intensity", "IF"),
    TSS("Load", "TSS"),
    WBAL("W′bal", "%"),
    STRIDE("Stride", "m"),
    VAM("Climb VAM", "m/h"),
    ;

    companion object {
        val defaultCycling: List<MetricTileId> = listOf(
            HEART_RATE,
            CADENCE,
            ELAPSED,
            TARGET,
            DISTANCE,
            NP,
        )

        val defaultRunning: List<MetricTileId> = listOf(
            HEART_RATE,
            RUN_CADENCE,
            GAP,
            ELAPSED,
            DISTANCE,
            INCLINE,
        )

        fun encodeList(items: List<MetricTileId>): String = items.joinToString(",") { it.name }

        fun decodeList(raw: String?, fallback: List<MetricTileId>): List<MetricTileId> {
            if (raw.isNullOrBlank()) return fallback
            val parsed = raw.split(",").mapNotNull { token ->
                runCatching { valueOf(token.trim()) }.getOrNull()
            }.distinct()
            return if (parsed.isEmpty()) fallback else parsed
        }
    }
}
