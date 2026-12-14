package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.data.HaitiGeography
import com.example.ui.theme.AviationAmber
import com.example.ui.theme.AviationOrange
import com.example.ui.theme.RadarEmerald
import com.example.ui.theme.TelemetryCyan
import kotlin.math.roundToInt

/**
 * Artificial Horizon & Flight Director indicator with pitch ladder, bank scale,
 * and optional ILS localizer / glideslope deviation needles.
 */
@Composable
fun AttitudeHorizonIndicator(
    pitchDeg: Float,
    rollDeg: Float,
    showIls: Boolean,
    localizerDevDeg: Float,
    glideslopeDevDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.46f

        val clip = Path().apply {
            addOval(Rect(cx - r, cy - r, cx + r, cy + r))
        }

        drawCircle(color = Color(0xCC061324), radius = r, center = Offset(cx, cy))

        clipPath(clip) {
            rotate(degrees = -rollDeg, pivot = Offset(cx, cy)) {
                val pitchPx = (pitchDeg * (r / 28f)).coerceIn(-r * 1.1f, r * 1.1f)
                val horizonY = cy + pitchPx

                // Sky & Earth halves
                drawRect(
                    color = Color(0x551B6CB8),
                    topLeft = Offset(cx - r * 2f, horizonY - r * 3f),
                    size = Size(r * 4f, r * 3f)
                )
                drawRect(
                    color = Color(0x55754A20),
                    topLeft = Offset(cx - r * 2f, horizonY),
                    size = Size(r * 4f, r * 3f)
                )
                drawLine(
                    color = Color.White,
                    start = Offset(cx - r * 1.6f, horizonY),
                    end = Offset(cx + r * 1.6f, horizonY),
                    strokeWidth = 2f
                )

                // Pitch ladder rungs (-20, -10, +10, +20)
                for (deg in intArrayOf(-20, -10, 10, 20)) {
                    val y = horizonY - deg * (r / 28f)
                    val halfW = if (deg % 20 == 0) r * 0.34f else r * 0.22f
                    drawLine(
                        color = Color.White.copy(alpha = 0.85f),
                        start = Offset(cx - halfW, y),
                        end = Offset(cx + halfW, y),
                        strokeWidth = 1.4f
                    )
                }
            }

            // ILS Localizer & Glideslope needles when approaching destination runway
            if (showIls) {
                val locX = cx + (localizerDevDeg / 25f) * (r * 0.72f)
                val gsY = cy + (glideslopeDevDeg / 6f) * (r * 0.72f)
                drawCircle(color = RadarEmerald, radius = 4.5f, center = Offset(locX, cy + r * 0.78f))
                drawCircle(color = RadarEmerald, radius = 4.5f, center = Offset(cx + r * 0.78f, gsY))
            }
        }

        // Fixed aircraft datum symbol in center
        drawLine(AviationOrange, Offset(cx - 18f, cy), Offset(cx - 6f, cy), strokeWidth = 3f)
        drawLine(AviationOrange, Offset(cx + 6f, cy), Offset(cx + 18f, cy), strokeWidth = 3f)
        drawCircle(AviationOrange, radius = 3.2f, center = Offset(cx, cy))

        drawCircle(
            color = TelemetryCyan.copy(alpha = 0.65f),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 2f)
        )
    }
}

/**
 * Top compass heading tape with target bearing bug.
 */
@Composable
fun HeadingTape(
    headingDeg: Float,
    targetBearingDeg: Float,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        drawRoundRect(
            color = Color(0xCC061426),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f)
        )
        drawRoundRect(
            color = TelemetryCyan.copy(alpha = 0.45f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
            style = Stroke(width = 1.2f)
        )

        val pxPerDeg = w / 80f
        val baseTick = ((headingDeg / 10f).roundToInt() * 10)
        for (offset in -40..40 step 10) {
            val deg = ((baseTick + offset) % 360 + 360) % 360
            val diff = HaitiGeography.angleDiffDegrees(deg.toFloat(), headingDeg)
            val x = cx + diff * pxPerDeg
            if (x in 12f..(w - 12f)) {
                drawLine(Color.White.copy(alpha = 0.7f), Offset(x, h - 10f), Offset(x, h - 2f), strokeWidth = 1.5f)
                val lbl = when (deg) {
                    0 -> "N"
                    90 -> "E"
                    180 -> "S"
                    270 -> "W"
                    else -> (deg / 10).toString().padStart(2, '0')
                }
                val txt = measurer.measure(
                    lbl,
                    TextStyle(
                        color = if (deg % 90 == 0) AviationAmber else Color.White.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                drawText(txt, topLeft = Offset(x - txt.size.width * 0.5f, 3f))
            }
        }

        // Bearing bug to next waypoint / destination
        val bugDiff = HaitiGeography.angleDiffDegrees(targetBearingDeg, headingDeg)
        val bugX = (cx + bugDiff * pxPerDeg).coerceIn(10f, w - 10f)
        drawCircle(AviationOrange, radius = 4.5f, center = Offset(bugX, h - 7f))

        // Center lubber triangle
        val centerTxt = measurer.measure(
            "${headingDeg.roundToInt().toString().padStart(3, '0')}°",
            TextStyle(color = TelemetryCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        )
        drawRect(
            color = Color(0xEE04101E),
            topLeft = Offset(cx - 22f, 2f),
            size = Size(44f, 17f)
        )
        drawText(centerTxt, topLeft = Offset(cx - centerTxt.size.width * 0.5f, 3f))
    }
}

/**
 * Vertical moving tape for IAS (knots) or Altitude (feet).
 */
@Composable
fun VerticalTapeGauge(
    label: String,
    value: Int,
    unit: String,
    stepSize: Int,
    accentColor: Color,
    warningActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cy = h * 0.5f

        drawRoundRect(
            color = Color(0xBF061426),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f)
        )
        drawRoundRect(
            color = if (warningActive) Color(0xFFFF4B4B) else TelemetryCyan.copy(alpha = 0.4f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
            style = Stroke(width = 1.4f)
        )

        val lblTxt = measurer.measure(
            label,
            TextStyle(color = TelemetryCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        )
        drawText(lblTxt, topLeft = Offset(8f, 4f))

        val nearestStep = (value / stepSize) * stepSize
        val pxPerUnit = (h * 0.65f) / (stepSize * 4f)
        for (i in -3..3) {
            val tickVal = nearestStep + i * stepSize
            if (tickVal < 0) continue
            val y = cy - (tickVal - value) * pxPerUnit
            if (y in 24f..(h - 18f)) {
                drawLine(Color.White.copy(alpha = 0.55f), Offset(w - 14f, y), Offset(w - 4f, y), strokeWidth = 1.2f)
                val t = measurer.measure(
                    tickVal.toString(),
                    TextStyle(color = Color.White.copy(alpha = 0.72f), fontSize = 8.sp)
                )
                drawText(t, topLeft = Offset(6f, y - t.size.height * 0.5f))
            }
        }

        // Readout box
        drawRect(
            color = if (warningActive) Color(0xFF8B1414) else Color(0xFF0A213B),
            topLeft = Offset(3f, cy - 13f),
            size = Size(w - 6f, 26f)
        )
        drawRect(
            color = if (warningActive) Color(0xFFFF4B4B) else accentColor,
            topLeft = Offset(3f, cy - 13f),
            size = Size(w - 6f, 26f),
            style = Stroke(width = 1.8f)
        )
        val valTxt = measurer.measure(
            "$value",
            TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        )
        drawText(valTxt, topLeft = Offset(8f, cy - valTxt.size.height * 0.5f))

        val unitTxt = measurer.measure(
            unit,
            TextStyle(color = accentColor, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        )
        drawText(unitTxt, topLeft = Offset(w - unitTxt.size.width - 6f, h - unitTxt.size.height - 3f))
    }
}
