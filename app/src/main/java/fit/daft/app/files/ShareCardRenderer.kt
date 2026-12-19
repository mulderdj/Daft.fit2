package fit.daft.app.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.domain.RunningMetricsEngine
import fit.daft.app.domain.SportType
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Renders a crisp 1080×1350 dark utilitarian DAFT.fit summary card PNG
 * to the app's private cache directory and returns a FileProvider content:// URI
 * suitable for native Android ShareSheet distribution with zero storage permissions.
 */
object ShareCardRenderer {
    private const val WIDTH = 1080
    private const val HEIGHT = 1350

    fun renderToShareUri(
        context: Context,
        ride: RideRecordEntity,
        gearName: String? = null,
    ): Uri {
        val bitmap = renderBitmap(ride, gearName)
        val dir = File(context.cacheDir, "share_cards").apply { mkdirs() }
        // Clean stale cards (>15 files) so cache stays tidy
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(15)?.forEach { it.delete() }
        val outFile = File(dir, "daft_card_${ride.id}_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 96, stream)
        }
        bitmap.recycle()
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile,
        )
    }

    private fun renderBitmap(ride: RideRecordEntity, gearName: String?): Bitmap {
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val sport = runCatching { SportType.valueOf(ride.sportType) }.getOrDefault(SportType.CYCLING)
        val isRun = sport.isRunning

        // Background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                intArrayOf(Color.parseColor("#0D0F14"), Color.parseColor("#141922"), Color.parseColor("#0B0D12")),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        // Subtle outer border frame
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#2A3242")
        }
        canvas.drawRoundRect(RectF(36f, 36f, WIDTH - 36f, HEIGHT - 36f), 40f, 40f, framePaint)

        val accentColor = if (isRun) Color.parseColor("#2EE6A6") else Color.parseColor("#FF7A1A")
        val textPrimary = Color.parseColor("#F5F7FA")
        val textSecondary = Color.parseColor("#9BA7B8")
        val cardFill = Color.parseColor("#171C26")

        // Top badge + brand
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        canvas.drawRoundRect(RectF(76f, 80f, 320f, 134f), 27f, 27f, badgePaint)
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B0D12")
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        canvas.drawText(sport.label.uppercase(Locale.US), 104f, 117f, badgeTextPaint)

        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 30f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(ride.dayIso, WIDTH - 76f, 118f, datePaint)

        // Ride title
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 56f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val titleText = ride.name.take(26)
        canvas.drawText(titleText, 76f, 224f, titlePaint)

        // Hero block
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardFill }
        canvas.drawRoundRect(RectF(76f, 268f, WIDTH - 76f, 520f), 32f, 32f, cardPaint)
        canvas.drawRoundRect(RectF(76f, 268f, WIDTH - 76f, 520f), 32f, 32f, framePaint)

        val heroLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.1f
        }
        val heroValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 116f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val heroSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 32f
            typeface = Typeface.MONOSPACE
        }

        if (isRun) {
            canvas.drawText("AVERAGE PACE", 116f, 326f, heroLabelPaint)
            val paceStr = RunningMetricsEngine.formatPace(ride.avgPaceSecPerKm)
            canvas.drawText("$paceStr /km", 112f, 444f, heroValuePaint)
            val gapStr = RunningMetricsEngine.formatPace(ride.gapSecPerKm)
            canvas.drawText(
                "GAP $gapStr /km  •  ${String.format(Locale.US, "%.2f", ride.distanceKm)} km  •  ${ride.tss.toInt()} rTSS",
                116f,
                492f,
                heroSubPaint,
            )
        } else {
            canvas.drawText("NORMALIZED POWER", 116f, 326f, heroLabelPaint)
            canvas.drawText("${ride.normalizedPower} W", 112f, 444f, heroValuePaint)
            canvas.drawText(
                "AVG ${ride.avgPower} W  •  IF ${String.format(Locale.US, "%.2f", ride.intensityFactor)}  •  ${ride.tss.toInt()} TSS",
                116f,
                492f,
                heroSubPaint,
            )
        }

        // 2x2 Metric Grid
        val metrics = if (isRun) {
            listOf(
                Triple("DURATION", formatDuration(ride.durationSec), "h:m:s"),
                Triple("HEART RATE", if (ride.avgHr > 0) "${ride.avgHr}" else "—", "avg bpm"),
                Triple("RUN CADENCE", if (ride.avgCadence > 0) "${ride.avgCadence}" else "—", "spm"),
                Triple("ELEVATION", "${ride.elevationGainM} m", String.format(Locale.US, "%.1f%% avg grade", ride.inclineAvgPct)),
            )
        } else {
            listOf(
                Triple("DURATION", formatDuration(ride.durationSec), "moving"),
                Triple("DISTANCE", String.format(Locale.US, "%.1f km", ride.distanceKm), "${ride.elevationGainM} m elev"),
                Triple("HEART RATE", if (ride.avgHr > 0) "${ride.avgHr} bpm" else "—", "max ${ride.maxHr}"),
                Triple("WORK & MATCHES", "${ride.workKj.toInt()} kJ", "${ride.matchesBurned} matches"),
            )
        }

        val gridTop = 556f
        val cellW = (WIDTH - 152f - 28f) / 2f
        val cellH = 160f
        val labelP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 54f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 24f
            typeface = Typeface.MONOSPACE
        }

        metrics.forEachIndexed { idx, (lbl, value, sub) ->
            val col = idx % 2
            val row = idx / 2
            val left = 76f + col * (cellW + 28f)
            val top = gridTop + row * (cellH + 24f)
            val rect = RectF(left, top, left + cellW, top + cellH)
            canvas.drawRoundRect(rect, 24f, 24f, cardPaint)
            canvas.drawRoundRect(rect, 24f, 24f, framePaint)
            canvas.drawText(lbl, left + 28f, top + 46f, labelP)
            canvas.drawText(value, left + 28f, top + 108f, valP)
            canvas.drawText(sub, left + 28f, top + 142f, subP)
        }

        // Sparkline trace box
        val chartRect = RectF(76f, 924f, WIDTH - 76f, 1136f)
        canvas.drawRoundRect(chartRect, 24f, 24f, cardPaint)
        canvas.drawRoundRect(chartRect, 24f, 24f, framePaint)
        canvas.drawText(
            if (isRun) "EFFORT & HEART RATE TRACE" else "POWER & HEART RATE TRACE",
            104f,
            966f,
            labelP,
        )
        drawSparkline(
            canvas = canvas,
            rect = RectF(104f, 984f, WIDTH - 104f, 1114f),
            values = parseCsv(ride.powerTraceCsv),
            strokeColor = accentColor,
        )
        drawSparkline(
            canvas = canvas,
            rect = RectF(104f, 984f, WIDTH - 104f, 1114f),
            values = parseCsv(ride.hrTraceCsv),
            strokeColor = Color.parseColor("#FF4D6D"),
            strokeW = 3.5f,
        )

        // 7-Zone distribution bar
        drawZoneBar(canvas, RectF(76f, 1164f, WIDTH - 76f, 1200f), parseCsv(ride.zoneSecondsCsv))

        // Footer (gear + branding)
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 26f
            typeface = Typeface.MONOSPACE
        }
        val leftFooter = if (!gearName.isNullOrBlank()) "GEAR: $gearName" else "OFFLINE-FIRST TRAINING TELEMETRY"
        canvas.drawText(leftFooter.take(36), 76f, 1272f, footerPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 36f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("DAFT.fit", WIDTH - 76f, 1274f, brandPaint)

        return bmp
    }

    private fun drawSparkline(
        canvas: Canvas,
        rect: RectF,
        values: List<Int>,
        strokeColor: Int,
        strokeW: Float = 5f,
    ) {
        if (values.size < 2) return
        val maxV = (values.maxOrNull() ?: 1).coerceAtLeast(1).toFloat()
        val path = Path()
        values.forEachIndexed { idx, v ->
            val x = rect.left + (idx.toFloat() / (values.size - 1)) * rect.width()
            val y = rect.bottom - (v.toFloat() / maxV).coerceIn(0f, 1f) * rect.height()
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, paint)
    }

    private fun drawZoneBar(canvas: Canvas, rect: RectF, zones: List<Int>) {
        val total = zones.sum().coerceAtLeast(1).toFloat()
        val colors = listOf(
            Color.parseColor("#6B7280"),
            Color.parseColor("#3B82F6"),
            Color.parseColor("#10B981"),
            Color.parseColor("#F59E0B"),
            Color.parseColor("#F97316"),
            Color.parseColor("#EF4444"),
            Color.parseColor("#A855F7"),
        )
        var x = rect.left
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        zones.take(7).forEachIndexed { idx, secs ->
            val w = (secs / total) * rect.width()
            if (w > 1f) {
                paint.color = colors.getOrElse(idx) { Color.GRAY }
                canvas.drawRect(x, rect.top, x + w, rect.bottom, paint)
                x += w
            }
        }
    }

    private fun parseCsv(csv: String): List<Int> =
        csv.split(",").mapNotNull { it.trim().toIntOrNull() }

    private fun formatDuration(sec: Int): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }
}
