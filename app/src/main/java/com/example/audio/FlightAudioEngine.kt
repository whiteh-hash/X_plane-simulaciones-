package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.data.EngineType
import com.example.simulation.FlightHudSnapshot
import com.example.simulation.SoundEvent
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Real-time procedural DSP flight audio engine (100% locally synthesized, zero external assets).
 *
 * Synthesizes:
 * - Engine acoustics tailored to Single Piston, Twin Piston, Regional Jet, and Turbofan Jet.
 * - Airspeed wind rush, runway tire roll, and subtle airport breeze ambience.
 * - Mechanical one-shots: landing gear hydraulics, flap motor, touchdown thud, waypoint/mission chimes.
 * - Cockpit alerts: stall horn, overspeed clacker, gear-up warning.
 */
class FlightAudioEngine {

    private val sampleRate = 22050
    private val chunkSamples = 1024

    @Volatile private var running = false
    @Volatile private var paused = true
    @Volatile private var masterVolume = 0.85f
    @Volatile private var muted = false

    @Volatile private var engineType = EngineType.COMMERCIAL_JET
    @Volatile private var throttleNorm = 0f
    @Volatile private var iasKnots = 0f
    @Volatile private var gsKnots = 0f
    @Volatile private var onGround = true
    @Volatile private var stallAlert = false
    @Volatile private var overspeedAlert = false
    @Volatile private var gearAlert = false
    @Volatile private var inHangar = true

    @Volatile private var pendingGearTimer = 0f
    @Volatile private var pendingFlapTimer = 0f
    @Volatile private var pendingTouchdownTimer = 0f
    @Volatile private var pendingChimeTimer = 0f
    @Volatile private var pendingCrashTimer = 0f
    private var lastEventSeq = 0L

    private var track: AudioTrack? = null
    private var audioThread: Thread? = null

    fun setVolume(volume: Float, isMuted: Boolean) {
        masterVolume = volume.coerceIn(0f, 1f)
        muted = isMuted
    }

    fun updateFromSnapshot(snapshot: FlightHudSnapshot, isInHangar: Boolean) {
        engineType = snapshot.aircraft.engineType
        throttleNorm = (snapshot.enginePercent / 100f).coerceIn(0f, 1f)
        iasKnots = snapshot.iasKnots
        gsKnots = snapshot.groundSpeedKnots
        onGround = snapshot.onGround
        inHangar = isInHangar
        stallAlert = !isInHangar && snapshot.stallWarning
        overspeedAlert = !isInHangar && snapshot.overspeedWarning
        gearAlert = !isInHangar && snapshot.gearWarning

        if (snapshot.soundEventSeq != lastEventSeq) {
            lastEventSeq = snapshot.soundEventSeq
            when (snapshot.lastSoundEvent) {
                SoundEvent.GEAR_TOGGLE -> pendingGearTimer = 0.55f
                SoundEvent.FLAP_CHANGE -> pendingFlapTimer = 0.35f
                SoundEvent.TOUCHDOWN -> pendingTouchdownTimer = 0.45f
                SoundEvent.WAYPOINT_CAPTURED, SoundEvent.MISSION_SUCCESS -> pendingChimeTimer = 0.60f
                SoundEvent.CRASH_IMPACT -> pendingCrashTimer = 0.80f
                SoundEvent.NONE -> Unit
            }
        }
    }

    fun start() {
        if (running) {
            paused = false
            return
        }
        running = true
        paused = false
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(chunkSamples * 4)

        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { it.play() }

            audioThread = Thread(::renderLoop, "VertilFlightAudio").apply {
                priority = Thread.NORM_PRIORITY
                start()
            }
        } catch (_: Throwable) {
            running = false
            track?.release()
            track = null
        }
    }

    fun pause() {
        paused = true
        try {
            if (track?.playState == AudioTrack.PLAYSTATE_PLAYING) track?.pause()
        } catch (_: Exception) {}
    }

    fun resume() {
        paused = false
        try {
            if (running && track?.playState != AudioTrack.PLAYSTATE_PLAYING) track?.play()
        } catch (_: Exception) {}
    }

    fun release() {
        running = false
        paused = true
        try {
            audioThread?.join(250)
        } catch (_: InterruptedException) {}
        audioThread = null
        try {
            track?.stop()
        } catch (_: Exception) {}
        try {
            track?.release()
        } catch (_: Exception) {}
        track = null
    }

    private fun renderLoop() {
        val pcm = ShortArray(chunkSamples)
        var phase1 = 0.0
        var phase2 = 0.0
        var phaseTurbulence = 0.0
        var phaseAlert = 0.0
        var lpfNoise = 0f
        var lpfRumble = 0f
        var alertClock = 0f
        val rng = Random(7711)
        val dtSample = 1.0 / sampleRate

        while (running) {
            if (paused || muted || masterVolume <= 0.01f) {
                try {
                    Thread.sleep(35)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }

            val vol = masterVolume * (if (inHangar) 0.24f else 0.72f)
            val thr = if (inHangar) 0.08f else throttleNorm
            val speedNorm = (iasKnots / 320f).coerceIn(0f, 1.4f)
            val rollNorm = if (onGround) (gsKnots / 90f).coerceIn(0f, 1f) else 0f

            for (i in pcm.indices) {
                val white = rng.nextFloat() * 2f - 1f
                lpfNoise = lpfNoise * 0.88f + white * 0.12f
                lpfRumble = lpfRumble * 0.965f + white * 0.035f

                // 1. Engine sound layer
                val engineSample: Double = when (engineType) {
                    EngineType.SINGLE_PISTON -> {
                        val freq = 34.0 + thr * 68.0
                        phase1 = (phase1 + freq * dtSample) % 1.0
                        val p = phase1 * 2.0 * PI
                        (sin(p) * 0.45 + sin(p * 2.0) * 0.25 + sin(p * 3.0) * 0.14) * (0.35 + 0.65 * thr)
                    }
                    EngineType.TWIN_PISTON -> {
                        val f1 = 38.0 + thr * 64.0
                        val f2 = f1 * 1.018 // twin-prop acoustic phasing beat
                        phase1 = (phase1 + f1 * dtSample) % 1.0
                        phase2 = (phase2 + f2 * dtSample) % 1.0
                        val s1 = sin(phase1 * 2.0 * PI) * 0.35 + sin(phase1 * 4.0 * PI) * 0.18
                        val s2 = sin(phase2 * 2.0 * PI) * 0.35 + sin(phase2 * 4.0 * PI) * 0.18
                        (s1 + s2) * (0.35 + 0.65 * thr)
                    }
                    EngineType.REGIONAL_JET, EngineType.COMMERCIAL_JET -> {
                        val whineFreq = 260.0 + thr * 680.0
                        phase1 = (phase1 + whineFreq * dtSample) % 1.0
                        val whine = sin(phase1 * 2.0 * PI) * (0.04 + 0.13 * thr)
                        val jetRoar = lpfRumble * (0.25 + 1.35 * thr * thr)
                        whine + jetRoar
                    }
                }

                // 2. Aerodynamic airflow + airport breeze + runway roll rumble
                phaseTurbulence = (phaseTurbulence + 0.45 * dtSample) % 1.0
                val breezeMod = 0.7 + 0.3 * sin(phaseTurbulence * 2.0 * PI)
                val windSound = lpfNoise * (0.05 * breezeMod + 0.38 * speedNorm * speedNorm)
                val rollSound = if (onGround && gsKnots > 4f) lpfRumble * (0.55 * rollNorm) else 0.0

                // 3. Transient one-shot effects
                var fx = 0.0
                if (pendingGearTimer > 0f) {
                    pendingGearTimer -= dtSample.toFloat()
                    phase2 = (phase2 + 118.0 * dtSample) % 1.0
                    fx += sin(phase2 * 2.0 * PI) * 0.25 + lpfRumble * 0.45
                }
                if (pendingFlapTimer > 0f) {
                    pendingFlapTimer -= dtSample.toFloat()
                    phase2 = (phase2 + 340.0 * dtSample) % 1.0
                    fx += sin(phase2 * 2.0 * PI) * 0.18
                }
                if (pendingTouchdownTimer > 0f) {
                    pendingTouchdownTimer -= dtSample.toFloat()
                    val decay = (pendingTouchdownTimer / 0.45f).toDouble()
                    fx += lpfRumble * 1.4 * decay + sin(phase1 * 4.0 * PI) * 0.22 * decay
                }
                if (pendingChimeTimer > 0f) {
                    pendingChimeTimer -= dtSample.toFloat()
                    val toneFreq = if (pendingChimeTimer > 0.30f) 660.0 else 880.0
                    phaseAlert = (phaseAlert + toneFreq * dtSample) % 1.0
                    fx += sin(phaseAlert * 2.0 * PI) * 0.28 * (pendingChimeTimer / 0.60f)
                }
                if (pendingCrashTimer > 0f) {
                    pendingCrashTimer -= dtSample.toFloat()
                    fx += lpfRumble * 1.8 * (pendingCrashTimer / 0.80f)
                }

                // 4. Cockpit warnings
                alertClock = (alertClock + dtSample.toFloat()) % 1.0f
                if (stallAlert && alertClock < 0.28f) {
                    phaseAlert = (phaseAlert + 520.0 * dtSample) % 1.0
                    fx += sin(phaseAlert * 2.0 * PI) * 0.24
                } else if (overspeedAlert && (alertClock % 0.25f) < 0.10f) {
                    phaseAlert = (phaseAlert + 1120.0 * dtSample) % 1.0
                    fx += sin(phaseAlert * 2.0 * PI) * 0.20
                } else if (gearAlert && alertClock < 0.40f) {
                    phaseAlert = (phaseAlert + 420.0 * dtSample) % 1.0
                    fx += sin(phaseAlert * 2.0 * PI) * 0.18
                }

                val mixed = ((engineSample * 0.55 + windSound + rollSound + fx) * vol)
                    .coerceIn(-0.95, 0.95)
                pcm[i] = (mixed * Short.MAX_VALUE).toInt().toShort()
            }

            try {
                track?.write(pcm, 0, pcm.size)
            } catch (_: Exception) {
                break
            }
        }
    }
}
