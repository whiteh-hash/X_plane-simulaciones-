package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PilotProfileState
import com.example.simulation.FlightHudSnapshot
import com.example.simulation.FlightPhase
import com.example.ui.components.AttitudeHorizonIndicator
import com.example.ui.components.CockpitControlButton
import com.example.ui.components.HaitiNavigationRadar
import com.example.ui.components.HeadingTape
import com.example.ui.components.RudderPedals
import com.example.ui.components.ThrottleLever
import com.example.ui.components.VerticalTapeGauge
import com.example.ui.components.VirtualFlightStick
import com.example.ui.theme.AlertRed
import com.example.ui.theme.AviationAmber
import com.example.ui.theme.AviationOrange
import com.example.ui.theme.BezelBorder
import com.example.ui.theme.CardNavy
import com.example.ui.theme.DeepCockpitNavy
import com.example.ui.theme.PanelNavy
import com.example.ui.theme.RadarEmerald
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

/**
 * Professional In-Flight HUD & Touch Cockpit Controls overlaid on the live 3D OpenGL view.
 */
@Composable
fun FlightHudScreen(
    snapshot: FlightHudSnapshot,
    profile: PilotProfileState,
    onCameraDrag: (dx: Float, dy: Float) -> Unit,
    onStickChanged: (pitch: Float, roll: Float) -> Unit,
    onYawChanged: (Float) -> Unit,
    onThrottleChanged: (Float) -> Unit,
    onToggleBrakes: () -> Unit,
    onCycleFlaps: () -> Unit,
    onToggleGear: () -> Unit,
    onCycleCamera: () -> Unit,
    onTogglePause: () -> Unit,
    onRestartFlight: () -> Unit,
    onReturnToHangar: () -> Unit
) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onCameraDrag(dragAmount.x, dragAmount.y)
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        val compact = maxWidth < 680.dp || maxHeight < 380.dp
        val radarSize = if (compact) 86.dp else 112.dp
        val stickSize = if (compact) 104.dp else 132.dp
        val tapeHeight = if (compact) 108.dp else 136.dp
        val throttleHeight = if (compact) 118.dp else 142.dp

        // 1. TOP TELEMETRY & MISSION BAR
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
        ) {
            // Top-Left Mission & Engine/Fuel Telemetry
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(PanelNavy)
                    .border(1.dp, BezelBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 5.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(snapshot.phase.labelEs, style = MaterialTheme.typography.labelMedium, color = AviationAmber)
                    Text("• ${snapshot.aircraft.code}", style = MaterialTheme.typography.labelSmall, color = TelemetryCyan)
                }
                Text(
                    text = "OBJ: ${snapshot.targetLabel} • ${String.format("%.1f km", snapshot.distanceToTargetKm)} • ${snapshot.bearingToTargetDeg.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ENG ${snapshot.enginePercent}%", style = MaterialTheme.typography.labelSmall, color = AviationOrange)
                    Text("COMB ${snapshot.fuelPercent.roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = if (snapshot.fuelPercent < 15f) AlertRed else RadarEmerald)
                    Text("GS ${snapshot.groundSpeedKnots.roundToInt()} kt", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Text("VS ${snapshot.verticalSpeedFpm.roundToInt()} fpm", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
                if (profile.showDiagnostics) {
                    Text(
                        text = "FPS ${snapshot.renderFps} (${snapshot.frameTimeMs}ms) • RAM ${snapshot.heapUsedMb}MB",
                        style = MaterialTheme.typography.labelSmall,
                        color = TelemetryCyan,
                        fontSize = 8.sp
                    )
                }
            }

            // Center-Top Compass Heading Ribbon + Compact Attitude Horizon
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                HeadingTape(
                    headingDeg = snapshot.headingDeg,
                    targetBearingDeg = snapshot.bearingToTargetDeg,
                    modifier = Modifier
                        .width(if (compact) 168.dp else 210.dp)
                        .height(28.dp)
                )
                Spacer(Modifier.height(3.dp))
                AttitudeHorizonIndicator(
                    pitchDeg = snapshot.pitchDeg,
                    rollDeg = snapshot.rollDeg,
                    showIls = snapshot.showIlsCues,
                    localizerDevDeg = snapshot.localizerDeviationDeg,
                    glideslopeDevDeg = snapshot.glideslopeDeviationDeg,
                    modifier = Modifier.size(if (compact) 52.dp else 66.dp)
                )
            }

            // Top-Right Circular Haiti Navigation Radar + Camera / Pause / Reset
            Column(horizontalAlignment = Alignment.End) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SmallHudActionButton(
                        icon = Icons.Rounded.CameraAlt,
                        label = snapshot.cameraMode.labelEs,
                        testTag = "camera_cycle_button",
                        onClick = onCycleCamera
                    )
                    SmallHudActionButton(
                        icon = Icons.Rounded.Refresh,
                        label = "REINICIAR",
                        testTag = "restart_flight_button",
                        onClick = onRestartFlight
                    )
                    SmallHudActionButton(
                        icon = if (snapshot.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        label = if (snapshot.paused) "SEGUIR" else "PAUSA",
                        testTag = "pause_flight_button",
                        onClick = onTogglePause
                    )
                }
                Spacer(Modifier.height(4.dp))
                HaitiNavigationRadar(
                    mission = snapshot.mission,
                    aircraftWorldX = snapshot.worldX,
                    aircraftWorldZ = snapshot.worldZ,
                    aircraftHeadingDeg = snapshot.headingDeg,
                    activeWaypointIndex = snapshot.activeWaypointIndex,
                    circular = true,
                    showAllLabels = false,
                    modifier = Modifier
                        .size(radarSize)
                        .testTag("flight_nav_radar")
                )
            }
        }

        // 2. FLIGHT WARNING ALERTS BANNER
        val activeAlert: String? = when {
            snapshot.stallWarning -> "⚠ ALERTA DE PÉRDIDA — AUMENTA POTENCIA / BAJA NARIZ"
            snapshot.terrainWarning -> "⚠ TERRENO BAJO — ¡ASCIENDE! (${snapshot.aglFeet.roundToInt()} ft AGL)"
            snapshot.gearWarning -> "⚠ BAJA EL TREN DE ATERRIZAJE (GEAR)"
            snapshot.overspeedWarning -> "⚠ EXCESO DE VELOCIDAD — REDUCE ACELERADOR"
            snapshot.phase == FlightPhase.ROLLOUT -> "EN PISTA — ACTIVA FRENOS (BRK) PARA COMPLETAR"
            else -> null
        }
        if (activeAlert != null && !snapshot.crash && !snapshot.missionComplete) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 90.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (snapshot.phase == FlightPhase.ROLLOUT) PanelNavy else Color(0xCC7A1111))
                    .border(
                        1.4.dp,
                        if (snapshot.phase == FlightPhase.ROLLOUT) RadarEmerald else AlertRed,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (snapshot.phase == FlightPhase.ROLLOUT) RadarEmerald else Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(activeAlert, style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
        }

        // 3. LEFT & RIGHT VERTICAL TAPES (IAS & ALT)
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(bottom = if (compact) 48.dp else 72.dp)
                .size(width = 62.dp, height = tapeHeight)
        ) {
            VerticalTapeGauge(
                label = "IAS",
                value = snapshot.iasKnots.roundToInt(),
                unit = "KT",
                stepSize = 20,
                accentColor = TelemetryCyan,
                warningActive = snapshot.stallWarning || snapshot.overspeedWarning
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(bottom = if (compact) 48.dp else 72.dp, end = 60.dp)
                .size(width = 68.dp, height = tapeHeight)
        ) {
            VerticalTapeGauge(
                label = "ALT",
                value = snapshot.altitudeFeet.roundToInt(),
                unit = "FT",
                stepSize = 500,
                accentColor = AviationAmber,
                warningActive = snapshot.terrainWarning
            )
        }

        // 4. BOTTOM CONTROLS (JOYSTICK + RUDDER ON LEFT, SYSTEMS + THROTTLE ON RIGHT)
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VirtualFlightStick(
                    sensitivity = profile.controlSensitivity,
                    invertPitch = profile.invertPitch,
                    onStickChanged = onStickChanged,
                    modifier = Modifier.size(stickSize)
                )
                RudderPedals(onYawChanged = onYawChanged)
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        CockpitControlButton(
                            label = "FLAPS ${snapshot.flapSetting}",
                            subLabel = when (snapshot.flapSetting) { 0 -> "0°"; 1 -> "10°"; 2 -> "20°"; else -> "30°" },
                            active = snapshot.flapSetting > 0,
                            accentColor = TelemetryCyan,
                            testTag = "flaps_button",
                            onClick = onCycleFlaps
                        )
                        CockpitControlButton(
                            label = if (!snapshot.aircraft.retractableGear) "FIJO" else if (snapshot.gearDown) "TREN DN" else "TREN UP",
                            subLabel = "GEAR",
                            active = snapshot.gearDown,
                            accentColor = RadarEmerald,
                            testTag = "gear_button",
                            onClick = onToggleGear
                        )
                        CockpitControlButton(
                            label = "FRENOS",
                            subLabel = if (snapshot.brakesActive) "ON" else "OFF",
                            active = snapshot.brakesActive,
                            accentColor = AlertRed,
                            testTag = "brakes_button",
                            onClick = onToggleBrakes
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        QuickThrottlePill("IDLE 0%") { onThrottleChanged(0f) }
                        QuickThrottlePill("CRUCERO 65%") { onThrottleChanged(0.65f) }
                        QuickThrottlePill("MAX 100%") { onThrottleChanged(1f) }
                    }
                }

                ThrottleLever(
                    throttle = snapshot.throttle,
                    onThrottleChanged = onThrottleChanged,
                    modifier = Modifier.height(throttleHeight)
                )
            }
        }

        // 5. PAUSE MODAL
        if (snapshot.paused && !snapshot.crash && !snapshot.missionComplete) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99020812))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .width(340.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PanelNavy)
                        .border(1.5.dp, AviationOrange, RoundedCornerShape(16.dp))
                        .padding(18.dp)
                ) {
                    Text("VUELO EN PAUSA", style = MaterialTheme.typography.headlineSmall, color = AviationAmber)
                    Text(snapshot.mission.title, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    ModalActionBtn("REANUDAR VUELO", AviationOrange, DeepCockpitNavy, "resume_button", onTogglePause)
                    ModalActionBtn("REINICIAR MISIÓN", CardNavy, TextPrimary, "pause_restart_button", onRestartFlight)
                    ModalActionBtn("VOLVER AL HANGAR", CardNavy, TelemetryCyan, "return_hangar_button", onReturnToHangar)
                }
            }
        }

        // 6. MISSION COMPLETE / FLIGHT INCIDENT DEBRIEFING MODAL
        if (snapshot.missionComplete || snapshot.crash) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xAA020812))
            ) {
                val success = snapshot.missionComplete
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .width(410.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PanelNavy)
                        .border(2.dp, if (success) RadarEmerald else AlertRed, RoundedCornerShape(16.dp))
                        .padding(18.dp)
                ) {
                    Text(
                        text = if (success) "MISIÓN COMPLETADA" else "INCIDENTE DE VUELO",
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (success) RadarEmerald else AlertRed
                    )
                    Text(
                        text = snapshot.outcomeReason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DebriefMetric("ATERRIZAJE", "${snapshot.landingScore}/100")
                        DebriefMetric("TOQUE", "${snapshot.touchdownSinkFpm.roundToInt()} fpm")
                        DebriefMetric("DISTANCIA", String.format("%.1f km", snapshot.distanceFlownKm))
                        DebriefMetric("RECOMPENSA", if (success) "+${snapshot.mission.xpReward} XP" else "+25 XP")
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ModalActionBtn(
                            label = "HANGAR",
                            bg = CardNavy,
                            fg = TelemetryCyan,
                            tag = "debrief_hangar_button",
                            onClick = onReturnToHangar,
                            modifier = Modifier.weight(1f)
                        )
                        ModalActionBtn(
                            label = "REPETIR VUELO",
                            bg = AviationOrange,
                            fg = DeepCockpitNavy,
                            tag = "debrief_replay_button",
                            onClick = onRestartFlight,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallHudActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(9.dp))
            .background(PanelNavy)
            .border(1.dp, BezelBorder, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = AviationAmber, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
    }
}

@Composable
private fun QuickThrottlePill(label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(CardNavy)
            .border(1.dp, BezelBorder, RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = AviationAmber, fontSize = 8.sp)
    }
}

@Composable
private fun ModalActionBtn(
    label: String,
    bg: Color,
    fg: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, BezelBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(vertical = 10.dp, horizontal = 12.dp)
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = fg, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DebriefMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TelemetryCyan, fontSize = 8.sp)
        Text(value, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
    }
}
