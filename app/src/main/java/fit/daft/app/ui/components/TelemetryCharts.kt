package fit.daft.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fit.daft.app.domain.PmcPoint
import fit.daft.app.domain.PowerCurvePoint
import fit.daft.app.domain.PowerZone
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.ZoneAllocation
import fit.daft.app.domain.powerZoneFor
import fit.daft.app.ui.theme.LocalDaftColors
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

fun formatDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%02d:%02d".format(m, r)
}

fun formatMinutesShort(seconds: Int): String {
    val mins = (seconds / 60.0).roundToInt()
    return if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
}

@Composable
fun DaftCard(
    modifier: Modifier = Modifier,
    accentBarColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalDaftColors.current
    val shape = RoundedCornerShape(4.dp)
    val border = flatShadeBorder()
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.flatShadeShadow(cornerRadius = 4.dp, offsetDp = 3.dp),
            shape = shape,
            color = colors.surface,
            border = border,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (accentBarColor != null) {
                    Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(accentBarColor))
                }
                Column(modifier = Modifier.padding(14.dp), content = content)
            }
        }
    } else {
        Surface(
            modifier = modifier.flatShadeShadow(cornerRadius = 4.dp, offsetDp = 3.dp),
            shape = shape,
            color = colors.surface,
            border = border,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (accentBarColor != null) {
                    Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(accentBarColor))
                }
                Column(modifier = Modifier.padding(14.dp), content = content)
            }
        }
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    unit: String = "",
    valueColor: Color? = null,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    Surface(
        modifier = modifier.flatShadeShadow(cornerRadius = 2.dp, offsetDp = 2.dp),
        shape = RoundedCornerShape(2.dp),
        color = colors.surface,
        border = flatShadeBorder(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.displaySmall,
                    color = valueColor ?: colors.ink,
                    maxLines = 1,
                )
                if (unit.isNotEmpty()) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun WorkoutProfileCanvas(
    workout: StructuredWorkout,
    ftp: Int,
    elapsedSec: Int = 0,
    modifier: Modifier = Modifier.fillMaxWidth().height(64.dp),
) {
    val colors = LocalDaftColors.current
    val totalSec = workout.totalDurationSec.coerceAtLeast(1)
    val maxFtpFrac = workout.steps.maxOfOrNull { max(it.powerStartFtp, it.powerEndFtp) }?.coerceAtLeast(1.15) ?: 1.25

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed),
    ) {
        val w = size.width
        val h = size.height
        val ftpY = h - (1.0f / maxFtpFrac.toFloat()) * (h * 0.88f)

        // Subtle FTP reference dashed line
        drawLine(
            color = colors.chartGrid,
            start = Offset(0f, ftpY),
            end = Offset(w, ftpY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        var cursorSec = 0f
        for (step in workout.steps) {
            val x0 = (cursorSec / totalSec) * w
            val x1 = ((cursorSec + step.durationSec) / totalSec) * w
            val avgPower = (((step.powerStartFtp + step.powerEndFtp) / 2.0) * ftp).roundToInt()
            val zoneColor = colors.zoneColor(powerZoneFor(avgPower, ftp))

            val y0 = h - (step.powerStartFtp.toFloat() / maxFtpFrac.toFloat()) * (h * 0.88f)
            val y1 = h - (step.powerEndFtp.toFloat() / maxFtpFrac.toFloat()) * (h * 0.88f)
            val gap = (x1 - x0 > 3f).let { if (it) 1f else 0f }

            val path = Path().apply {
                moveTo(x0, h)
                lineTo(x0, y0)
                lineTo((x1 - gap).coerceAtLeast(x0), y1)
                lineTo((x1 - gap).coerceAtLeast(x0), h)
                close()
            }
            val done = elapsedSec > 0 && (cursorSec + step.durationSec) <= elapsedSec
            drawPath(path, color = if (done) zoneColor.copy(alpha = 0.45f) else zoneColor.copy(alpha = 0.9f))
            cursorSec += step.durationSec
        }

        if (elapsedSec > 0) {
            val px = ((elapsedSec.toFloat() / totalSec).coerceIn(0f, 1f)) * w
            drawLine(
                color = colors.ink,
                start = Offset(px, 0f),
                end = Offset(px, h),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}

@Composable
fun LiveRideTelemetryCanvas(
    powerSeries: List<Int>,
    hrSeries: List<Int>,
    targetSeries: List<Int>,
    wBalSeries: List<Int>,
    ftp: Int,
    showHr: Boolean = true,
    showWBal: Boolean = true,
    modifier: Modifier = Modifier.fillMaxWidth().height(150.dp),
) {
    val colors = LocalDaftColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed),
    ) {
        if (powerSeries.size < 2) {
            Text(
                text = "START RIDING TO PLOT LIVE POWER, HR & W′BAL",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize().padding(vertical = 8.dp, horizontal = 4.dp)) {
                val w = size.width
                val h = size.height
                val maxP = max(ftp * 1.45, (powerSeries.maxOrNull() ?: ftp).toDouble() * 1.1).toFloat()
                val n = powerSeries.size
                val dx = w / (n - 1).coerceAtLeast(1)

                // FTP reference line
                val ftpY = h - (ftp.toFloat() / maxP) * h
                drawLine(
                    color = colors.line,
                    start = Offset(0f, ftpY),
                    end = Offset(w, ftpY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                )

                // Target line
                if (targetSeries.size == n && targetSeries.any { it > 0 }) {
                    val tPath = Path()
                    var started = false
                    targetSeries.forEachIndexed { idx, tgt ->
                        if (tgt > 0) {
                            val x = idx * dx
                            val y = h - (tgt.toFloat() / maxP).coerceIn(0f, 1f) * h
                            if (!started) {
                                tPath.moveTo(x, y)
                                started = true
                            } else {
                                tPath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = tPath,
                            color = colors.muted.copy(alpha = 0.7f),
                            style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))),
                        )
                    }
                }

                // Power segments colored by zone
                for (i in 1 until n) {
                    val p0 = powerSeries[i - 1]
                    val p1 = powerSeries[i]
                    val x0 = (i - 1) * dx
                    val x1 = i * dx
                    val y0 = h - (p0.toFloat() / maxP).coerceIn(0f, 1f) * h
                    val y1 = h - (p1.toFloat() / maxP).coerceIn(0f, 1f) * h
                    val zoneColor = colors.zoneColor(powerZoneFor(p1, ftp))
                    drawLine(
                        color = zoneColor,
                        start = Offset(x0, y0),
                        end = Offset(x1, y1),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }

                // HR line (50..200 bpm normalized)
                if (showHr && hrSeries.size == n && hrSeries.any { it > 0 }) {
                    val hrPath = Path()
                    var started = false
                    hrSeries.forEachIndexed { idx, hr ->
                        if (hr > 0) {
                            val x = idx * dx
                            val norm = ((hr - 50f) / 150f).coerceIn(0f, 1f)
                            val y = h - norm * h
                            if (!started) {
                                hrPath.moveTo(x, y)
                                started = true
                            } else {
                                hrPath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = hrPath,
                            color = colors.hr,
                            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }

                // W'bal line (0..100%)
                if (showWBal && wBalSeries.size == n) {
                    val wbPath = Path()
                    wBalSeries.forEachIndexed { idx, pct ->
                        val x = idx * dx
                        val y = h - (pct.coerceIn(0, 100) / 100f) * h
                        if (idx == 0) wbPath.moveTo(x, y) else wbPath.lineTo(x, y)
                    }
                    drawPath(
                        path = wbPath,
                        color = colors.wbal.copy(alpha = 0.85f),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
        }
    }
}

@Composable
fun ZoneDistributionBar(
    zones: List<ZoneAllocation>,
    height: Dp = 10.dp,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val colors = LocalDaftColors.current
    Canvas(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed),
    ) {
        val nonZero = zones.filter { it.seconds > 0 }
        val total = nonZero.sumOf { it.seconds }
        if (total <= 0) return@Canvas
        val gapPx = 2.dp.toPx()
        val totalGaps = (nonZero.size - 1).coerceAtLeast(0) * gapPx
        val usableW = (size.width - totalGaps).coerceAtLeast(1f)
        var x = 0f
        nonZero.forEachIndexed { idx, z ->
            val segW = ((z.seconds.toFloat() / total.toFloat()) * usableW).coerceAtLeast(2f)
            drawRect(
                color = colors.zoneColor(z.zone),
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
            )
            x += segW + if (idx < nonZero.lastIndex) gapPx else 0f
        }
    }
}

@Composable
fun PmcChartCanvas(
    points: List<PmcPoint>,
    modifier: Modifier = Modifier.fillMaxWidth().height(175.dp),
) {
    val colors = LocalDaftColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed),
    ) {
        if (points.size < 2) {
            Text(
                text = "COMPLETE RIDES TO BUILD FITNESS (CTL / ATL / TSB)",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                val w = size.width
                val h = size.height
                val minVal = (points.minOf { minOf(it.tsb, 0.0) } - 10.0).coerceAtMost(-20.0)
                val maxVal = (points.maxOf { maxOf(it.ctl, it.atl, it.tsb, 20.0) } + 10.0).coerceAtLeast(40.0)
                val span = (maxVal - minVal).coerceAtLeast(1.0)
                val dx = w / (points.size - 1).coerceAtLeast(1)

                fun yFor(v: Double): Float = h - (((v - minVal) / span).toFloat() * h)

                // Zero TSB line
                val zeroY = yFor(0.0)
                drawLine(
                    color = colors.line,
                    start = Offset(0f, zeroY),
                    end = Offset(w, zeroY),
                    strokeWidth = 1.dp.toPx(),
                )

                // Today divider
                val todayIdx = points.indexOfLast { !it.isForecast }
                if (todayIdx in 1 until points.size - 1) {
                    val tx = todayIdx * dx
                    drawLine(
                        color = colors.muted.copy(alpha = 0.5f),
                        start = Offset(tx, 0f),
                        end = Offset(tx, h),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
                    )
                }

                // TSB form line
                val tsbPath = Path()
                points.forEachIndexed { i, p ->
                    val x = i * dx
                    val y = yFor(p.tsb)
                    if (i == 0) tsbPath.moveTo(x, y) else tsbPath.lineTo(x, y)
                }
                drawPath(tsbPath, color = colors.good, style = Stroke(width = 1.8.dp.toPx()))

                // ATL fatigue line
                val atlPath = Path()
                points.forEachIndexed { i, p ->
                    val x = i * dx
                    val y = yFor(p.atl)
                    if (i == 0) atlPath.moveTo(x, y) else atlPath.lineTo(x, y)
                }
                drawPath(atlPath, color = colors.warn, style = Stroke(width = 1.8.dp.toPx()))

                // CTL fitness line (bold accent)
                val ctlActual = Path()
                val ctlForecast = Path()
                var fStarted = false
                points.forEachIndexed { i, p ->
                    val x = i * dx
                    val y = yFor(p.ctl)
                    if (!p.isForecast) {
                        if (i == 0) ctlActual.moveTo(x, y) else ctlActual.lineTo(x, y)
                    } else {
                        if (!fStarted) {
                            val prev = points.getOrNull(i - 1)
                            if (prev != null) ctlForecast.moveTo((i - 1) * dx, yFor(prev.ctl))
                            else ctlForecast.moveTo(x, y)
                            fStarted = true
                        }
                        ctlForecast.lineTo(x, y)
                    }
                }
                drawPath(ctlActual, color = colors.accent, style = Stroke(width = 2.6.dp.toPx()))
                if (fStarted) {
                    drawPath(
                        ctlForecast,
                        color = colors.accent.copy(alpha = 0.7f),
                        style = Stroke(width = 2.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))),
                    )
                }
            }
        }
    }
}

@Composable
fun PowerCurveCanvas(
    points: List<PowerCurvePoint>,
    cpWatts: Int?,
    modifier: Modifier = Modifier.fillMaxWidth().height(145.dp),
) {
    val colors = LocalDaftColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed),
    ) {
        if (points.size < 2) {
            Text(
                text = "RECORD RIDES WITH POWER TO PLOT MEAN-MAXIMAL CURVE",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                val w = size.width
                val h = size.height
                val minLog = ln(5.0)
                val maxLog = ln(3600.0)
                val maxW = (points.maxOf { it.watts } * 1.12).coerceAtLeast(300.0)

                fun xFor(sec: Int): Float = (((ln(sec.toDouble()) - minLog) / (maxLog - minLog)).toFloat() * w).coerceIn(0f, w)
                fun yFor(watts: Double): Float = h - ((watts / maxW).toFloat().coerceIn(0f, 1f) * h)

                if (cpWatts != null && cpWatts > 0) {
                    val cpY = yFor(cpWatts.toDouble())
                    drawLine(
                        color = colors.good.copy(alpha = 0.8f),
                        start = Offset(0f, cpY),
                        end = Offset(w, cpY),
                        strokeWidth = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f)),
                    )
                }

                val path = Path()
                points.forEachIndexed { idx, pt ->
                    val x = xFor(pt.seconds)
                    val y = yFor(pt.watts.toDouble())
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = colors.accent, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))

                points.forEach { pt ->
                    val x = xFor(pt.seconds)
                    val y = yFor(pt.watts.toDouble())
                    drawCircle(color = colors.accent, radius = 4.dp.toPx(), center = Offset(x, y))
                    drawCircle(color = colors.bg, radius = 2.dp.toPx(), center = Offset(x, y))
                }
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalDaftColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = colors.ink,
                fontWeight = FontWeight.Bold,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                )
            }
        }
        if (trailing != null) trailing()
    }
}
