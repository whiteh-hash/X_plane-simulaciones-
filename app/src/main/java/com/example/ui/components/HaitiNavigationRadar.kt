package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.data.HaitiGeography
import com.example.data.HaitiMission
import com.example.ui.theme.AviationAmber
import com.example.ui.theme.AviationOrange
import com.example.ui.theme.DeepCockpitNavy
import com.example.ui.theme.RadarEmerald
import com.example.ui.theme.TelemetryCyan
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Circular / tactical Haiti Navigation Radar displaying real-time aircraft GPS position,
 * heading vector, active mission route & waypoints, and all 8 real Haitian airfields.
 */
@Composable
fun HaitiNavigationRadar(
    mission: HaitiMission,
    aircraftWorldX: Float,
    aircraftWorldZ: Float,
    aircraftHeadingDeg: Float,
    activeWaypointIndex: Int,
    circular: Boolean,
    showAllLabels: Boolean,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val radius = min(w, h) * 0.48f

            if (circular) {
                drawCircle(color = Color(0xE0041222), radius = radius, center = Offset(cx, cy))
                val clipCircle = Path().apply {
                    addOval(
                        androidx.compose.ui.geometry.Rect(
                            cx - radius, cy - radius, cx + radius, cy + radius
                        )
                    )
                }
                clipPath(clipCircle) {
                    drawRadarGrid(cx, cy, radius)
                    drawHaitiContent(
                        mapLeft = cx - radius * 0.84f,
                        mapTop = cy - radius * 0.62f,
                        mapW = radius * 1.68f,
                        mapH = radius * 1.24f,
                        mission = mission,
                        aircraftWorldX = aircraftWorldX,
                        aircraftWorldZ = aircraftWorldZ,
                        aircraftHeadingDeg = aircraftHeadingDeg,
                        activeWaypointIndex = activeWaypointIndex,
                        showAllLabels = showAllLabels,
                        textMeasurer = textMeasurer
                    )
                }
                // Compass ring
                drawCircle(
                    color = TelemetryCyan.copy(alpha = 0.65f),
                    radius = radius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.2f)
                )
                drawCompassTicks(cx, cy, radius, textMeasurer)
            } else {
                drawRect(color = Color(0xD8051426))
                drawHaitiContent(
                    mapLeft = w * 0.06f,
                    mapTop = h * 0.08f,
                    mapW = w * 0.88f,
                    mapH = h * 0.84f,
                    mission = mission,
                    aircraftWorldX = aircraftWorldX,
                    aircraftWorldZ = aircraftWorldZ,
                    aircraftHeadingDeg = aircraftHeadingDeg,
                    activeWaypointIndex = activeWaypointIndex,
                    showAllLabels = true,
                    textMeasurer = textMeasurer
                )
            }
        }
    }
}

private fun DrawScope.drawRadarGrid(cx: Float, cy: Float, radius: Float) {
    for (ring in 1..3) {
        drawCircle(
            color = TelemetryCyan.copy(alpha = 0.16f),
            radius = radius * (ring / 3f),
            center = Offset(cx, cy),
            style = Stroke(width = 1f)
        )
    }
    drawLine(
        color = TelemetryCyan.copy(alpha = 0.14f),
        start = Offset(cx - radius, cy),
        end = Offset(cx + radius, cy),
        strokeWidth = 1f
    )
    drawLine(
        color = TelemetryCyan.copy(alpha = 0.14f),
        start = Offset(cx, cy - radius),
        end = Offset(cx, cy + radius),
        strokeWidth = 1f
    )
}

private fun DrawScope.drawCompassTicks(
    cx: Float,
    cy: Float,
    radius: Float,
    textMeasurer: TextMeasurer
) {
    for (deg in 0 until 360 step 30) {
        val rad = Math.toRadians(deg.toDouble())
        val inner = radius * if (deg % 90 == 0) 0.88f else 0.93f
        val sx = cx + sin(rad).toFloat() * inner
        val sy = cy - cos(rad).toFloat() * inner
        val ex = cx + sin(rad).toFloat() * radius
        val ey = cy - cos(rad).toFloat() * radius
        drawLine(
            color = if (deg == 0) AviationOrange else TelemetryCyan.copy(alpha = 0.6f),
            start = Offset(sx, sy),
            end = Offset(ex, ey),
            strokeWidth = if (deg % 90 == 0) 2.2f else 1.1f
        )
    }
    val nLayout = textMeasurer.measure(
        "N",
        TextStyle(color = AviationOrange, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    )
    drawText(
        nLayout,
        topLeft = Offset(cx - nLayout.size.width * 0.5f, cy - radius + 2f)
    )
}

private fun DrawScope.drawHaitiContent(
    mapLeft: Float,
    mapTop: Float,
    mapW: Float,
    mapH: Float,
    mission: HaitiMission,
    aircraftWorldX: Float,
    aircraftWorldZ: Float,
    aircraftHeadingDeg: Float,
    activeWaypointIndex: Int,
    showAllLabels: Boolean,
    textMeasurer: TextMeasurer
) {
    fun drawNormalizedPoly(poly: FloatArray) {
        val path = Path()
        for (i in poly.indices step 2) {
            val px = mapLeft + poly[i] * mapW
            val py = mapTop + poly[i + 1] * mapH
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(path, color = RadarEmerald.copy(alpha = 0.22f))
        drawPath(path, color = RadarEmerald.copy(alpha = 0.85f), style = Stroke(width = 1.6f))
    }

    drawNormalizedPoly(HaitiGeography.mainlandNormalized)
    drawNormalizedPoly(HaitiGeography.gonaveNormalized)
    drawNormalizedPoly(HaitiGeography.tortueNormalized)

    // Route polyline: departure -> waypoints -> arrival
    val routePts = buildList {
        val dep = mission.departure
        add(Offset(HaitiGeography.projectMapX(dep.lon, mapLeft, mapW), HaitiGeography.projectMapY(dep.lat, mapTop, mapH)))
        for (wp in mission.waypoints) {
            val nx = HaitiGeography.worldToNormalizedX(wp.worldX)
            val ny = HaitiGeography.worldToNormalizedY(wp.worldZ)
            add(Offset(mapLeft + nx * mapW, mapTop + ny * mapH))
        }
        val arr = mission.arrival
        add(Offset(HaitiGeography.projectMapX(arr.lon, mapLeft, mapW), HaitiGeography.projectMapY(arr.lat, mapTop, mapH)))
    }
    for (i in 0 until routePts.lastIndex) {
        drawLine(
            color = AviationAmber,
            start = routePts[i],
            end = routePts[i + 1],
            strokeWidth = 2.0f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f))
        )
    }

    // Waypoint diamonds
    mission.waypoints.forEachIndexed { idx, wp ->
        val wx = mapLeft + HaitiGeography.worldToNormalizedX(wp.worldX) * mapW
        val wy = mapTop + HaitiGeography.worldToNormalizedY(wp.worldZ) * mapH
        val done = idx < activeWaypointIndex
        drawCircle(
            color = if (done) RadarEmerald else AviationOrange,
            radius = 3.5f,
            center = Offset(wx, wy)
        )
    }

    // All 8 Haiti airports
    for (ap in HaitiGeography.airports) {
        val ax = HaitiGeography.projectMapX(ap.lon, mapLeft, mapW)
        val ay = HaitiGeography.projectMapY(ap.lat, mapTop, mapH)
        val isDep = ap.icao == mission.departureIcao
        val isArr = ap.icao == mission.arrivalIcao
        val dotColor = when {
            isArr -> AviationOrange
            isDep -> TelemetryCyan
            else -> Color.White.copy(alpha = 0.78f)
        }
        drawCircle(color = dotColor, radius = if (isDep || isArr) 4.2f else 2.6f, center = Offset(ax, ay))

        if (showAllLabels || isDep || isArr) {
            val labelText = if (showAllLabels) ap.city else ap.iata
            val style = TextStyle(
                color = if (isArr) AviationAmber else Color.White.copy(alpha = 0.90f),
                fontSize = if (showAllLabels) 8.sp else 7.sp,
                fontWeight = if (isDep || isArr) FontWeight.Bold else FontWeight.Medium
            )
            val measured = textMeasurer.measure(labelText, style)
            val lx = (ax + 5f).coerceIn(mapLeft, mapLeft + mapW - measured.size.width)
            val ly = (ay - measured.size.height * 0.5f).coerceIn(mapTop, mapTop + mapH - measured.size.height)
            drawText(measured, topLeft = Offset(lx, ly))
        }
    }

    // Real-time aircraft GPS marker
    val acNx = HaitiGeography.worldToNormalizedX(aircraftWorldX).coerceIn(-0.08f, 1.08f)
    val acNy = HaitiGeography.worldToNormalizedY(aircraftWorldZ).coerceIn(-0.08f, 1.08f)
    val acX = mapLeft + acNx * mapW
    val acY = mapTop + acNy * mapH

    drawCircle(color = TelemetryCyan.copy(alpha = 0.28f), radius = 10f, center = Offset(acX, acY))
    rotate(degrees = aircraftHeadingDeg, pivot = Offset(acX, acY)) {
        val tri = Path().apply {
            moveTo(acX, acY - 7.5f)
            lineTo(acX + 5.2f, acY + 5.5f)
            lineTo(acX, acY + 2.5f)
            lineTo(acX - 5.2f, acY + 5.5f)
            close()
        }
        drawPath(tri, color = Color.White)
        drawPath(tri, color = DeepCockpitNavy, style = Stroke(width = 1f))
    }
}
