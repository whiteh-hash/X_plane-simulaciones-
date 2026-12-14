package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AviationAmber
import com.example.ui.theme.AviationOrange
import com.example.ui.theme.BezelBorder
import com.example.ui.theme.DeepCockpitNavy
import com.example.ui.theme.PanelNavy
import com.example.ui.theme.RadarEmerald
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.hypot

/**
 * Continuous 2-axis virtual flight joystick for pitch & roll.
 * Auto-centers smoothly when released.
 */
@Composable
fun VirtualFlightStick(
    sensitivity: Float,
    invertPitch: Boolean,
    onStickChanged: (pitch: Float, roll: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .size(132.dp)
            .testTag("virtual_flight_stick")
            .semantics { contentDescription = "Joystick de vuelo para cabeceo y alabeo" }
            .pointerInput(sensitivity, invertPitch) {
                val maxR = size.width * 0.36f
                detectDragGestures(
                    onDragStart = { offset ->
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        var dx = offset.x - cx
                        var dy = offset.y - cy
                        val dist = hypot(dx, dy)
                        if (dist > maxR && dist > 0.001f) {
                            dx = dx / dist * maxR
                            dy = dy / dist * maxR
                        }
                        knobX = dx
                        knobY = dy
                        val roll = ((dx / maxR) * sensitivity).coerceIn(-1f, 1f)
                        val rawPitch = -(dy / maxR) * sensitivity
                        val pitch = (if (invertPitch) -rawPitch else rawPitch).coerceIn(-1f, 1f)
                        onStickChanged(pitch, roll)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        var dx = knobX + dragAmount.x
                        var dy = knobY + dragAmount.y
                        val dist = hypot(dx, dy)
                        if (dist > maxR && dist > 0.001f) {
                            dx = dx / dist * maxR
                            dy = dy / dist * maxR
                        }
                        knobX = dx
                        knobY = dy
                        val roll = ((dx / maxR) * sensitivity).coerceIn(-1f, 1f)
                        val rawPitch = -(dy / maxR) * sensitivity
                        val pitch = (if (invertPitch) -rawPitch else rawPitch).coerceIn(-1f, 1f)
                        onStickChanged(pitch, roll)
                    },
                    onDragEnd = {
                        knobX = 0f
                        knobY = 0f
                        onStickChanged(0f, 0f)
                    },
                    onDragCancel = {
                        knobX = 0f
                        knobY = 0f
                        onStickChanged(0f, 0f)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val r = size.width * 0.45f
            drawCircle(color = Color(0xBA061425), radius = r, center = Offset(cx, cy))
            drawCircle(
                color = TelemetryCyan.copy(alpha = 0.5f),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 2f)
            )
            drawCircle(
                color = TelemetryCyan.copy(alpha = 0.22f),
                radius = r * 0.52f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.2f)
            )
            drawLine(TelemetryCyan.copy(alpha = 0.2f), Offset(cx - r, cy), Offset(cx + r, cy), 1f)
            drawLine(TelemetryCyan.copy(alpha = 0.2f), Offset(cx, cy - r), Offset(cx, cy + r), 1f)

            val kx = cx + knobX
            val ky = cy + knobY
            drawLine(AviationOrange.copy(alpha = 0.7f), Offset(cx, cy), Offset(kx, ky), 3f)
            drawCircle(color = AviationOrange, radius = 22f, center = Offset(kx, ky))
            drawCircle(color = Color(0xFF0A1D33), radius = 14f, center = Offset(kx, ky))
            drawCircle(color = AviationAmber, radius = 5f, center = Offset(kx, ky))
        }
    }
}

/**
 * Vertical touch-drag throttle lever with percentage readout.
 */
@Composable
fun ThrottleLever(
    throttle: Float,
    onThrottleChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(PanelNavy)
            .border(1.dp, BezelBorder, RoundedCornerShape(12.dp))
            .padding(vertical = 6.dp, horizontal = 4.dp)
    ) {
        Text(
            text = "${(throttle * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = AviationAmber,
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .testTag("throttle_slider")
                .semantics { contentDescription = "Control de acelerador de motor" }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val norm = 1f - (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onThrottleChanged(norm)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val norm = 1f - (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onThrottleChanged(norm)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val trackTop = 8f
                val trackBottom = size.height - 8f
                val trackH = (trackBottom - trackTop).coerceAtLeast(10f)
                drawRoundRect(
                    color = Color(0xFF0D2136),
                    topLeft = Offset(cx - 6f, trackTop),
                    size = Size(12f, trackH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                val fillY = trackBottom - trackH * throttle.coerceIn(0f, 1f)
                drawRoundRect(
                    color = AviationOrange,
                    topLeft = Offset(cx - 6f, fillY),
                    size = Size(12f, trackBottom - fillY),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(cx - 18f, fillY - 10f),
                    size = Size(36f, 20f),
                    cornerRadius = CornerRadius(5f, 5f)
                )
                drawLine(DeepCockpitNavy, Offset(cx - 10f, fillY), Offset(cx + 10f, fillY), 2.5f)
            }
        }
        Text(
            text = "THR",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

/**
 * Compact tactile button meeting >=48dp minimum interactive touch target.
 */
@Composable
fun CockpitControlButton(
    label: String,
    subLabel: String? = null,
    active: Boolean = false,
    accentColor: Color = AviationOrange,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accentColor.copy(alpha = 0.26f) else PanelNavy)
            .border(1.4.dp, if (active) accentColor else BezelBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) accentColor else TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (subLabel != null) {
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontSize = 8.sp
                )
            }
        }
    }
}

/**
 * Press-and-hold rudder or brake pedal row.
 */
@Composable
fun RudderPedals(
    onYawChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val leftSource = remember { MutableInteractionSource() }
    val rightSource = remember { MutableInteractionSource() }
    val leftPressed by leftSource.collectIsPressedAsState()
    val rightPressed by rightSource.collectIsPressedAsState()

    val yaw = when {
        leftPressed && !rightPressed -> -1f
        rightPressed && !leftPressed -> 1f
        else -> 0f
    }
    androidx.compose.runtime.LaunchedEffect(yaw) {
        onYawChanged(yaw)
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 52.dp, height = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (leftPressed) TelemetryCyan.copy(alpha = 0.25f) else PanelNavy)
                .border(1.dp, if (leftPressed) TelemetryCyan else BezelBorder, RoundedCornerShape(8.dp))
                .clickable(interactionSource = leftSource, indication = null, onClick = {})
                .testTag("rudder_left_btn")
        ) {
            Text("◀ TIM", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 52.dp, height = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (rightPressed) TelemetryCyan.copy(alpha = 0.25f) else PanelNavy)
                .border(1.dp, if (rightPressed) TelemetryCyan else BezelBorder, RoundedCornerShape(8.dp))
                .clickable(interactionSource = rightSource, indication = null, onClick = {})
                .testTag("rudder_right_btn")
        ) {
            Text("TIM ▶", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
        }
    }
}
