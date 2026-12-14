package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AircraftCatalog
import com.example.data.GraphicsQuality
import com.example.data.HaitiGeography
import com.example.data.HaitiMission
import com.example.data.PilotProfileState
import com.example.simulation.FlightHudSnapshot
import com.example.ui.components.HaitiNavigationRadar
import com.example.ui.theme.AviationAmber
import com.example.ui.theme.AviationOrange
import com.example.ui.theme.BezelBorder
import com.example.ui.theme.CardNavy
import com.example.ui.theme.DeepCockpitNavy
import com.example.ui.theme.PanelNavy
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Main Hangar & Mission Control screen overlaid on the live 3D OpenGL aircraft apron.
 *
 * Features:
 * - Touch-drag anywhere on the open 3D area to orbit and inspect the aircraft model.
 * - Collapsible bottom panel so the 3D viewport can occupy almost the entire screen.
 * - Dark cinematic glass UI with orange accents, Haiti radar widget, and 6 action tabs.
 */
@Composable
fun HangarScreen(
    snapshot: FlightHudSnapshot,
    profile: PilotProfileState,
    onOrbitDrag: (dx: Float, dy: Float) -> Unit,
    onSelectAircraft: (Int) -> Unit,
    onSelectMission: (HaitiMission) -> Unit,
    onUpdateGraphics: (GraphicsQuality) -> Unit,
    onUpdateSensitivity: (Float) -> Unit,
    onUpdateInvertPitch: (Boolean) -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onUpdateMuted: (Boolean) -> Unit,
    onUpdateDiagnostics: (Boolean) -> Unit,
    onStartFlight: () -> Unit
) {
    var bottomExpanded by remember { mutableStateOf(true) }
    var activeTab by remember { mutableStateOf(HangarTab.NONE) }
    var showRadarWidget by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onOrbitDrag(dragAmount.x, dragAmount.y)
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Subtle vignette so text remains crisp over bright sky without hiding the 3D scene
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize()
        ) {
            // TOP HEADER BAR
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Brand badge + Pilot XP Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(PanelNavy)
                            .border(1.dp, BezelBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_vertil_hero),
                            contentDescription = "Vertil Flight emblem",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, AviationOrange, RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "VERTIL FLIGHT",
                                style = MaterialTheme.typography.headlineSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "FLY • EXPLORE • DISCOVER",
                                style = MaterialTheme.typography.labelSmall,
                                color = AviationAmber
                            )
                        }
                    }

                    // Pilot Profile pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(PanelNavy)
                            .border(1.dp, BezelBorder, RoundedCornerShape(12.dp))
                            .clickable { activeTab = HangarTab.STATS }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(CardNavy)
                                .border(1.dp, TelemetryCyan, CircleShape)
                        ) {
                            Icon(Icons.Rounded.Person, contentDescription = null, tint = TelemetryCyan, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Pilot_Vertil • Nivel ${profile.pilotLevel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                            LinearProgressIndicator(
                                progress = { profile.levelProgressXp / 1000f },
                                color = AviationOrange,
                                trackColor = Color(0xFF1A314A),
                                modifier = Modifier
                                    .width(108.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                            Text(
                                text = "${profile.levelProgressXp} / 1,000 XP",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                fontSize = 8.sp
                            )
                        }
                    }
                }

                // Top-Right Weather + Radar Toggle + Settings + Stats
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(PanelNavy)
                            .border(1.dp, BezelBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null, tint = AviationAmber, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "28°C • Viento ${snapshot.windSpeedKnots.toInt()} kt ENE",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }

                    TopIconBtn(
                        icon = Icons.Rounded.Explore,
                        cd = "Mostrar u ocultar radar",
                        active = showRadarWidget,
                        tag = "toggle_radar_btn"
                    ) { showRadarWidget = !showRadarWidget }

                    TopIconBtn(
                        icon = Icons.Rounded.BarChart,
                        cd = "Estadísticas",
                        active = activeTab == HangarTab.STATS,
                        tag = "top_stats_btn"
                    ) { activeTab = if (activeTab == HangarTab.STATS) HangarTab.NONE else HangarTab.STATS }

                    TopIconBtn(
                        icon = Icons.Rounded.Settings,
                        cd = "Configuración",
                        active = activeTab == HangarTab.SETTINGS,
                        tag = "top_settings_btn"
                    ) { activeTab = if (activeTab == HangarTab.SETTINGS) HangarTab.NONE else HangarTab.SETTINGS }
                }
            }

            // MIDDLE ROW: Open 3D aircraft inspection space on left + Haiti Radar Widget on right
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                // Active aircraft & mission floating badge on left when panel is collapsed
                if (!bottomExpanded && activeTab == HangarTab.NONE) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xAA061426))
                            .border(1.dp, BezelBorder, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(snapshot.aircraft.name, style = MaterialTheme.typography.titleMedium, color = AviationAmber)
                        Text(
                            "Arrastra para girar 360° • ${snapshot.mission.departureIcao} → ${snapshot.mission.arrivalIcao}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                if (showRadarWidget && activeTab == HangarTab.NONE) {
                    val mission = snapshot.mission
                    val bearing = HaitiGeography.bearingDegrees(
                        mission.departure.worldX, mission.departure.worldZ,
                        mission.arrival.worldX, mission.arrival.worldZ
                    )
                    Column(
                        modifier = Modifier
                            .width(214.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(PanelNavy)
                            .border(1.2.dp, BezelBorder, RoundedCornerShape(14.dp))
                            .padding(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("NAVEGACIÓN • HAITÍ", style = MaterialTheme.typography.labelSmall, color = TelemetryCyan)
                            Text("${(mission.directDistanceMeters / 1000f).toInt()} KM", style = MaterialTheme.typography.labelSmall, color = AviationAmber)
                        }
                        Spacer(Modifier.height(4.dp))
                        HaitiNavigationRadar(
                            mission = mission,
                            aircraftWorldX = snapshot.worldX,
                            aircraftWorldZ = snapshot.worldZ,
                            aircraftHeadingDeg = snapshot.headingDeg,
                            activeWaypointIndex = 0,
                            circular = true,
                            showAllLabels = false,
                            modifier = Modifier
                                .size(142.dp)
                                .align(Alignment.CenterHorizontally)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${mission.departure.city} → ${mission.arrival.city} (${bearing.toInt()}°)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // BOTTOM COLLAPSIBLE HANGAR DECK
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Collapse / Expand Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(PanelNavy)
                        .border(1.dp, AviationOrange.copy(alpha = 0.65f), RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .clickable { bottomExpanded = !bottomExpanded }
                        .testTag("toggle_bottom_panel_btn")
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = if (bottomExpanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Alternar panel inferior",
                        tint = AviationAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (bottomExpanded) "OCULTAR PANEL (VISTA 3D COMPLETA)" else "MOSTRAR PANEL DE VUELO",
                        style = MaterialTheme.typography.labelSmall,
                        color = AviationAmber
                    )
                }

                AnimatedVisibility(
                    visible = bottomExpanded,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xD9051223))
                            .border(1.dp, BezelBorder, RoundedCornerShape(14.dp))
                            .padding(8.dp)
                    ) {
                        // 6 Action Cards row (matching reference image)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // 1. Primary Glowing Orange Launch Button
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1.25f)
                                    .height(64.dp)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(AviationOrange, Color(0xFFFF6D00))
                                        )
                                    )
                                    .border(1.6.dp, Color(0xFFFFCA7A), RoundedCornerShape(11.dp))
                                    .clickable(onClick = onStartFlight)
                                    .testTag("start_flight_button")
                                    .padding(horizontal = 10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = DeepCockpitNavy, modifier = Modifier.size(26.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Column {
                                        Text("INICIAR VUELO", style = MaterialTheme.typography.titleMedium, color = DeepCockpitNavy)
                                        Text(
                                            "${snapshot.mission.departureIcao} → ${snapshot.mission.arrivalIcao}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DeepCockpitNavy.copy(alpha = 0.85f),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            HangarActionTile(
                                title = "MISIONES",
                                subtitle = snapshot.mission.title,
                                icon = Icons.Rounded.FlightTakeoff,
                                active = activeTab == HangarTab.MISSIONS,
                                testTag = "tab_missions",
                                modifier = Modifier.weight(1f)
                            ) { activeTab = HangarTab.MISSIONS }

                            HangarActionTile(
                                title = "AVIONES",
                                subtitle = snapshot.aircraft.shortName,
                                icon = Icons.Rounded.AirplanemodeActive,
                                active = activeTab == HangarTab.AIRCRAFT,
                                testTag = "tab_aircraft",
                                modifier = Modifier.weight(1f)
                            ) { activeTab = HangarTab.AIRCRAFT }

                            HangarActionTile(
                                title = "AEROPUERTOS",
                                subtitle = "8 pistas Haití",
                                icon = Icons.Rounded.LocationOn,
                                active = activeTab == HangarTab.AIRPORTS,
                                testTag = "tab_airports",
                                modifier = Modifier.weight(1f)
                            ) { activeTab = HangarTab.AIRPORTS }

                            HangarActionTile(
                                title = "AJUSTES",
                                subtitle = profile.graphicsQuality.name,
                                icon = Icons.Rounded.Tune,
                                active = activeTab == HangarTab.SETTINGS,
                                testTag = "tab_settings",
                                modifier = Modifier.weight(0.9f)
                            ) { activeTab = HangarTab.SETTINGS }

                            HangarActionTile(
                                title = "ESTADÍSTICAS",
                                subtitle = "Nivel ${profile.pilotLevel}",
                                icon = Icons.Rounded.BarChart,
                                active = activeTab == HangarTab.STATS,
                                testTag = "tab_stats",
                                modifier = Modifier.weight(0.9f)
                            ) { activeTab = HangarTab.STATS }
                        }

                        // Quick Aircraft Strip + Haiti Tagline
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AircraftCatalog.all.forEach { spec ->
                                    val selected = spec.id == snapshot.aircraft.id
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) AviationOrange.copy(alpha = 0.22f) else CardNavy)
                                            .border(
                                                1.dp,
                                                if (selected) AviationOrange else BezelBorder,
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable { onSelectAircraft(spec.id) }
                                            .testTag("quick_aircraft_${spec.id}")
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = spec.shortName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) AviationAmber else TextPrimary
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Una experiencia de vuelo realista en el corazón de Haití",
                                style = MaterialTheme.typography.bodySmall,
                                color = AviationAmber.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Centered Modal Sheet when browsing Aircraft / Missions / Airports / Settings / Stats
        if (activeTab != HangarTab.NONE) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x88020812))
            ) {
                HangarModalSheet(
                    activeTab = activeTab,
                    selectedAircraftId = snapshot.aircraft.id,
                    selectedMission = snapshot.mission,
                    profile = profile,
                    onClose = { activeTab = HangarTab.NONE },
                    onSelectAircraft = onSelectAircraft,
                    onSelectMission = onSelectMission,
                    onUpdateGraphics = onUpdateGraphics,
                    onUpdateSensitivity = onUpdateSensitivity,
                    onUpdateInvertPitch = onUpdateInvertPitch,
                    onUpdateVolume = onUpdateVolume,
                    onUpdateMuted = onUpdateMuted,
                    onUpdateDiagnostics = onUpdateDiagnostics,
                    onLaunchFlight = {
                        activeTab = HangarTab.NONE
                        onStartFlight()
                    }
                )
            }
        }
    }
}

@Composable
private fun TopIconBtn(
    icon: ImageVector,
    cd: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) AviationOrange.copy(alpha = 0.25f) else PanelNavy)
            .border(1.dp, if (active) AviationOrange else BezelBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = cd, tint = if (active) AviationAmber else TextPrimary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun HangarActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    active: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(64.dp)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(11.dp))
            .background(if (active) AviationOrange.copy(alpha = 0.20f) else CardNavy)
            .border(1.2.dp, if (active) AviationOrange else BezelBorder, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = if (active) AviationAmber else TelemetryCyan, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
