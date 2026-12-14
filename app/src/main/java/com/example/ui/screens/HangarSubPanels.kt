package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AircraftCatalog
import com.example.data.AircraftSpec
import com.example.data.GraphicsQuality
import com.example.data.HaitiGeography
import com.example.data.HaitiMission
import com.example.data.MissionCatalog
import com.example.data.PilotProfileState
import com.example.ui.components.HaitiNavigationRadar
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

enum class HangarTab {
    NONE,
    AIRCRAFT,
    MISSIONS,
    AIRPORTS,
    SETTINGS,
    STATS
}

@Composable
fun HangarModalSheet(
    activeTab: HangarTab,
    selectedAircraftId: Int,
    selectedMission: HaitiMission,
    profile: PilotProfileState,
    onClose: () -> Unit,
    onSelectAircraft: (Int) -> Unit,
    onSelectMission: (HaitiMission) -> Unit,
    onUpdateGraphics: (GraphicsQuality) -> Unit,
    onUpdateSensitivity: (Float) -> Unit,
    onUpdateInvertPitch: (Boolean) -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onUpdateMuted: (Boolean) -> Unit,
    onUpdateDiagnostics: (Boolean) -> Unit,
    onLaunchFlight: () -> Unit
) {
    if (activeTab == HangarTab.NONE) return

    Box(
        modifier = Modifier
            .fillMaxWidth(0.76f)
            .fillMaxHeight(0.86f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xEB061325))
            .border(1.5.dp, AviationOrange.copy(alpha = 0.75f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                val title = when (activeTab) {
                    HangarTab.AIRCRAFT -> "HANGAR • SELECCIÓN DE AERONAVE"
                    HangarTab.MISSIONS -> "MISIONES EN HAITÍ"
                    HangarTab.AIRPORTS -> "PLANIFICADOR DE AEROPUERTOS (8 PISTAS)"
                    HangarTab.SETTINGS -> "CONFIGURACIÓN DE SIMULADOR"
                    HangarTab.STATS -> "ESTADÍSTICAS Y BITÁCORA DE PILOTO"
                    HangarTab.NONE -> ""
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = AviationAmber
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("close_hangar_modal")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar panel", tint = TextPrimary)
                }
            }

            Spacer(Modifier.height(8.dp))

            Box(modifier = Modifier.weight(1f)) {
                when (activeTab) {
                    HangarTab.AIRCRAFT -> AircraftSelectionContent(
                        selectedAircraftId = selectedAircraftId,
                        onSelectAircraft = onSelectAircraft
                    )
                    HangarTab.MISSIONS -> MissionsSelectionContent(
                        selectedMission = selectedMission,
                        selectedAircraftId = selectedAircraftId,
                        completedIds = profile.completedMissionIds,
                        onSelectMission = { m ->
                            onSelectMission(m)
                            if (selectedAircraftId !in m.allowedAircraftIds) {
                                onSelectAircraft(m.allowedAircraftIds.first())
                            }
                        },
                        onLaunch = onLaunchFlight
                    )
                    HangarTab.AIRPORTS -> AirportPlannerContent(
                        currentMission = selectedMission,
                        onBuildCustomMission = { dep, arr ->
                            onSelectMission(MissionCatalog.buildCustomRoute(dep, arr))
                        },
                        onLaunch = onLaunchFlight
                    )
                    HangarTab.SETTINGS -> SettingsContent(
                        profile = profile,
                        onUpdateGraphics = onUpdateGraphics,
                        onUpdateSensitivity = onUpdateSensitivity,
                        onUpdateInvertPitch = onUpdateInvertPitch,
                        onUpdateVolume = onUpdateVolume,
                        onUpdateMuted = onUpdateMuted,
                        onUpdateDiagnostics = onUpdateDiagnostics
                    )
                    HangarTab.STATS -> StatsContent(profile = profile)
                    HangarTab.NONE -> Unit
                }
            }
        }
    }
}

@Composable
private fun AircraftSelectionContent(
    selectedAircraftId: Int,
    onSelectAircraft: (Int) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(AircraftCatalog.all) { spec ->
            val selected = spec.id == selectedAircraftId
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) AviationOrange.copy(alpha = 0.18f) else CardNavy)
                    .border(
                        width = if (selected) 1.6.dp else 1.dp,
                        color = if (selected) AviationOrange else BezelBorder,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelectAircraft(spec.id) }
                    .testTag("select_aircraft_${spec.id}")
                    .padding(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = spec.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = TelemetryCyan
                    )
                    Text(
                        text = spec.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = spec.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SpecChip("CRUCERO", "${spec.cruiseSpeedKnots.toInt()} kt")
                        SpecChip("PÉRDIDA", "${spec.stallSpeedKnots.toInt()} kt")
                        SpecChip("MASA", "${(spec.massKg / 1000f).let { String.format("%.1f t", it) }}")
                        SpecChip("TREN", if (spec.retractableGear) "Retráctil" else "Fijo")
                    }
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Seleccionado",
                        tint = AviationOrange
                    )
                }
            }
        }
    }
}

@Composable
private fun SpecChip(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TelemetryCyan, fontSize = 8.sp)
        Text(value, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
    }
}

@Composable
private fun MissionsSelectionContent(
    selectedMission: HaitiMission,
    selectedAircraftId: Int,
    completedIds: Set<String>,
    onSelectMission: (HaitiMission) -> Unit,
    onLaunch: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(MissionCatalog.all) { mission ->
            val selected = mission.id == selectedMission.id
            val done = mission.id in completedIds
            val aircraftAllowed = selectedAircraftId in mission.allowedAircraftIds
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) AviationOrange.copy(alpha = 0.18f) else CardNavy)
                    .border(
                        width = if (selected) 1.6.dp else 1.dp,
                        color = if (selected) AviationOrange else BezelBorder,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelectMission(mission) }
                    .testTag("select_mission_${mission.id}")
                    .padding(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(mission.type.labelEs, style = MaterialTheme.typography.labelSmall, color = TelemetryCyan)
                        Text("• ${mission.xpReward} XP", style = MaterialTheme.typography.labelSmall, color = AviationAmber)
                        if (done) {
                            Text("✓ COMPLETADA", style = MaterialTheme.typography.labelSmall, color = RadarEmerald)
                        }
                    }
                    Text(mission.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        "${mission.departure.city} (${mission.departureIcao}) → ${mission.arrival.city} (${mission.arrivalIcao}) • ${(mission.directDistanceMeters / 1000f).toInt()} km",
                        style = MaterialTheme.typography.labelMedium,
                        color = AviationAmber
                    )
                    Text(mission.objectiveSummary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    val allowedNames = mission.allowedAircraftIds.joinToString(", ") { AircraftCatalog.byId(it).shortName }
                    Text(
                        text = if (aircraftAllowed) "Aeronaves: $allowedNames" else "Cambia a: $allowedNames",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (aircraftAllowed) TextSecondary else AviationOrange
                    )
                }
                if (selected) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(AviationOrange)
                            .clickable(onClick = onLaunch)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.FlightTakeoff, contentDescription = null, tint = DeepCockpitNavy)
                            Spacer(Modifier.width(4.dp))
                            Text("VOLAR", style = MaterialTheme.typography.titleMedium, color = DeepCockpitNavy)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AirportPlannerContent(
    currentMission: HaitiMission,
    onBuildCustomMission: (String, String) -> Unit,
    onLaunch: () -> Unit
) {
    var depIcao by remember(currentMission.departureIcao) { mutableStateOf(currentMission.departureIcao) }
    var arrIcao by remember(currentMission.arrivalIcao) { mutableStateOf(currentMission.arrivalIcao) }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(1.2f)) {
            Text("SALIDA Y DESTINO EN HAITÍ", style = MaterialTheme.typography.labelMedium, color = TelemetryCyan)
            Spacer(Modifier.height(6.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                items(HaitiGeography.airports) { ap ->
                    val isDep = ap.icao == depIcao
                    val isArr = ap.icao == arrIcao
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardNavy)
                            .border(1.dp, if (isDep || isArr) AviationOrange else BezelBorder, RoundedCornerShape(10.dp))
                            .padding(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${ap.icao} • ${ap.city}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("Pista ${ap.runwayName} (${ap.runwayLengthMeters.toInt()}m) • Elev ${ap.elevationMeters.toInt()}m", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AirportRolePill("SALIDA", isDep, TelemetryCyan) {
                                depIcao = ap.icao
                                onBuildCustomMission(depIcao, arrIcao)
                            }
                            AirportRolePill("DESTINO", isArr, AviationOrange) {
                                arrIcao = ap.icao
                                onBuildCustomMission(depIcao, arrIcao)
                            }
                        }
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(0.9f)
                .fillMaxHeight()
        ) {
            HaitiNavigationRadar(
                mission = currentMission,
                aircraftWorldX = currentMission.departure.worldX,
                aircraftWorldZ = currentMission.departure.worldZ,
                aircraftHeadingDeg = currentMission.departure.runwayHeadingDeg,
                activeWaypointIndex = 0,
                circular = false,
                showAllLabels = true,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, BezelBorder, RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.height(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AviationOrange)
                    .clickable(onClick = onLaunch)
                    .padding(vertical = 10.dp)
            ) {
                Text(
                    "DESPEGAR $depIcao → $arrIcao",
                    style = MaterialTheme.typography.titleMedium,
                    color = DeepCockpitNavy
                )
            }
        }
    }
}

@Composable
private fun AirportRolePill(text: String, active: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) color else PanelNavy)
            .border(1.dp, color, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = if (active) DeepCockpitNavy else color)
    }
}

@Composable
private fun SettingsContent(
    profile: PilotProfileState,
    onUpdateGraphics: (GraphicsQuality) -> Unit,
    onUpdateSensitivity: (Float) -> Unit,
    onUpdateInvertPitch: (Boolean) -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onUpdateMuted: (Boolean) -> Unit,
    onUpdateDiagnostics: (Boolean) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("PERFIL GRÁFICO (OPTIMIZACIÓN RAM)", style = MaterialTheme.typography.labelMedium, color = TelemetryCyan)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GraphicsQuality.entries.forEach { q ->
                    val active = q == profile.graphicsQuality
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) AviationOrange.copy(alpha = 0.25f) else CardNavy)
                            .border(1.4.dp, if (active) AviationOrange else BezelBorder, RoundedCornerShape(10.dp))
                            .clickable { onUpdateGraphics(q) }
                            .testTag("quality_${q.name}")
                            .padding(8.dp)
                    ) {
                        Text(q.labelEs, style = MaterialTheme.typography.labelMedium, color = if (active) AviationAmber else TextPrimary)
                    }
                }
            }
        }

        item {
            Column {
                Text(
                    "SENSIBILIDAD DE JOYSTICK: ${String.format("%.1fx", profile.controlSensitivity)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TelemetryCyan
                )
                Slider(
                    value = profile.controlSensitivity,
                    onValueChange = onUpdateSensitivity,
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(thumbColor = AviationOrange, activeTrackColor = AviationOrange)
                )
            }
        }

        item {
            Column {
                Text(
                    "VOLUMEN DE MOTOR Y CABINA: ${(profile.audioVolume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = TelemetryCyan
                )
                Slider(
                    value = profile.audioVolume,
                    onValueChange = onUpdateVolume,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = AviationOrange, activeTrackColor = AviationOrange)
                )
            }
        }

        item {
            SettingToggleRow("Invertir eje vertical (cabeceo)", profile.invertPitch, onUpdateInvertPitch)
        }
        item {
            SettingToggleRow("Silenciar audio de vuelo", profile.audioMuted, onUpdateMuted)
        }
        item {
            SettingToggleRow("Mostrar telemetría FPS / RAM en HUD", profile.showDiagnostics, onUpdateDiagnostics)
        }
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardNavy)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = DeepCockpitNavy, checkedTrackColor = AviationOrange)
        )
    }
}

@Composable
private fun StatsContent(profile: PilotProfileState) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard("NIVEL DE PILOTO", "Nivel ${profile.pilotLevel}", "${profile.pilotXp} XP total", AviationOrange, Modifier.weight(1f))
            StatCard("MISIONES", "${profile.missionsCompletedCount}", "${profile.completedMissionIds.size} únicas", RadarEmerald, Modifier.weight(1f))
            StatCard("ATERRIZAJES", "${profile.totalLandings}", "de ${profile.totalFlights} vuelos", TelemetryCyan, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard("DISTANCIA TOTAL", String.format("%.1f km", profile.totalDistanceKm), "Espacio aéreo de Haití", TelemetryCyan, Modifier.weight(1f))
            val mins = profile.totalFlightSeconds / 60
            val secs = profile.totalFlightSeconds % 60
            StatCard("TIEMPO DE VUELO", "${mins}m ${secs}s", "Simulación activa", TextPrimary, Modifier.weight(1f))
            StatCard("MEJOR TOQUE", "${profile.bestLandingScore} / 100", "Puntuación máxima", AviationAmber, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, sub: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CardNavy)
            .border(1.dp, BezelBorder, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = TelemetryCyan)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = accent)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}
