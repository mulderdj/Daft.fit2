package fit.daft.app.files

import android.util.Xml
import fit.daft.app.data.GpsTrackPoint
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.data.decodeGpsTrack
import fit.daft.app.data.decodeIntCsv
import fit.daft.app.data.downsampleInts
import fit.daft.app.data.encodeBestWatts
import fit.daft.app.data.encodeGpsTrack
import fit.daft.app.domain.SessionStats
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.TelemetrySample
import fit.daft.app.domain.WorkoutStep
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Self-contained Kotlin codecs for Zwift Workout (.zwo), GPX 1.1 (.gpx),
 * and ANT+ binary FIT (.fit) ride files.
 */
object WorkoutAndRideCodecs {
    private const val FIT_EPOCH_UNIX_SEC = 631065600L // 1989-12-31T00:00:00Z
    private const val SEMICIRCLES_PER_DEGREE = 2147483648.0 / 180.0
    private const val MAX_FILE_BYTES = 25 * 1024 * 1024

    // -------------------------------------------------------------------------
    // ZWO (Zwift Workout XML)
    // -------------------------------------------------------------------------

    fun exportZwo(workout: StructuredWorkout): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("<workout_file>")
        appendLine("    <author>DAFT.fit</author>")
        appendLine("    <name>${escapeXml(workout.name)}</name>")
        appendLine("    <description>${escapeXml(workout.description)}</description>")
        appendLine("    <sportType>bike</sportType>")
        appendLine("    <tags><tag name=\"${escapeXml(workout.category)}\"/></tags>")
        appendLine("    <workout>")
        workout.steps.forEachIndexed { idx, step ->
            val dur = step.durationSec.coerceAtLeast(1)
            val cadAttr = step.targetCadence?.let { """ Cadence="$it"""" } ?: ""
            val tag = when {
                step.isAllOutSim -> """        <FreeRide Duration="$dur" FlatRoad="1"$cadAttr"""
                idx == 0 && step.powerEndFtp > step.powerStartFtp + 0.02 ->
                    """        <Warmup Duration="$dur" PowerLow="${"%.2f".format(step.powerStartFtp)}" PowerHigh="${"%.2f".format(step.powerEndFtp)}"$cadAttr"""
                idx == workout.steps.lastIndex && step.powerEndFtp < step.powerStartFtp - 0.02 ->
                    """        <Cooldown Duration="$dur" PowerLow="${"%.2f".format(step.powerStartFtp)}" PowerHigh="${"%.2f".format(step.powerEndFtp)}"$cadAttr"""
                kotlin.math.abs(step.powerEndFtp - step.powerStartFtp) > 0.02 ->
                    """        <Ramp Duration="$dur" PowerLow="${"%.2f".format(step.powerStartFtp)}" PowerHigh="${"%.2f".format(step.powerEndFtp)}"$cadAttr"""
                else ->
                    """        <SteadyState Duration="$dur" Power="${"%.2f".format(step.powerStartFtp)}"$cadAttr"""
            }
            if (!step.cue.isNullOrBlank()) {
                appendLine("$tag>")
                appendLine("""            <textevent timeoffset="0" message="${escapeXml(step.cue)}"/>""")
                val closeName = tag.trim().substringAfter('<').substringBefore(' ')
                appendLine("        </$closeName>")
            } else {
                appendLine("$tag/>")
            }
        }
        appendLine("    </workout>")
        appendLine("</workout_file>")
    }

    fun parseZwo(xml: String, fallbackName: String = "Imported Workout"): StructuredWorkout {
        require(xml.length <= MAX_FILE_BYTES) { "ZWO file exceeds size limit" }
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(StringReader(xml))
        }
        var name = fallbackName.removeSuffix(".zwo").removeSuffix(".ZWO").ifBlank { "Imported Workout" }
        var description = "Imported from ZWO"
        var category = "Endurance"
        val steps = mutableListOf<WorkoutStep>()
        var currentTag = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name.lowercase()
                    when (currentTag) {
                        "tag" -> {
                            parser.getAttributeValue(null, "name")?.takeIf { it.isNotBlank() }?.let { category = it }
                        }
                        "warmup", "cooldown", "ramp" -> {
                            val dur = parser.attrInt("Duration", 300).coerceIn(5, 14400)
                            val pLow = parser.attrDouble("PowerLow", 0.50).coerceIn(0.2, 2.5)
                            val pHigh = parser.attrDouble("PowerHigh", pLow).coerceIn(0.2, 2.5)
                            val cad = parser.attrIntOrNull("Cadence")
                            steps.add(WorkoutStep(dur, pLow, pHigh, cad))
                        }
                        "steadystate" -> {
                            val dur = parser.attrInt("Duration", 300).coerceIn(5, 14400)
                            val p = parser.attrDouble("Power", 0.70).coerceIn(0.2, 2.5)
                            val cad = parser.attrIntOrNull("Cadence")
                            steps.add(WorkoutStep(dur, p, p, cad))
                        }
                        "freeride" -> {
                            val dur = parser.attrInt("Duration", 300).coerceIn(5, 14400)
                            val cad = parser.attrIntOrNull("Cadence")
                            steps.add(WorkoutStep(dur, 0.75, 0.75, cad, isAllOutSim = true))
                        }
                        "intervalst" -> {
                            val reps = parser.attrInt("Repeat", 4).coerceIn(1, 50)
                            val onDur = parser.attrInt("OnDuration", 60).coerceIn(5, 3600)
                            val offDur = parser.attrInt("OffDuration", 60).coerceIn(5, 3600)
                            val onP = parser.attrDouble("OnPower", 1.05).coerceIn(0.2, 2.5)
                            val offP = parser.attrDouble("OffPower", 0.50).coerceIn(0.2, 2.5)
                            val onCad = parser.attrIntOrNull("Cadence")
                            val offCad = parser.attrIntOrNull("CadenceResting") ?: 85
                            repeat(reps) { idx ->
                                steps.add(WorkoutStep(onDur, onP, onP, onCad, cue = "Interval ${idx + 1} of $reps"))
                                steps.add(WorkoutStep(offDur, offP, offP, offCad, cue = "Recover"))
                            }
                        }
                        "textevent" -> {
                            val msg = parser.getAttributeValue(null, "message")
                            if (!msg.isNullOrBlank() && steps.isNotEmpty() && steps.last().cue == null) {
                                steps[steps.lastIndex] = steps.last().copy(cue = msg.take(120))
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text?.trim().orEmpty()
                    if (txt.isNotEmpty()) {
                        when (currentTag) {
                            "name" -> name = txt.take(80)
                            "description" -> description = txt.take(280)
                        }
                    }
                }
                XmlPullParser.END_TAG -> currentTag = ""
            }
            event = parser.next()
        }

        require(steps.isNotEmpty()) { "No workout intervals found in ZWO file" }
        return StructuredWorkout(
            id = "zwo-${UUID.randomUUID().toString().take(8)}",
            name = name,
            category = category,
            description = description,
            steps = steps,
            isCustom = true,
        )
    }

    // -------------------------------------------------------------------------
    // GPX 1.1
    // -------------------------------------------------------------------------

    fun exportGpx(ride: RideRecordEntity): String {
        val power = decodeIntCsv(ride.powerTraceCsv)
        val hr = decodeIntCsv(ride.hrTraceCsv)
        val gps = decodeGpsTrack(ride.gpsTrackJson)
        val startInstant = Instant.ofEpochMilli(ride.timestampMs)
        val isoFmt = DateTimeFormatter.ISO_INSTANT

        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine(
                """<gpx version="1.1" creator="DAFT.fit Android" xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">""",
            )
            appendLine("  <metadata>")
            appendLine("    <name>${escapeXml(ride.name)}</name>")
            appendLine("    <time>${isoFmt.format(startInstant)}</time>")
            appendLine("  </metadata>")
            appendLine("  <trk>")
            appendLine("    <name>${escapeXml(ride.name)}</name>")
            appendLine("    <type>cycling</type>")
            appendLine("    <trkseg>")
            if (gps.isNotEmpty()) {
                gps.forEachIndexed { idx, pt ->
                    val p = power.getOrElse((idx * power.size) / gps.size.coerceAtLeast(1)) { ride.avgPower }
                    val h = hr.getOrElse((idx * hr.size) / gps.size.coerceAtLeast(1)) { ride.avgHr }
                    val ts = isoFmt.format(startInstant.plusSeconds(pt.sec.toLong()))
                    appendLine("""      <trkpt lat="${"%.6f".format(pt.lat)}" lon="${"%.6f".format(pt.lon)}">""")
                    appendLine("        <ele>${"%.1f".format(pt.eleM)}</ele>")
                    appendLine("        <time>$ts</time>")
                    appendLine("        <extensions><power>$p</power><gpxtpx:TrackPointExtension><gpxtpx:hr>$h</gpxtpx:hr><gpxtpx:cad>${ride.avgCadence}</gpxtpx:cad></gpxtpx:TrackPointExtension></extensions>")
                    appendLine("      </trkpt>")
                }
            } else {
                val count = maxOf(power.size, 2)
                val stepSec = (ride.durationSec.toDouble() / count).coerceAtLeast(1.0)
                for (i in 0 until count) {
                    val sec = (i * stepSec).roundToInt()
                    val p = power.getOrElse(i) { ride.avgPower }
                    val h = hr.getOrElse(i) { ride.avgHr }
                    val ts = isoFmt.format(startInstant.plusSeconds(sec.toLong()))
                    appendLine("""      <trkpt lat="0.000000" lon="0.000000">""")
                    appendLine("        <time>$ts</time>")
                    appendLine("        <extensions><power>$p</power><gpxtpx:TrackPointExtension><gpxtpx:hr>$h</gpxtpx:hr><gpxtpx:cad>${ride.avgCadence}</gpxtpx:cad></gpxtpx:TrackPointExtension></extensions>")
                    appendLine("      </trkpt>")
                }
            }
            appendLine("    </trkseg>")
            appendLine("  </trk>")
            appendLine("</gpx>")
        }
    }

    fun parseGpx(
        xml: String,
        fallbackName: String,
        ftp: Int,
        weightKg: Double,
        wPrimeJ: Double,
    ): RideRecordEntity {
        require(xml.length <= MAX_FILE_BYTES) { "GPX file exceeds size limit" }
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(StringReader(xml))
        }

        var rideName = fallbackName.removeSuffix(".gpx").removeSuffix(".GPX").ifBlank { "Imported GPX Ride" }
        var inTrkPt = false
        var currentTag = ""

        var lat = 0.0
        var lon = 0.0
        var ele = 0.0
        var tsMs: Long? = null
        var watts = 0
        var hr = 0
        var cad = 0

        data class RawPt(val lat: Double, val lon: Double, val ele: Double, val tsMs: Long?, val watts: Int, val hr: Int, val cad: Int)
        val rawPoints = mutableListOf<RawPt>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    currentTag = tag
                    if (tag == "trkpt") {
                        inTrkPt = true
                        lat = parser.attrDouble("lat", 0.0)
                        lon = parser.attrDouble("lon", 0.0)
                        ele = 0.0
                        tsMs = null
                        watts = 0
                        hr = 0
                        cad = 0
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text?.trim().orEmpty()
                    if (txt.isNotEmpty()) {
                        if (!inTrkPt && currentTag == "name") {
                            rideName = txt.take(80)
                        } else if (inTrkPt) {
                            when (currentTag) {
                                "ele" -> ele = txt.toDoubleOrNull() ?: ele
                                "time" -> tsMs = runCatching { Instant.parse(txt).toEpochMilli() }.getOrNull()
                                "power", "watts" -> watts = txt.toDoubleOrNull()?.roundToInt()?.coerceIn(0, 2500) ?: watts
                                "hr" -> hr = txt.toIntOrNull()?.coerceIn(0, 240) ?: hr
                                "cad" -> cad = txt.toIntOrNull()?.coerceIn(0, 200) ?: cad
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (tag == "trkpt" && inTrkPt) {
                        rawPoints.add(RawPt(lat, lon, ele, tsMs, watts, hr, cad))
                        inTrkPt = false
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }

        require(rawPoints.size >= 2) { "GPX file contains fewer than 2 trackpoints" }

        val stats = SessionStats(ftp = ftp, weightKg = weightKg, wPrimeJ = wPrimeJ)
        val startMs = rawPoints.firstOrNull { it.tsMs != null }?.tsMs ?: System.currentTimeMillis()
        var totalDistM = 0.0
        var elevGain = 0.0
        val gpsTrack = mutableListOf<GpsTrackPoint>()

        var prev = rawPoints.first()
        var elapsedAcc = 0
        rawPoints.forEachIndexed { idx, pt ->
            val dtSec = if (idx == 0) 1 else {
                val rawDt = if (pt.tsMs != null && prev.tsMs != null) ((pt.tsMs - prev.tsMs) / 1000L).toInt() else 1
                rawDt.coerceIn(1, 30)
            }
            val segDistM = if (idx > 0 && (pt.lat != 0.0 || pt.lon != 0.0)) {
                haversineMeters(prev.lat, prev.lon, pt.lat, pt.lon)
            } else 0.0
            if (idx > 0 && pt.ele > prev.ele + 0.4) {
                elevGain += (pt.ele - prev.ele)
            }
            totalDistM += segDistM
            val speedMps = segDistM / dtSec.toDouble()
            repeat(dtSec) {
                stats.push(
                    TelemetrySample(
                        power = pt.watts,
                        heartRate = pt.hr,
                        cadence = pt.cad,
                        speedMps = speedMps,
                    ),
                )
            }
            elapsedAcc += dtSec
            if (pt.lat != 0.0 || pt.lon != 0.0) {
                gpsTrack.add(GpsTrackPoint(elapsedAcc, pt.lat, pt.lon, pt.ele))
            }
            prev = pt
        }

        return buildEntityFromStats(
            name = rideName,
            timestampMs = startMs,
            distanceKm = totalDistM / 1000.0,
            elevationGainM = elevGain.roundToInt(),
            gpsTrack = gpsTrack,
            stats = stats,
        )
    }

    // -------------------------------------------------------------------------
    // Binary FIT Codec (Export & Import)
    // -------------------------------------------------------------------------

    fun exportFit(ride: RideRecordEntity): ByteArray {
        val body = ByteArrayOutputStream()
        val startFitSec = ((ride.timestampMs / 1000L) - FIT_EPOCH_UNIX_SEC).coerceAtLeast(0L).toInt()
        val endFitSec = startFitSec + ride.durationSec.coerceAtLeast(1)

        // 1. Definition + Data: file_id (global 0, local 0)
        // fields: type(0, enum/1), manufacturer(1, uint16/2), product(2, uint16/2), time_created(4, uint32/4)
        body.write(0x40) // def local 0
        body.write(0x00); body.write(0x00) // reserved, little-endian
        body.writeU16LE(0) // global 0 = file_id
        body.write(4) // 4 fields
        body.writeFieldDef(0, 1, 0x00) // type
        body.writeFieldDef(1, 2, 0x84) // manufacturer
        body.writeFieldDef(2, 2, 0x84) // product
        body.writeFieldDef(4, 4, 0x86) // time_created

        body.write(0x00) // data local 0
        body.write(4) // 4 = activity
        body.writeU16LE(255) // development manufacturer
        body.writeU16LE(1)
        body.writeU32LE(startFitSec)

        // 2. Definition + Data: record (global 20, local 1)
        // fields: timestamp(253, u32), lat(0, s32), lon(1, s32), hr(3, u8), cad(4, u8), dist(5, u32 cm), power(7, u16)
        body.write(0x41) // def local 1
        body.write(0x00); body.write(0x00)
        body.writeU16LE(20) // global 20 = record
        body.write(7)
        body.writeFieldDef(253, 4, 0x86)
        body.writeFieldDef(0, 4, 0x85)
        body.writeFieldDef(1, 4, 0x85)
        body.writeFieldDef(3, 1, 0x02)
        body.writeFieldDef(4, 1, 0x02)
        body.writeFieldDef(5, 4, 0x86)
        body.writeFieldDef(7, 2, 0x84)

        val power = decodeIntCsv(ride.powerTraceCsv)
        val hr = decodeIntCsv(ride.hrTraceCsv)
        val gps = decodeGpsTrack(ride.gpsTrackJson)
        val count = maxOf(power.size, gps.size, 2)
        val dt = (ride.durationSec.toDouble() / count).coerceAtLeast(1.0)
        val distTotalCm = (ride.distanceKm * 100_000.0).coerceAtLeast(0.0)

        for (i in 0 until count) {
            val sec = (i * dt).roundToInt()
            val p = power.getOrElse((i * power.size) / count) { ride.avgPower }.coerceIn(0, 65534)
            val h = hr.getOrElse((i * hr.size) / count) { ride.avgHr }.coerceIn(0, 254)
            val g = gps.getOrNull((i * gps.size) / count)
            val latSemi = if (g != null && (g.lat != 0.0 || g.lon != 0.0)) (g.lat * SEMICIRCLES_PER_DEGREE).roundToInt() else 0x7FFFFFFF
            val lonSemi = if (g != null && (g.lat != 0.0 || g.lon != 0.0)) (g.lon * SEMICIRCLES_PER_DEGREE).roundToInt() else 0x7FFFFFFF
            val distCm = ((i.toDouble() / (count - 1).coerceAtLeast(1)) * distTotalCm).roundToInt()

            body.write(0x01) // data local 1
            body.writeU32LE(startFitSec + sec)
            body.writeU32LE(latSemi)
            body.writeU32LE(lonSemi)
            body.write(if (h > 0) h else 0xFF)
            body.write(if (ride.avgCadence > 0) ride.avgCadence.coerceIn(0, 254) else 0xFF)
            body.writeU32LE(distCm)
            body.writeU16LE(p)
        }

        // 3. Definition + Data: session (global 18, local 2)
        body.write(0x42)
        body.write(0x00); body.write(0x00)
        body.writeU16LE(18) // global 18 = session
        body.write(12)
        body.writeFieldDef(253, 4, 0x86) // timestamp
        body.writeFieldDef(2, 4, 0x86) // start_time
        body.writeFieldDef(5, 1, 0x00) // sport (2 = cycling)
        body.writeFieldDef(7, 4, 0x86) // total_elapsed_time (ms)
        body.writeFieldDef(8, 4, 0x86) // total_timer_time (ms)
        body.writeFieldDef(9, 4, 0x86) // total_distance (cm)
        body.writeFieldDef(16, 1, 0x02) // avg_hr
        body.writeFieldDef(17, 1, 0x02) // max_hr
        body.writeFieldDef(20, 2, 0x84) // avg_power
        body.writeFieldDef(21, 2, 0x84) // max_power
        body.writeFieldDef(34, 2, 0x84) // normalized_power
        body.writeFieldDef(35, 2, 0x84) // training_stress_score (*10)

        body.write(0x02)
        body.writeU32LE(endFitSec)
        body.writeU32LE(startFitSec)
        body.write(2) // cycling
        body.writeU32LE(ride.durationSec * 1000)
        body.writeU32LE(ride.durationSec * 1000)
        body.writeU32LE(distTotalCm.roundToInt())
        body.write(if (ride.avgHr > 0) ride.avgHr.coerceIn(0, 254) else 0xFF)
        body.write(if (ride.maxHr > 0) ride.maxHr.coerceIn(0, 254) else 0xFF)
        body.writeU16LE(ride.avgPower.coerceIn(0, 65534))
        body.writeU16LE(ride.maxPower.coerceIn(0, 65534))
        body.writeU16LE(ride.normalizedPower.coerceIn(0, 65534))
        body.writeU16LE((ride.tss * 10.0).roundToInt().coerceIn(0, 65534))

        // 4. Definition + Data: activity (global 34, local 3)
        body.write(0x43)
        body.write(0x00); body.write(0x00)
        body.writeU16LE(34)
        body.write(4)
        body.writeFieldDef(253, 4, 0x86) // timestamp
        body.writeFieldDef(0, 4, 0x86) // total_timer_time
        body.writeFieldDef(1, 2, 0x84) // num_sessions
        body.writeFieldDef(2, 1, 0x00) // type (0 = manual)

        body.write(0x03)
        body.writeU32LE(endFitSec)
        body.writeU32LE(ride.durationSec * 1000)
        body.writeU16LE(1)
        body.write(0)

        val dataBytes = body.toByteArray()
        val header = ByteArrayOutputStream().apply {
            write(14) // header size
            write(0x20) // protocol 2.0
            writeU16LE(2140) // profile 21.40
            writeU32LE(dataBytes.size)
            write(".FIT".toByteArray(Charsets.US_ASCII))
        }
        val headerNoCrc = header.toByteArray()
        val headerCrc = fitCrc16(headerNoCrc)
        header.writeU16LE(headerCrc)

        val fullWithoutTrailingCrc = header.toByteArray() + dataBytes
        val fileCrc = fitCrc16(fullWithoutTrailingCrc)
        return fullWithoutTrailingCrc + byteArrayOf((fileCrc and 0xFF).toByte(), ((fileCrc ushr 8) and 0xFF).toByte())
    }

    fun parseFit(
        bytes: ByteArray,
        fallbackName: String,
        ftp: Int,
        weightKg: Double,
        wPrimeJ: Double,
    ): RideRecordEntity {
        require(bytes.size in 16..MAX_FILE_BYTES) { "Invalid FIT file size" }
        val headerSize = bytes[0].toInt() and 0xFF
        require(headerSize >= 12 && bytes.size >= headerSize + 2) { "Truncated FIT header" }
        val sig = String(bytes, 8, 4, Charsets.US_ASCII)
        require(sig == ".FIT") { "Not a valid .FIT file (missing .FIT signature)" }

        val dataSize = readU32LE(bytes, 4).toInt()
        val dataEnd = minOf(headerSize + dataSize, bytes.size - 2)

        data class FieldDef(val num: Int, val size: Int, val baseType: Int)
        data class MesgDef(val globalNum: Int, val bigEndian: Boolean, val fields: List<FieldDef>, val devBytes: Int)

        val defs = arrayOfNulls<MesgDef>(16)
        var pos = headerSize

        val stats = SessionStats(ftp = ftp, weightKg = weightKg, wPrimeJ = wPrimeJ)
        val gpsTrack = mutableListOf<GpsTrackPoint>()
        var firstTimestampUnixMs: Long? = null
        var lastTimestampSec: Long? = null
        var maxDistM = 0.0
        var lastEleM: Double? = null
        var elevGain = 0.0
        var recordCount = 0

        while (pos < dataEnd) {
            val header = bytes[pos++].toInt() and 0xFF
            val isCompressed = (header and 0x80) != 0
            val isDefinition = !isCompressed && (header and 0x40) != 0
            val hasDevData = !isCompressed && (header and 0x20) != 0
            val localNum = if (isCompressed) (header ushr 5) and 0x03 else header and 0x0F

            if (isDefinition) {
                if (pos + 5 > dataEnd) break
                pos++ // reserved
                val arch = bytes[pos++].toInt() and 0xFF
                val bigEndian = arch == 1
                val globalNum = if (bigEndian) readU16BE(bytes, pos) else readU16LE(bytes, pos)
                pos += 2
                val numFields = bytes[pos++].toInt() and 0xFF
                val fields = ArrayList<FieldDef>(numFields)
                for (i in 0 until numFields) {
                    if (pos + 3 > dataEnd) break
                    val fNum = bytes[pos++].toInt() and 0xFF
                    val fSize = bytes[pos++].toInt() and 0xFF
                    val fType = bytes[pos++].toInt() and 0xFF
                    fields.add(FieldDef(fNum, fSize, fType))
                }
                var devBytes = 0
                if (hasDevData && pos < dataEnd) {
                    val numDev = bytes[pos++].toInt() and 0xFF
                    for (i in 0 until numDev) {
                        if (pos + 3 > dataEnd) break
                        pos++ // field_num
                        devBytes += bytes[pos++].toInt() and 0xFF
                        pos++ // dev_data_idx
                    }
                }
                defs[localNum] = MesgDef(globalNum, bigEndian, fields, devBytes)
            } else {
                val def = defs[localNum] ?: break
                var tsSec: Long? = null
                var latSemi: Int? = null
                var lonSemi: Int? = null
                var power = 0
                var hr = 0
                var cad = 0
                var speedMps = 0.0
                var eleM: Double? = null

                for (f in def.fields) {
                    if (pos + f.size > dataEnd) {
                        pos = dataEnd
                        break
                    }
                    if (def.globalNum == 20) { // Record
                        when (f.num) {
                            253 -> if (f.size == 4) {
                                val v = readU32(bytes, pos, def.bigEndian)
                                if (v != 0xFFFFFFFFL) tsSec = v + FIT_EPOCH_UNIX_SEC
                            }
                            0 -> if (f.size == 4) {
                                val v = readS32(bytes, pos, def.bigEndian)
                                if (v != 0x7FFFFFFF) latSemi = v
                            }
                            1 -> if (f.size == 4) {
                                val v = readS32(bytes, pos, def.bigEndian)
                                if (v != 0x7FFFFFFF) lonSemi = v
                            }
                            2 -> if (f.size == 2) {
                                val v = readU16(bytes, pos, def.bigEndian)
                                if (v != 0xFFFF) eleM = (v / 5.0) - 500.0
                            }
                            3 -> if (f.size == 1) {
                                val v = bytes[pos].toInt() and 0xFF
                                if (v != 0xFF) hr = v
                            }
                            4 -> if (f.size == 1) {
                                val v = bytes[pos].toInt() and 0xFF
                                if (v != 0xFF) cad = v
                            }
                            5 -> if (f.size == 4) {
                                val v = readU32(bytes, pos, def.bigEndian)
                                if (v != 0xFFFFFFFFL) maxDistM = maxOf(maxDistM, v / 100.0)
                            }
                            6 -> if (f.size == 2) {
                                val v = readU16(bytes, pos, def.bigEndian)
                                if (v != 0xFFFF) speedMps = v / 1000.0
                            }
                            7 -> if (f.size == 2) {
                                val v = readU16(bytes, pos, def.bigEndian)
                                if (v != 0xFFFF) power = v.coerceIn(0, 2500)
                            }
                        }
                    }
                    pos += f.size
                }
                pos += def.devBytes

                if (def.globalNum == 20) {
                    if (tsSec != null && firstTimestampUnixMs == null) {
                        firstTimestampUnixMs = tsSec * 1000L
                    }
                    val dtSec = if (tsSec != null && lastTimestampSec != null) {
                        (tsSec - lastTimestampSec).toInt().coerceIn(1, 15)
                    } else 1
                    if (tsSec != null) lastTimestampSec = tsSec

                    if (eleM != null) {
                        val prevEle = lastEleM
                        if (prevEle != null && eleM > prevEle + 0.4) {
                            elevGain += (eleM - prevEle)
                        }
                        lastEleM = eleM
                    }

                    repeat(dtSec) {
                        stats.push(
                            TelemetrySample(
                                power = power,
                                heartRate = hr,
                                cadence = cad,
                                speedMps = speedMps,
                            ),
                        )
                    }
                    recordCount += dtSec

                    if (latSemi != null && lonSemi != null) {
                        gpsTrack.add(
                            GpsTrackPoint(
                                sec = recordCount,
                                lat = latSemi / SEMICIRCLES_PER_DEGREE,
                                lon = lonSemi / SEMICIRCLES_PER_DEGREE,
                                eleM = eleM ?: 0.0,
                            ),
                        )
                    }
                }
            }
        }

        require(recordCount >= 2) { "No cycling records found in FIT file" }
        val cleanName = fallbackName.removeSuffix(".fit").removeSuffix(".FIT").ifBlank { "Imported FIT Ride" }
        return buildEntityFromStats(
            name = cleanName,
            timestampMs = firstTimestampUnixMs ?: System.currentTimeMillis(),
            distanceKm = maxDistM / 1000.0,
            elevationGainM = elevGain.roundToInt(),
            gpsTrack = gpsTrack,
            stats = stats,
        )
    }

    private fun buildEntityFromStats(
        name: String,
        timestampMs: Long,
        distanceKm: Double,
        elevationGainM: Int,
        gpsTrack: List<GpsTrackPoint>,
        stats: SessionStats,
    ): RideRecordEntity {
        val sum = stats.summary(0)
        val dayIso = Instant.ofEpochMilli(timestampMs)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()

        return RideRecordEntity(
            name = name,
            dayIso = dayIso,
            timestampMs = timestampMs,
            durationSec = sum.seconds,
            distanceKm = (distanceKm * 100.0).roundToInt() / 100.0,
            avgPower = sum.avgPower.roundToInt(),
            maxPower = sum.maxPower,
            normalizedPower = sum.normalizedPower.roundToInt(),
            intensityFactor = (sum.intensityFactor * 100.0).roundToInt() / 100.0,
            tss = (sum.tss * 10.0).roundToInt() / 10.0,
            workKj = (sum.workKj * 10.0).roundToInt() / 10.0,
            avgHr = sum.avgHr.roundToInt(),
            maxHr = sum.maxHr,
            avgCadence = sum.avgCadence.roundToInt(),
            xPower = sum.xPower.roundToInt(),
            bikeScore = (sum.bikeScore * 10.0).roundToInt() / 10.0,
            matchesBurned = sum.matchesBurned,
            minWBalPct = ((sum.wBalMinJ / sum.wPrimeJ) * 100.0).roundToInt().coerceIn(0, 100),
            zoneSecondsCsv = sum.zones.joinToString(",") { it.seconds.toString() },
            bestWattsJson = encodeBestWatts(stats.bestWattsMap()),
            powerTraceCsv = downsampleInts(stats.recentPowerSeries),
            hrTraceCsv = downsampleInts(stats.recentHrSeries),
            wBalTraceCsv = downsampleInts(
                stats.recentWBalSeries.map { ((it / stats.wPrimeJ) * 100.0).roundToInt().coerceIn(0, 100) },
            ),
            gpsTrackJson = encodeGpsTrack(gpsTrack),
            elevationGainM = elevationGainM,
        )
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun XmlPullParser.attrInt(name: String, default: Int): Int =
        getAttributeValue(null, name)?.toDoubleOrNull()?.roundToInt() ?: default

    private fun XmlPullParser.attrIntOrNull(name: String): Int? =
        getAttributeValue(null, name)?.toDoubleOrNull()?.roundToInt()

    private fun XmlPullParser.attrDouble(name: String, default: Double): Double =
        getAttributeValue(null, name)?.toDoubleOrNull() ?: default

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = (lat2 - lat1) * PI / 180.0
        val dLon = (lon2 - lon1) * PI / 180.0
        val a = sin(dLat / 2).pow(2) + cos(lat1 * PI / 180.0) * cos(lat2 * PI / 180.0) * sin(dLon / 2).pow(2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun ByteArrayOutputStream.writeU16LE(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeU32LE(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeFieldDef(num: Int, size: Int, baseType: Int) {
        write(num and 0xFF)
        write(size and 0xFF)
        write(baseType and 0xFF)
    }

    private fun readU16LE(b: ByteArray, o: Int): Int = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun readU16BE(b: ByteArray, o: Int): Int = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
    private fun readU16(b: ByteArray, o: Int, be: Boolean): Int = if (be) readU16BE(b, o) else readU16LE(b, o)

    private fun readU32LE(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFF) or
            ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or
            ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun readU32BE(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFF) shl 24) or
            ((b[o + 1].toLong() and 0xFF) shl 16) or
            ((b[o + 2].toLong() and 0xFF) shl 8) or
            (b[o + 3].toLong() and 0xFF)

    private fun readU32(b: ByteArray, o: Int, be: Boolean): Long = if (be) readU32BE(b, o) else readU32LE(b, o)
    private fun readS32(b: ByteArray, o: Int, be: Boolean): Int = readU32(b, o, be).toInt()

    private fun fitCrc16(data: ByteArray): Int {
        val table = intArrayOf(
            0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
            0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400,
        )
        var crc = 0
        for (byte in data) {
            val b = byte.toInt() and 0xFF
            var tmp = table[crc and 0x0F]
            crc = (crc ushr 4) and 0x0FFF
            crc = crc xor tmp xor table[b and 0x0F]
            tmp = table[crc and 0x0F]
            crc = (crc ushr 4) and 0x0FFF
            crc = crc xor tmp xor table[(b ushr 4) and 0x0F]
        }
        return crc and 0xFFFF
    }
}
