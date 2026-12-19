package fit.daft.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fit.daft.app.data.ShadeStyle
import fit.daft.app.ui.theme.LocalDaftColors
import fit.daft.app.ui.theme.LocalShadeStyle
import kotlin.math.roundToInt

/**
 * Draws a crisp 0px-blur solid offset shadow when [ShadeStyle.HARD] is active.
 * In [ShadeStyle.SWISS] mode, renders zero shadow (strictly flat tonal separation).
 */
fun Modifier.flatShadeShadow(
    cornerRadius: Dp = 4.dp,
    offsetDp: Dp = 3.dp,
): Modifier = composed {
    val shadeStyle = LocalShadeStyle.current
    val colors = LocalDaftColors.current
    if (shadeStyle == ShadeStyle.HARD) {
        this.drawBehind {
            val offsetPx = offsetDp.toPx()
            val radiusPx = cornerRadius.toPx()
            drawRoundRect(
                color = colors.shadowColor,
                topLeft = Offset(offsetPx, offsetPx),
                size = size,
                cornerRadius = CornerRadius(radiusPx, radiusPx),
            )
        }
    } else {
        this
    }
}

@Composable
fun flatShadeBorder(overrideColor: Color? = null): BorderStroke {
    val shadeStyle = LocalShadeStyle.current
    val colors = LocalDaftColors.current
    val width = if (shadeStyle == ShadeStyle.HARD) 1.5.dp else 1.dp
    val color = overrideColor ?: if (shadeStyle == ShadeStyle.HARD) colors.borderStrong else colors.line
    return BorderStroke(width, color)
}

data class FlatKpiItem(
    val label: String,
    val value: String,
    val unit: String = "",
    val accent: Boolean = false,
)

/**
 * Swiss-grid hairline-divided KPI block matching the TRAC Flat-Shade telemetry spec.
 * Renders crisp 1.dp internal and external borders with Barlow Condensed tabular values
 * and baseline-locked JetBrains Mono units.
 */
@Composable
fun FlatKpiGrid(
    items: List<FlatKpiItem>,
    columns: Int = 2,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val rows = items.chunked(columns.coerceAtLeast(1))

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(colors.line)
            .padding(1.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                rowItems.forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(colors.surface)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = item.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = item.value,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontSize = 32.sp,
                                    lineHeight = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = if (item.accent) colors.accent else colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.unit.isNotEmpty()) {
                                Text(
                                    text = item.unit,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.muted,
                                    maxLines = 1,
                                    modifier = Modifier.padding(bottom = 3.dp),
                                )
                            }
                        }
                    }
                }
                // Fill empty cells if last row has fewer items than columns
                repeat(columns - rowItems.size) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(colors.surface),
                    )
                }
            }
        }
    }
}

/**
 * Stepped flat-shade polygon telemetry chart (zero gradients, zero blur).
 * Draws 3 horizontal hairline grid lines, 3 stepped tonal polygon bands
 * (base / mid / top), a crisp 2.dp ink polyline, and a dashed Vermilion peak marker.
 */
@Composable
fun SteppedTelemetryPolygonCanvas(
    values: List<Int>,
    peakLabel: String? = null,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(82.dp),
) {
    val colors = LocalDaftColors.current

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed)
            .border(1.dp, colors.line, RoundedCornerShape(2.dp)),
    ) {
        if (values.size < 2 || values.all { it <= 0 }) {
            Text(
                text = "NO TELEMETRY TRACE RECORDED",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                val w = size.width
                val h = size.height
                val minVal = (values.minOrNull() ?: 0).toFloat()
                val maxVal = (values.maxOrNull() ?: 1).toFloat().coerceAtLeast(minVal + 1f)
                val span = (maxVal - minVal).coerceAtLeast(1f)
                val n = values.size
                val dx = w / (n - 1).coerceAtLeast(1)

                // 3 horizontal hairline chart grid lines
                listOf(0.22f, 0.52f, 0.80f).forEach { frac ->
                    val gy = h * frac
                    drawLine(
                        color = colors.chartGrid,
                        start = Offset(0f, gy),
                        end = Offset(w, gy),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                // Compute normalized points
                var peakIdx = 0
                var peakVal = Float.MIN_VALUE
                val pts = List(n) { i ->
                    val v = values[i].toFloat()
                    if (v > peakVal) {
                        peakVal = v
                        peakIdx = i
                    }
                    val norm = ((v - minVal) / span).coerceIn(0f, 1f)
                    val x = i * dx
                    val y = h - (norm * h * 0.84f) - (h * 0.06f)
                    Offset(x, y)
                }

                // Helper to draw a stepped flat-shade polygon band between baseline and scaled curve
                fun drawSteppedBand(scaleFromBottom: Float, color: Color) {
                    val path = Path().apply {
                        moveTo(0f, h)
                        pts.forEach { p ->
                            val bandY = h - (h - p.y) * scaleFromBottom
                            lineTo(p.x, bandY)
                        }
                        lineTo(w, h)
                        close()
                    }
                    drawPath(path = path, color = color)
                }

                // 3 distinct flat stepped luminance layers (no gradients!)
                drawSteppedBand(1.0f, colors.chartPolyBase)
                drawSteppedBand(0.68f, colors.chartPolyMid)
                drawSteppedBand(0.36f, colors.chartPolyTop)

                // Crisp top telemetry polyline
                val strokePath = Path().apply {
                    pts.forEachIndexed { idx, p ->
                        if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                }
                drawPath(
                    path = strokePath,
                    color = colors.ink,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Butt,
                        join = StrokeJoin.Miter,
                    ),
                )

                // Dashed accent peak marker line + square cap
                val peakPt = pts[peakIdx]
                drawLine(
                    color = colors.accent,
                    start = Offset(peakPt.x, 0f),
                    end = Offset(peakPt.x, h),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f)),
                )
                val sq = 6.dp.toPx()
                drawRect(
                    color = colors.accent,
                    topLeft = Offset(peakPt.x - sq / 2f, peakPt.y - sq / 2f),
                    size = Size(sq, sq),
                )
            }

            if (!peakLabel.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp),
                    shape = RoundedCornerShape(2.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.accent),
                ) {
                    Text(
                        text = peakLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/**
 * 7-day Mon–Sun flat vertical telemetry bar chart.
 * Peak day renders in Vermilion accent, active days in strong ink, rest days in idle slate.
 */
@Composable
fun WeeklyVolumeBarsCanvas(
    dailyLoads: List<Pair<String, Double>>,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(92.dp),
) {
    val colors = LocalDaftColors.current
    val maxLoad = dailyLoads.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1.0
    val peakIdx = dailyLoads.indices.maxByOrNull { dailyLoads[it].second }
        ?.takeIf { dailyLoads[it].second > 0.0 } ?: -1

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed)
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            dailyLoads.forEachIndexed { idx, (_, value) ->
                val frac = if (value > 0.0) (value / maxLoad).toFloat().coerceIn(0.14f, 1f) else 0.08f
                val barColor = when {
                    idx == peakIdx -> colors.accent
                    value > 0.0 -> colors.ink
                    else -> colors.chartBarIdle
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(frac)
                            .clip(RoundedCornerShape(1.dp))
                            .background(barColor),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            dailyLoads.forEachIndexed { idx, (dayLabel, _) ->
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (idx == peakIdx) colors.accent else colors.muted,
                        fontWeight = if (idx == peakIdx) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/**
 * 10-block discrete flat wear / progress indicator matching the TRAC Active Gear spec.
 * Filled blocks render in strong ink (or Vermilion accent when >= 80% worn / overdue).
 */
@Composable
fun SegmentedWearBar(
    fraction: Float,
    segments: Int = 10,
    warningThreshold: Float = 0.80f,
    forceAccentColor: Color? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val colors = LocalDaftColors.current
    val clamped = fraction.coerceIn(0f, 1f)
    val filledCount = (clamped * segments).roundToInt().coerceIn(0, segments)
    val isWarn = clamped >= warningThreshold

    Row(
        modifier = modifier.height(10.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (i in 0 until segments) {
            val isFilled = i < filledCount
            val segColor = when {
                !isFilled -> colors.recessed
                forceAccentColor != null -> forceAccentColor
                isWarn && i >= (segments * 0.7f).toInt() -> colors.accent
                isWarn -> colors.accent
                else -> colors.ink
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(1.dp))
                    .background(segColor)
                    .then(
                        if (!isFilled) Modifier.border(1.dp, colors.line, RoundedCornerShape(1.dp))
                        else Modifier,
                    ),
            )
        }
    }
}

/**
 * Tactile industrial flat-shade action button (minimum 48.dp touch target, 2.dp radius).
 * In Hard Shade mode draws a crisp 2.dp offset shadow; in Swiss Tonal uses hairline border.
 */
@Composable
fun FlatActionButton(
    label: String,
    icon: ImageVector? = null,
    active: Boolean = false,
    accentActive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val shadeStyle = LocalShadeStyle.current
    val bgColor = when {
        accentActive -> colors.accent
        active -> colors.ink
        else -> colors.surface
    }
    val fgColor = when {
        accentActive -> colors.onAccent
        active -> colors.inkInverse
        else -> colors.ink
    }
    val borderColor = when {
        accentActive -> colors.accent
        active -> colors.ink
        shadeStyle == ShadeStyle.HARD -> colors.borderStrong
        else -> colors.line
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .flatShadeShadow(cornerRadius = 2.dp, offsetDp = 2.dp),
        shape = RoundedCornerShape(2.dp),
        color = bgColor,
        border = BorderStroke(if (shadeStyle == ShadeStyle.HARD) 1.5.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = fgColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Recessed 2-option or N-option flat segmented switch.
 */
@Composable
fun <T> FlatSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    tagPrefix: String,
    compact: Boolean = false,
    fillWidth: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val shadeStyle = LocalShadeStyle.current
    Row(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed)
            .border(
                width = if (shadeStyle == ShadeStyle.HARD) 1.5.dp else 1.dp,
                color = if (shadeStyle == ShadeStyle.HARD) colors.borderStrong else colors.line,
                shape = RoundedCornerShape(2.dp),
            )
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (value, label) ->
            val isSel = value == selected
            Box(
                modifier = Modifier
                    .then(if (fillWidth) Modifier.weight(1f) else Modifier)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isSel) colors.ink else Color.Transparent)
                    .clickable { onSelect(value) }
                    .testTag("${tagPrefix}_${label.lowercase().replace(" ", "_")}")
                    .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label.uppercase(),
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                    color = if (isSel) colors.inkInverse else colors.muted,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Compact flat-shade dropdown selector (48.dp touch target) that consolidates
 * multi-option filter chips or mode rows into a single scannable selector.
 */
@Composable
fun <T> FlatDropdownSelector(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    prefix: String? = null,
    leadingIcon: ImageVector? = null,
    testTagName: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val shadeStyle = LocalShadeStyle.current
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: ""

    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .flatShadeShadow(cornerRadius = 2.dp, offsetDp = 2.dp)
                .testTag(testTagName),
            shape = RoundedCornerShape(2.dp),
            color = colors.surface,
            border = flatShadeBorder(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (!prefix.isNullOrBlank()) {
                        Text(
                            text = "${prefix.uppercase()}:",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = selectedLabel.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.ink,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = "Open selector",
                    tint = colors.muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(colors.surface)
                .border(if (shadeStyle == ShadeStyle.HARD) 1.5.dp else 1.dp, if (shadeStyle == ShadeStyle.HARD) colors.borderStrong else colors.line),
        ) {
            options.forEach { (value, label) ->
                val isSel = value == selected
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSel) colors.accent else colors.ink,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    trailingIcon = if (isSel) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

data class FlatMenuAction(
    val label: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val highlighted: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Compact flat-shade dropdown action menu (48.dp touch target) used to group
 * secondary actions such as Export / Sync / Import into a single clean button.
 */
@Composable
fun FlatActionDropdown(
    label: String,
    actions: List<FlatMenuAction>,
    leadingIcon: ImageVector? = null,
    accentStyle: Boolean = false,
    fillWidth: Boolean = false,
    testTagName: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val shadeStyle = LocalShadeStyle.current
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .heightIn(min = 48.dp)
                .flatShadeShadow(cornerRadius = 2.dp, offsetDp = 2.dp)
                .testTag(testTagName),
            shape = RoundedCornerShape(2.dp),
            color = if (accentStyle) colors.accent else colors.surface,
            border = if (accentStyle) BorderStroke(1.dp, colors.accent) else flatShadeBorder(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = if (accentStyle) colors.onAccent else colors.ink,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (accentStyle) colors.onAccent else colors.ink,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = "Open actions",
                    tint = if (accentStyle) colors.onAccent else colors.muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(colors.surface)
                .border(if (shadeStyle == ShadeStyle.HARD) 1.5.dp else 1.dp, if (shadeStyle == ShadeStyle.HARD) colors.borderStrong else colors.line),
        ) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = action.label.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                !action.enabled -> colors.muted
                                action.highlighted -> colors.accent
                                else -> colors.ink
                            },
                            fontWeight = if (action.highlighted) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    leadingIcon = action.icon?.let { ic ->
                        {
                            Icon(
                                imageVector = ic,
                                contentDescription = null,
                                tint = when {
                                    !action.enabled -> colors.muted
                                    action.highlighted -> colors.accent
                                    else -> colors.ink
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    enabled = action.enabled,
                    onClick = {
                        expanded = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

