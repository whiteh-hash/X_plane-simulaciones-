package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class GraphicsQuality(val labelEs: String, val maxTextureDim: Int, val terrainGridHalfSize: Int, val cloudCount: Int, val resolutionScale: Float) {
    LOW("Bajo (2–3 GB RAM)", 512, 16, 12, 0.78f),
    MEDIUM("Medio (Equilibrado)", 1024, 22, 24, 0.90f),
    HIGH("Alto (Máxima fidelidad)", 2048, 28, 36, 1.0f)
}

data class PilotProfileState(
    val graphicsQuality: GraphicsQuality = GraphicsQuality.MEDIUM,
    val controlSensitivity: Float = 1.0f,
    val invertPitch: Boolean = false,
    val audioVolume: Float = 0.85f,
    val audioMuted: Boolean = false,
    val showDiagnostics: Boolean = false,
    val pilotXp: Int = 0,
    val totalFlights: Int = 0,
    val totalLandings: Int = 0,
    val missionsCompletedCount: Int = 0,
    val totalDistanceKm: Float = 0f,
    val totalFlightSeconds: Int = 0,
    val bestLandingScore: Int = 0,
    val completedMissionIds: Set<String> = emptySet()
) {
    val pilotLevel: Int get() = 1 + (pilotXp / 1000)
    val levelProgressXp: Int get() = pilotXp % 1000
}

private val Context.pilotDataStore: DataStore<Preferences> by preferencesDataStore(name = "vertil_flight_prefs")

class PilotPreferencesRepository(private val context: Context) {
    private object Keys {
        val GRAPHICS_QUALITY = intPreferencesKey("graphics_quality")
        val SENSITIVITY = floatPreferencesKey("control_sensitivity")
        val INVERT_PITCH = booleanPreferencesKey("invert_pitch")
        val AUDIO_VOLUME = floatPreferencesKey("audio_volume")
        val AUDIO_MUTED = booleanPreferencesKey("audio_muted")
        val SHOW_DIAGNOSTICS = booleanPreferencesKey("show_diagnostics")
        val PILOT_XP = intPreferencesKey("pilot_xp")
        val TOTAL_FLIGHTS = intPreferencesKey("total_flights")
        val TOTAL_LANDINGS = intPreferencesKey("total_landings")
        val MISSIONS_COMPLETED = intPreferencesKey("missions_completed")
        val TOTAL_DISTANCE_KM = floatPreferencesKey("total_distance_km")
        val TOTAL_FLIGHT_SECONDS = intPreferencesKey("total_flight_seconds")
        val BEST_LANDING_SCORE = intPreferencesKey("best_landing_score")
        val COMPLETED_MISSION_IDS = stringSetPreferencesKey("completed_mission_ids")
    }

    val profileFlow: Flow<PilotProfileState> = context.pilotDataStore.data.map { prefs ->
        val qIdx = (prefs[Keys.GRAPHICS_QUALITY] ?: GraphicsQuality.MEDIUM.ordinal)
            .coerceIn(0, GraphicsQuality.entries.lastIndex)
        PilotProfileState(
            graphicsQuality = GraphicsQuality.entries[qIdx],
            controlSensitivity = (prefs[Keys.SENSITIVITY] ?: 1.0f).coerceIn(0.4f, 2.0f),
            invertPitch = prefs[Keys.INVERT_PITCH] ?: false,
            audioVolume = (prefs[Keys.AUDIO_VOLUME] ?: 0.85f).coerceIn(0f, 1f),
            audioMuted = prefs[Keys.AUDIO_MUTED] ?: false,
            showDiagnostics = prefs[Keys.SHOW_DIAGNOSTICS] ?: false,
            pilotXp = prefs[Keys.PILOT_XP] ?: 0,
            totalFlights = prefs[Keys.TOTAL_FLIGHTS] ?: 0,
            totalLandings = prefs[Keys.TOTAL_LANDINGS] ?: 0,
            missionsCompletedCount = prefs[Keys.MISSIONS_COMPLETED] ?: 0,
            totalDistanceKm = prefs[Keys.TOTAL_DISTANCE_KM] ?: 0f,
            totalFlightSeconds = prefs[Keys.TOTAL_FLIGHT_SECONDS] ?: 0,
            bestLandingScore = prefs[Keys.BEST_LANDING_SCORE] ?: 0,
            completedMissionIds = prefs[Keys.COMPLETED_MISSION_IDS] ?: emptySet()
        )
    }

    suspend fun updateSettings(
        graphicsQuality: GraphicsQuality? = null,
        sensitivity: Float? = null,
        invertPitch: Boolean? = null,
        audioVolume: Float? = null,
        audioMuted: Boolean? = null,
        showDiagnostics: Boolean? = null
    ) {
        context.pilotDataStore.edit { prefs ->
            graphicsQuality?.let { prefs[Keys.GRAPHICS_QUALITY] = it.ordinal }
            sensitivity?.let { prefs[Keys.SENSITIVITY] = it.coerceIn(0.4f, 2.0f) }
            invertPitch?.let { prefs[Keys.INVERT_PITCH] = it }
            audioVolume?.let { prefs[Keys.AUDIO_VOLUME] = it.coerceIn(0f, 1f) }
            audioMuted?.let { prefs[Keys.AUDIO_MUTED] = it }
            showDiagnostics?.let { prefs[Keys.SHOW_DIAGNOSTICS] = it }
        }
    }

    suspend fun recordFlightResult(
        missionId: String,
        completed: Boolean,
        landedSafely: Boolean,
        landingScore: Int,
        distanceKm: Float,
        flightSeconds: Int,
        xpEarned: Int
    ) {
        context.pilotDataStore.edit { prefs ->
            prefs[Keys.TOTAL_FLIGHTS] = (prefs[Keys.TOTAL_FLIGHTS] ?: 0) + 1
            if (landedSafely) {
                prefs[Keys.TOTAL_LANDINGS] = (prefs[Keys.TOTAL_LANDINGS] ?: 0) + 1
                val prevBest = prefs[Keys.BEST_LANDING_SCORE] ?: 0
                if (landingScore > prevBest) prefs[Keys.BEST_LANDING_SCORE] = landingScore
            }
            if (completed) {
                prefs[Keys.MISSIONS_COMPLETED] = (prefs[Keys.MISSIONS_COMPLETED] ?: 0) + 1
                val ids = (prefs[Keys.COMPLETED_MISSION_IDS] ?: emptySet()).toMutableSet()
                ids.add(missionId)
                prefs[Keys.COMPLETED_MISSION_IDS] = ids
            }
            prefs[Keys.PILOT_XP] = (prefs[Keys.PILOT_XP] ?: 0) + xpEarned
            prefs[Keys.TOTAL_DISTANCE_KM] = (prefs[Keys.TOTAL_DISTANCE_KM] ?: 0f) + distanceKm
            prefs[Keys.TOTAL_FLIGHT_SECONDS] = (prefs[Keys.TOTAL_FLIGHT_SECONDS] ?: 0) + flightSeconds
        }
    }
}
