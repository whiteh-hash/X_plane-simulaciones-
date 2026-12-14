package com.example.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.FlightAudioEngine
import com.example.data.GraphicsQuality
import com.example.data.HaitiMission
import com.example.data.PilotPreferencesRepository
import com.example.data.PilotProfileState
import com.example.simulation.FlightSimulation
import com.example.simulation.SoundEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val simulation = FlightSimulation()
    val audioEngine = FlightAudioEngine()
    private val prefsRepo = PilotPreferencesRepository(application)

    val profileState: StateFlow<PilotProfileState> = prefsRepo.profileFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, PilotProfileState())

    private val _isInFlight = MutableStateFlow(false)
    val isInFlight: StateFlow<Boolean> = _isInFlight.asStateFlow()

    private var recordedOutcomeForRun = false
    private var lastHapticSeq = 0L

    init {
        viewModelScope.launch {
            simulation.hudState.collect { snap ->
                audioEngine.updateFromSnapshot(snap, !_isInFlight.value)
                if (snap.soundEventSeq != lastHapticSeq) {
                    lastHapticSeq = snap.soundEventSeq
                    if (snap.lastSoundEvent == SoundEvent.TOUCHDOWN || snap.lastSoundEvent == SoundEvent.CRASH_IMPACT) {
                        triggerHapticPulse(snap.lastSoundEvent == SoundEvent.CRASH_IMPACT)
                    }
                }
                if (_isInFlight.value && !recordedOutcomeForRun && (snap.missionComplete || snap.crash)) {
                    recordedOutcomeForRun = true
                    val xp = if (snap.missionComplete) snap.mission.xpReward else 25
                    prefsRepo.recordFlightResult(
                        missionId = snap.mission.id,
                        completed = snap.missionComplete,
                        landedSafely = snap.missionComplete || (!snap.crash && snap.landingScore > 0),
                        landingScore = snap.landingScore,
                        distanceKm = snap.distanceFlownKm,
                        flightSeconds = snap.flightSeconds.toInt(),
                        xpEarned = xp
                    )
                }
            }
        }
        viewModelScope.launch {
            profileState.collect { prof ->
                audioEngine.setVolume(prof.audioVolume, prof.audioMuted)
            }
        }
    }

    fun startFlight() {
        recordedOutcomeForRun = false
        simulation.inHangarMode = false
        simulation.resetFlight(simulation.selectedAircraftId, simulation.currentMission)
        _isInFlight.value = true
        audioEngine.start()
        audioEngine.resume()
    }

    fun returnToHangar() {
        _isInFlight.value = false
        simulation.inHangarMode = true
        simulation.paused = false
        simulation.resetFlight(simulation.selectedAircraftId, simulation.currentMission)
        recordedOutcomeForRun = false
    }

    fun restartFlight() {
        recordedOutcomeForRun = false
        simulation.inHangarMode = false
        simulation.resetFlight(simulation.selectedAircraftId, simulation.currentMission)
        audioEngine.resume()
    }

    fun selectAircraft(id: Int) {
        simulation.selectAircraft(id)
    }

    fun selectMission(mission: HaitiMission) {
        simulation.selectMission(mission)
    }

    fun orbitCamera(dx: Float, dy: Float) {
        simulation.orbitYawOffsetDeg = (simulation.orbitYawOffsetDeg + dx * 0.25f) % 360f
        simulation.orbitPitchOffsetDeg = (simulation.orbitPitchOffsetDeg + dy * 0.18f).coerceIn(2f, 65f)
    }

    fun updateGraphicsQuality(quality: GraphicsQuality) {
        viewModelScope.launch { prefsRepo.updateSettings(graphicsQuality = quality) }
    }

    fun updateSensitivity(value: Float) {
        viewModelScope.launch { prefsRepo.updateSettings(sensitivity = value) }
    }

    fun updateInvertPitch(invert: Boolean) {
        viewModelScope.launch { prefsRepo.updateSettings(invertPitch = invert) }
    }

    fun updateAudioVolume(vol: Float) {
        viewModelScope.launch { prefsRepo.updateSettings(audioVolume = vol) }
    }

    fun updateAudioMuted(muted: Boolean) {
        viewModelScope.launch { prefsRepo.updateSettings(audioMuted = muted) }
    }

    fun updateDiagnostics(show: Boolean) {
        viewModelScope.launch { prefsRepo.updateSettings(showDiagnostics = show) }
    }

    fun onAppResume() {
        audioEngine.start()
        audioEngine.resume()
    }

    fun onAppPause() {
        audioEngine.pause()
    }

    override fun onCleared() {
        audioEngine.release()
        super.onCleared()
    }

    private fun triggerHapticPulse(heavy: Boolean) {
        try {
            val ctx = getApplication<Application>()
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ms = if (heavy) 160L else 55L
                val amp = if (heavy) VibrationEffect.DEFAULT_AMPLITUDE else 95
                vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (heavy) 160L else 55L)
            }
        } catch (_: Throwable) {}
    }
}
