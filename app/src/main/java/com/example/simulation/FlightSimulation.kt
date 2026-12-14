package com.example.simulation

import com.example.data.AircraftCatalog
import com.example.data.AircraftSpec
import com.example.data.HaitiAirport
import com.example.data.HaitiGeography
import com.example.data.HaitiMission
import com.example.data.MissionCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

enum class CameraMode(val labelEs: String) {
    CHASE("PERSECUCIÓN"),
    EXTERNAL_ORBIT("EXTERIOR"),
    SIDE("LATERAL"),
    TOP("SUPERIOR"),
    COCKPIT("CABINA")
}

enum class FlightPhase(val labelEs: String) {
    PARKED("EN PLATAFORMA"),
    TAKEOFF_ROLL("CARRERA DESPEGUE"),
    CLIMB("ASCENSO"),
    CRUISE("CRUCERO"),
    DESCENT("DESCENSO"),
    APPROACH("APROXIMACIÓN FINAL"),
    ROLLOUT("FRENADO EN PISTA"),
    STALL("ALERTA DE PÉRDIDA"),
    MISSION_COMPLETE("MISIÓN COMPLETADA"),
    CRASH("INCIDENTE DE VUELO")
}

data class FlightHudSnapshot(
    val aircraft: AircraftSpec = AircraftCatalog.all[0],
    val mission: HaitiMission = MissionCatalog.all[0],
    val worldX: Float = 0f,
    val worldY: Float = 0f,
    val worldZ: Float = 0f,
    val iasKnots: Float = 0f,
    val tasKnots: Float = 0f,
    val groundSpeedKnots: Float = 0f,
    val altitudeFeet: Float = 0f,
    val aglFeet: Float = 0f,
    val verticalSpeedFpm: Float = 0f,
    val headingDeg: Float = 100f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val aoaDeg: Float = 0f,
    val throttle: Float = 0f,
    val enginePercent: Int = 0,
    val flapSetting: Int = 1,
    val gearDown: Boolean = true,
    val brakesActive: Boolean = false,
    val fuelPercent: Float = 100f,
    val windSpeedKnots: Float = 10f,
    val windDirectionDeg: Float = 75f,
    val onGround: Boolean = true,
    val onRunway: Boolean = true,
    val paused: Boolean = false,
    val stallWarning: Boolean = false,
    val overspeedWarning: Boolean = false,
    val terrainWarning: Boolean = false,
    val gearWarning: Boolean = false,
    val phase: FlightPhase = FlightPhase.PARKED,
    val cameraMode: CameraMode = CameraMode.CHASE,
    val distanceToTargetKm: Float = 0f,
    val bearingToTargetDeg: Float = 0f,
    val targetLabel: String = "",
    val activeWaypointIndex: Int = 0,
    val totalWaypoints: Int = 0,
    val maxAltitudeReachedFeet: Float = 0f,
    val routeProgress: Float = 0f,
    val glideslopeDeviationDeg: Float = 0f,
    val localizerDeviationDeg: Float = 0f,
    val showIlsCues: Boolean = false,
    val landingScore: Int = 0,
    val touchdownSinkFpm: Float = 0f,
    val missionComplete: Boolean = false,
    val crash: Boolean = false,
    val outcomeReason: String = "",
    val flightSeconds: Float = 0f,
    val distanceFlownKm: Float = 0f,
    val renderFps: Int = 0,
    val frameTimeMs: Int = 0,
    val heapUsedMb: Int = 0,
    val modelDiagnostics: String = "",
    val lastSoundEvent: SoundEvent = SoundEvent.NONE,
    val soundEventSeq: Long = 0L
)

enum class SoundEvent {
    NONE,
    GEAR_TOGGLE,
    FLAP_CHANGE,
    TOUCHDOWN,
    WAYPOINT_CAPTURED,
    CRASH_IMPACT,
    MISSION_SUCCESS
}

/**
 * Fixed-timestep 3D aerodynamics and flight-state engine.
 *
 * Coordinate convention:
 * - World X: East (+), World Z: South (+) / North (-), World Y: Altitude MSL (+).
 * - Heading 0 deg = North (-Z), 90 deg = East (+X).
 *
 * Physical approximations (documented per spec):
 * - 3-DOF point-mass aerodynamics + decoupled pitch/roll/yaw rotational rates with longitudinal stability.
 * - Piecewise linear Cl(AoA) lift curve with stall drop-off above 15 deg AoA.
 * - Parabolic drag polar (Cd = Cd0 + k * Cl^2) + flap & gear drag increments.
 * - Exponential standard atmosphere rho(h) = 1.225 * exp(-h / 8500).
 * - Steady horizontal trade wind vector (10 kt @ 075 deg ENE) affecting ground track and GS.
 */
class FlightSimulation {

    companion object {
        const val FIXED_DT = 1f / 60f
        private const val GRAVITY = 9.81f
        private const val SEA_LEVEL_RHO = 1.225f
        private const val KNOTS_PER_MPS = 1.943844f
        private const val FEET_PER_METER = 3.28084f
        private const val FPM_PER_MPS = 196.8504f
    }

    // Player inputs (written from UI thread, read by simulation thread)
    @Volatile var stickPitchInput: Float = 0f      // -1 (nose down) .. +1 (nose up)
    @Volatile var stickRollInput: Float = 0f       // -1 (left wing down) .. +1 (right wing down)
    @Volatile var rudderYawInput: Float = 0f       // -1 (left) .. +1 (right)
    @Volatile var throttleInput: Float = 0f        // 0..1
    @Volatile var brakesActive: Boolean = false
    @Volatile var flapSetting: Int = 1             // 0..3
    @Volatile var gearDown: Boolean = true
    @Volatile var paused: Boolean = false
    @Volatile var inHangarMode: Boolean = true
    @Volatile var cameraMode: CameraMode = CameraMode.CHASE

    // Camera orbit offsets controlled by touch drag on screen
    @Volatile var orbitYawOffsetDeg: Float = 0f
    @Volatile var orbitPitchOffsetDeg: Float = 14f
    @Volatile var orbitZoomFactor: Float = 1.0f

    // Render pose & telemetry read directly by GL thread at 60fps
    @Volatile var selectedAircraftId: Int = 3
    @Volatile var currentMission: HaitiMission = MissionCatalog.all[0]
    @Volatile var worldX: Float = 0f
    @Volatile var worldY: Float = 37f
    @Volatile var worldZ: Float = 0f
    @Volatile var headingDeg: Float = 100f
    @Volatile var pitchRad: Float = 0f
    @Volatile var rollRad: Float = 0f
    @Volatile var propellerAngleDeg: Float = 0f
    @Volatile var renderFps: Int = 0
    @Volatile var frameTimeMs: Int = 0
    @Volatile var heapUsedMb: Int = 0
    @Volatile var modelDiagnostics: String = "Cargando modelos..."

    // Internal simulation state
    private var tasMps = 0f
    private var verticalSpeedMps = 0f
    private var spoolThrottle = 0f
    private var fuelLiters = 1000f
    private var onGround = true
    private var hasTakenOff = false
    private var groundElevMeters = 37f
    private var activeWaypointIndex = 0
    private var maxAltitudeReachedFeet = 0f
    private var flightSeconds = 0f
    private var distanceFlownMeters = 0f
    private var landingScore = 0
    private var touchdownSinkFpm = 0f
    private var missionComplete = false
    private var crash = false
    private var outcomeReason = ""
    private var windSpeedKnots = 10f
    private var windDirectionDeg = 75f
    private var accumulator = 0f
    private var snapshotTick = 0
    private var lastSoundEvent = SoundEvent.NONE
    private var soundEventSeq = 0L

    private val _hudState = MutableStateFlow(FlightHudSnapshot())
    val hudState: StateFlow<FlightHudSnapshot> = _hudState.asStateFlow()

    init {
        resetFlight(selectedAircraftId, MissionCatalog.all[0])
    }

    fun selectAircraft(aircraftId: Int) {
        selectedAircraftId = aircraftId.coerceIn(0, AircraftCatalog.all.lastIndex)
        if (inHangarMode) {
            resetFlight(selectedAircraftId, currentMission)
        }
    }

    fun selectMission(mission: HaitiMission) {
        currentMission = mission
        if (inHangarMode) {
            resetFlight(selectedAircraftId, mission)
        }
    }

    fun cycleCameraMode() {
        val modes = CameraMode.entries
        cameraMode = modes[(cameraMode.ordinal + 1) % modes.size]
        if (cameraMode == CameraMode.EXTERNAL_ORBIT) {
            orbitYawOffsetDeg = 28f
            orbitPitchOffsetDeg = 16f
        } else {
            orbitYawOffsetDeg = 0f
            orbitPitchOffsetDeg = 14f
        }
        publishSnapshot()
    }

    fun toggleGear() {
        val spec = AircraftCatalog.byId(selectedAircraftId)
        if (!spec.retractableGear) return
        gearDown = !gearDown
        emitSound(SoundEvent.GEAR_TOGGLE)
        publishSnapshot()
    }

    fun cycleFlaps() {
        flapSetting = (flapSetting + 1) % 4
        emitSound(SoundEvent.FLAP_CHANGE)
        publishSnapshot()
    }

    fun resetFlight(
        aircraftId: Int = selectedAircraftId,
        mission: HaitiMission = currentMission
    ) {
        selectedAircraftId = aircraftId.coerceIn(0, AircraftCatalog.all.lastIndex)
        currentMission = mission
        val spec = AircraftCatalog.byId(selectedAircraftId)
        val dep = mission.departure

        // Place aircraft near the departure end of the runway facing runway heading
        val rwyRad = Math.toRadians(dep.runwayHeadingDeg.toDouble())
        val fwdX = sin(rwyRad).toFloat()
        val fwdZ = -cos(rwyRad).toFloat()
        val backOffset = dep.runwayLengthMeters * 0.36f

        worldX = dep.worldX - fwdX * backOffset
        worldZ = dep.worldZ - fwdZ * backOffset
        groundElevMeters = HaitiGeography.terrainElevationMeters(worldX, worldZ)
        worldY = groundElevMeters

        headingDeg = dep.runwayHeadingDeg
        pitchRad = 0f
        rollRad = 0f
        tasMps = 0f
        verticalSpeedMps = 0f
        spoolThrottle = 0f
        fuelLiters = spec.fuelCapacityLiters

        stickPitchInput = 0f
        stickRollInput = 0f
        rudderYawInput = 0f
        throttleInput = 0f
        brakesActive = false
        flapSetting = 1
        gearDown = true
        paused = false

        onGround = true
        hasTakenOff = false
        activeWaypointIndex = 0
        maxAltitudeReachedFeet = worldY * FEET_PER_METER
        flightSeconds = 0f
        distanceFlownMeters = 0f
        landingScore = 0
        touchdownSinkFpm = 0f
        missionComplete = false
        crash = false
        outcomeReason = ""
        accumulator = 0f
        orbitYawOffsetDeg = 0f
        orbitPitchOffsetDeg = 14f
        orbitZoomFactor = 1.0f

        publishSnapshot()
    }

    /**
     * Advances simulation using a fixed 60 Hz step independent of frame rate.
     */
    fun stepFrame(frameDtSeconds: Float) {
        if (inHangarMode) {
            // Gently spin propeller at idle in hangar preview if desired, keep aircraft parked
            val dt = frameDtSeconds.coerceIn(0.001f, 0.05f)
            propellerAngleDeg = (propellerAngleDeg + 180f * dt) % 360f
            snapshotTick++
            if (snapshotTick % 6 == 0) publishSnapshot()
            return
        }
        if (paused || crash || missionComplete) {
            snapshotTick++
            if (snapshotTick % 10 == 0) publishSnapshot()
            return
        }

        val clampedFrameDt = frameDtSeconds.coerceIn(0.0005f, 0.1f)
        accumulator += clampedFrameDt
        var steps = 0
        while (accumulator >= FIXED_DT && steps < 6) {
            stepPhysics(FIXED_DT)
            accumulator -= FIXED_DT
            steps++
        }

        snapshotTick++
        if (snapshotTick % 2 == 0) {
            publishSnapshot()
        }
    }

    /**
     * Direct deterministic physics step (exposed for unit tests).
     */
    fun stepPhysics(dt: Float) {
        if (paused || crash || missionComplete) return

        val spec = AircraftCatalog.byId(selectedAircraftId)
        flightSeconds += dt

        // 1. Engine spooling & fuel consumption
        val targetThrottle = if (fuelLiters > 0f) throttleInput.coerceIn(0f, 1f) else 0f
        val spoolDelta = (targetThrottle - spoolThrottle)
        val maxSpoolStep = spec.spoolRatePerSec * dt
        spoolThrottle += spoolDelta.coerceIn(-maxSpoolStep, maxSpoolStep)

        if (fuelLiters > 0f) {
            val burn = spec.fuelBurnLitersPerSecFull * (0.08f + 0.92f * spoolThrottle) * dt
            fuelLiters = max(0f, fuelLiters - burn)
        }

        val propSpeedDegPerSec = 420f + spoolThrottle * 2400f
        propellerAngleDeg = (propellerAngleDeg + propSpeedDegPerSec * dt) % 360f

        // 2. Atmospheric density & airspeed
        val rho = SEA_LEVEL_RHO * exp(-max(0f, worldY) / 8500f)
        val iasMps = tasMps * sqrt(rho / SEA_LEVEL_RHO)
        val iasKnots = iasMps * KNOTS_PER_MPS
        val q = 0.5f * rho * tasMps * tasMps

        // 3. Control inputs & rotational attitude
        val pitchCmd = stickPitchInput.coerceIn(-1f, 1f)
        val rollCmd = stickRollInput.coerceIn(-1f, 1f)
        val yawCmd = rudderYawInput.coerceIn(-1f, 1f)

        val airAuthority = (iasKnots / (spec.stallSpeedKnots * 0.85f)).coerceIn(0.18f, 1.0f)

        // Flight path angle gamma
        val gammaRad = if (onGround || tasMps < 1.5f) {
            0f
        } else {
            atan2(verticalSpeedMps.toDouble(), max(1.0f, tasMps).toDouble()).toFloat()
        }

        // Pitch rate & ground rotation clamp
        val pitchRateRad = Math.toRadians(spec.pitchRateDegPerSec.toDouble()).toFloat()
        if (onGround) {
            val groundPitchTarget = if (iasKnots > spec.stallSpeedKnots * 0.72f && pitchCmd > 0f) {
                pitchCmd * Math.toRadians(13.0).toFloat()
            } else {
                0f
            }
            pitchRad += (groundPitchTarget - pitchRad) * min(1f, 6f * dt)
            rollRad += (0f - rollRad) * min(1f, 10f * dt)
        } else {
            pitchRad = (pitchRad + pitchCmd * pitchRateRad * airAuthority * dt)
                .coerceIn(Math.toRadians(-45.0).toFloat(), Math.toRadians(45.0).toFloat())
            // Gentle pitch return toward flight path when stick is released (longitudinal damping)
            if (abs(pitchCmd) < 0.05f) {
                val trimAlpha = Math.toRadians(2.2).toFloat()
                pitchRad += ((gammaRad + trimAlpha) - pitchRad) * min(1f, 0.75f * dt)
            }

            val rollRateRad = Math.toRadians(spec.rollRateDegPerSec.toDouble()).toFloat()
            rollRad = (rollRad + rollCmd * rollRateRad * airAuthority * dt)
                .coerceIn(Math.toRadians(-65.0).toFloat(), Math.toRadians(65.0).toFloat())
            if (abs(rollCmd) < 0.05f && abs(rollRad) < Math.toRadians(8.0).toFloat()) {
                rollRad *= (1f - 1.5f * dt).coerceAtLeast(0f)
            }
        }

        // 4. Angle of Attack (AoA) and aerodynamic forces
        val aoaRad = (pitchRad - gammaRad).coerceIn(
            Math.toRadians(-20.0).toFloat(),
            Math.toRadians(28.0).toFloat()
        )
        val aoaDeg = Math.toDegrees(aoaRad.toDouble()).toFloat()

        val flapClBonus = flapSetting.coerceIn(0, 3) * 0.22f
        val stallAoaDeg = 15.5f + flapSetting * 0.8f
        val linearCl = 0.28f + flapClBonus + 4.9f * aoaRad
        val cl = if (abs(aoaDeg) <= stallAoaDeg) {
            linearCl
        } else {
            // Post-stall lift drop-off
            val excess = (abs(aoaDeg) - stallAoaDeg) / 12f
            linearCl * (1f - 0.58f * excess.coerceIn(0f, 1f))
        }

        val liftN = q * spec.wingAreaM2 * cl
        val weightN = spec.massKg * GRAVITY

        val flapCd = flapSetting.coerceIn(0, 3) * 0.018f
        val gearCd = if (gearDown && spec.retractableGear) 0.024f else 0f
        val cd = spec.parasiteDragCd0 + spec.inducedDragK * cl * cl + flapCd + gearCd
        val dragN = q * spec.wingAreaM2 * cd

        val densityThrustFactor = (rho / SEA_LEVEL_RHO).let { sqrt(it) }
        val thrustN = spoolThrottle * spec.maxThrustN * densityThrustFactor

        // 5. Linear acceleration & velocities
        val nearestPair = HaitiGeography.nearestAirport(worldX, worldZ)
        val nearestAp = nearestPair.first
        val onRunwayNow = HaitiGeography.isOnRunway(worldX, worldZ, nearestAp)

        if (onGround) {
            val rollingCoeff = when {
                brakesActive && onRunwayNow -> 0.52f
                brakesActive -> 0.65f
                onRunwayNow -> 0.020f
                else -> 0.14f // rough grass/dirt off runway slows aircraft quickly
            }
            val frictionForce = weightN * rollingCoeff
            val netForwardForce = thrustN - dragN - frictionForce
            tasMps = max(0f, tasMps + (netForwardForce / spec.massKg) * dt)
            if (tasMps < 0.3f && spoolThrottle < 0.05f) tasMps = 0f

            verticalSpeedMps = 0f
            worldY = groundElevMeters

            // Liftoff condition: sufficient airspeed & positive lift exceeding weight
            val effectiveStallMps = (spec.stallSpeedKnots / KNOTS_PER_MPS) / (1f + flapSetting * 0.07f)
            if (tasMps >= effectiveStallMps * 0.96f &&
                (liftN >= weightN * 0.95f || (pitchRad > Math.toRadians(4.0) && tasMps >= effectiveStallMps * 1.04f))
            ) {
                onGround = false
                hasTakenOff = true
                verticalSpeedMps = max(1.8f, tasMps * sin(pitchRad.toDouble()).toFloat() * 0.55f)
                worldY += 0.35f
            }
        } else {
            val forwardNetForce = thrustN - dragN - weightN * sin(gammaRad.toDouble()).toFloat()
            val maxTasMps = (spec.maxSpeedKnots / KNOTS_PER_MPS) * 1.15f
            tasMps = (tasMps + (forwardNetForce / spec.massKg) * dt).coerceIn(8f, maxTasMps)

            val verticalLift = liftN * cos(rollRad.toDouble()).toFloat()
            // Pitch-to-flightpath coupling gives responsive climb/dive feel
            val verticalAccel = (verticalLift - weightN) / spec.massKg
            verticalSpeedMps = (verticalSpeedMps + verticalAccel * dt).coerceIn(-38f, 38f)

            // Stall nose-drop tendency when flying too slowly
            val stallSpeedNow = spec.stallSpeedKnots / (1f + flapSetting * 0.06f)
            if (iasKnots < stallSpeedNow || aoaDeg > stallAoaDeg) {
                pitchRad = max(pitchRad - 0.35f * dt, Math.toRadians(-22.0).toFloat())
            }
        }

        // 6. Heading & turn rate
        if (onGround) {
            val noseWheelRate = (yawCmd + rollCmd * 0.45f) * 28f * (tasMps / 14f).coerceIn(0f, 1f)
            headingDeg = ((headingDeg + noseWheelRate * dt) % 360f + 360f) % 360f
        } else {
            val bankTurnRadPerSec = (GRAVITY * tan(rollRad.toDouble()).toFloat()) / max(tasMps, 20f)
            val rudderTurnRadPerSec = yawCmd * 0.24f
            val totalTurnDegPerSec = Math.toDegrees((bankTurnRadPerSec + rudderTurnRadPerSec).toDouble()).toFloat()
            headingDeg = ((headingDeg + totalTurnDegPerSec * dt) % 360f + 360f) % 360f
        }

        // 7. World position integration (with steady Haitian wind vector)
        val hdgRad = Math.toRadians(headingDeg.toDouble())
        val airVelX = tasMps * cos(gammaRad.toDouble()).toFloat() * sin(hdgRad).toFloat()
        val airVelZ = -tasMps * cos(gammaRad.toDouble()).toFloat() * cos(hdgRad).toFloat()

        // Wind blows FROM windDirectionDeg -> velocity vector is opposite
        val windToRad = Math.toRadians(((windDirectionDeg + 180f) % 360f).toDouble())
        val windMps = if (onGround) 0f else windSpeedKnots / KNOTS_PER_MPS
        val windVelX = windMps * sin(windToRad).toFloat()
        val windVelZ = -windMps * cos(windToRad).toFloat()

        val groundVelX = airVelX + windVelX
        val groundVelZ = airVelZ + windVelZ
        val groundSpeedMps = hypot2(groundVelX, groundVelZ)

        worldX += groundVelX * dt
        worldZ += groundVelZ * dt
        if (!onGround) {
            distanceFlownMeters += groundSpeedMps * dt
            worldY += verticalSpeedMps * dt
        }

        // Clamp within wide Haiti airspace bounds (-220 km .. +220 km)
        worldX = worldX.coerceIn(-220_000f, 220_000f)
        worldZ = worldZ.coerceIn(-180_000f, 180_000f)

        groundElevMeters = HaitiGeography.terrainElevationMeters(worldX, worldZ)
        val altFeet = worldY * FEET_PER_METER
        if (altFeet > maxAltitudeReachedFeet) maxAltitudeReachedFeet = altFeet

        // 8. Waypoint capture check
        val waypoints = currentMission.waypoints
        if (!onGround && activeWaypointIndex < waypoints.size) {
            val wp = waypoints[activeWaypointIndex]
            val distToWp = HaitiGeography.distanceMeters(worldX, worldZ, wp.worldX, wp.worldZ)
            if (distToWp <= wp.captureRadiusMeters) {
                activeWaypointIndex++
                emitSound(SoundEvent.WAYPOINT_CAPTURED)
            }
        }

        // 9. Ground impact / Touchdown / Landing evaluation
        if (!onGround && worldY <= groundElevMeters + 0.12f && verticalSpeedMps <= 0.1f) {
            handleTouchdown(spec, iasKnots)
        }

        // Also check mission completion during rollout after touching down safely on destination runway
        if (onGround && hasTakenOff && !crash && !missionComplete) {
            val arr = currentMission.arrival
            val onArrivalRunway = HaitiGeography.isOnRunway(worldX, worldZ, arr, marginScale = 1.25f)
            val allWaypointsDone = activeWaypointIndex >= currentMission.waypoints.size
            val reachedCruiseAlt = maxAltitudeReachedFeet >= currentMission.minCruiseAltitudeFeet * 0.85f
            if (onArrivalRunway && allWaypointsDone && reachedCruiseAlt && (groundSpeedMps * KNOTS_PER_MPS) <= 38f) {
                missionComplete = true
                outcomeReason = "Aterrizaje exitoso en ${arr.city} (${arr.icao}) • Puntuación $landingScore/100"
                emitSound(SoundEvent.MISSION_SUCCESS)
            }
        }
    }

    private fun handleTouchdown(spec: AircraftSpec, iasKnots: Float) {
        val sinkFpm = abs(verticalSpeedMps) * FPM_PER_MPS
        touchdownSinkFpm = sinkFpm
        worldY = groundElevMeters
        verticalSpeedMps = 0f
        onGround = true

        val nearestAp = HaitiGeography.nearestAirport(worldX, worldZ).first
        val onRunway = HaitiGeography.isOnRunway(worldX, worldZ, nearestAp, marginScale = 1.25f)
        val overWater = groundElevMeters <= 0.5f
        val bankDeg = abs(Math.toDegrees(rollRad.toDouble()).toFloat())
        val gearSafe = gearDown || !spec.retractableGear

        val reasons = mutableListOf<String>()
        if (!gearSafe) reasons.add("sin tren de aterrizaje")
        if (sinkFpm > 680f) reasons.add("descenso muy brusco (${sinkFpm.toInt()} fpm)")
        if (bankDeg > 18f) reasons.add("inclinación excesiva (${bankDeg.toInt()}°)")
        if (iasKnots > spec.maxLandingSpeedKnots * 1.18f) reasons.add("velocidad excesiva (${iasKnots.toInt()} kt)")
        if (overWater) reasons.add("amerizaje en el mar")
        if (!onRunway && tasMps > 22f) reasons.add("impacto fuera de pista")

        if (reasons.isNotEmpty()) {
            crash = true
            landingScore = 0
            outcomeReason = "Incidente: " + reasons.joinToString(", ")
            emitSound(SoundEvent.CRASH_IMPACT)
        } else {
            val smoothnessScore = (100f - (sinkFpm / 7.5f)).coerceIn(25f, 100f)
            val speedPenalty = if (iasKnots > spec.maxLandingSpeedKnots) 15 else 0
            val runwayBonus = if (onRunway) 0 else -25
            landingScore = (smoothnessScore.toInt() - speedPenalty + runwayBonus).coerceIn(10, 100)
            emitSound(SoundEvent.TOUCHDOWN)

            val arr = currentMission.arrival
            val isDestination = HaitiGeography.isOnRunway(worldX, worldZ, arr, marginScale = 1.25f)
            if (!isDestination && hasTakenOff && HaitiGeography.distanceMeters(worldX, worldZ, arr.worldX, arr.worldZ) > 3000f) {
                // Landed safely at a non-destination airfield: let player keep rolling or take off again!
                outcomeReason = "Aterrizado en ${nearestAp.icao}. Despega hacia ${arr.icao} para completar la misión."
            }
        }
        pitchRad = 0f
        rollRad = 0f
    }

    private fun emitSound(event: SoundEvent) {
        lastSoundEvent = event
        soundEventSeq++
    }

    fun publishSnapshot() {
        val spec = AircraftCatalog.byId(selectedAircraftId)
        val mission = currentMission
        val rho = SEA_LEVEL_RHO * exp(-max(0f, worldY) / 8500f)
        val iasMps = tasMps * sqrt(rho / SEA_LEVEL_RHO)
        val iasKnots = iasMps * KNOTS_PER_MPS
        val tasKnots = tasMps * KNOTS_PER_MPS

        val hdgRad = Math.toRadians(headingDeg.toDouble())
        val windToRad = Math.toRadians(((windDirectionDeg + 180f) % 360f).toDouble())
        val windMps = if (onGround) 0f else windSpeedKnots / KNOTS_PER_MPS
        val gx = tasMps * sin(hdgRad).toFloat() + windMps * sin(windToRad).toFloat()
        val gz = -tasMps * cos(hdgRad).toFloat() - windMps * cos(windToRad).toFloat()
        val gsKnots = hypot2(gx, gz) * KNOTS_PER_MPS

        val gammaRad = if (onGround || tasMps < 1.5f) 0f else atan2(verticalSpeedMps.toDouble(), max(1f, tasMps).toDouble()).toFloat()
        val aoaDeg = Math.toDegrees((pitchRad - gammaRad).toDouble()).toFloat()

        val altFeet = worldY * FEET_PER_METER
        val aglMeters = max(0f, worldY - groundElevMeters)
        val aglFeet = aglMeters * FEET_PER_METER
        val vsFpm = verticalSpeedMps * FPM_PER_MPS

        val stallSpeedNow = spec.stallSpeedKnots / (1f + flapSetting * 0.06f)
        val stallWarning = !onGround && (iasKnots < stallSpeedNow * 1.12f || aoaDeg > 15.0f)
        val overspeedWarning = !onGround && iasKnots > spec.maxSpeedKnots
        val terrainWarning = !onGround && aglFeet < 320f && vsFpm < -650f && !HaitiGeography.isOnRunway(worldX, worldZ, HaitiGeography.nearestAirport(worldX, worldZ).first)
        val gearWarning = !onGround && spec.retractableGear && !gearDown && aglFeet < 450f && vsFpm < -180f

        val nearestAp = HaitiGeography.nearestAirport(worldX, worldZ).first
        val onRunwayNow = onGround && HaitiGeography.isOnRunway(worldX, worldZ, nearestAp, marginScale = 1.25f)

        // Navigation target: next active waypoint or final arrival airport
        val waypoints = mission.waypoints
        val targetX: Float
        val targetZ: Float
        val targetElev: Float
        val targetLbl: String
        if (activeWaypointIndex < waypoints.size) {
            val wp = waypoints[activeWaypointIndex]
            targetX = wp.worldX
            targetZ = wp.worldZ
            targetElev = wp.targetAltitudeFeet / FEET_PER_METER
            targetLbl = "${wp.code} (${wp.name})"
        } else {
            val arr = mission.arrival
            targetX = arr.worldX
            targetZ = arr.worldZ
            targetElev = arr.elevationMeters
            targetLbl = "${arr.icao} • ${arr.city}"
        }

        val distToTargetM = HaitiGeography.distanceMeters(worldX, worldZ, targetX, targetZ)
        val bearingToTarget = HaitiGeography.bearingDegrees(worldX, worldZ, targetX, targetZ)

        val directDist = max(1000f, mission.directDistanceMeters)
        val distToArrivalM = HaitiGeography.distanceMeters(worldX, worldZ, mission.arrival.worldX, mission.arrival.worldZ)
        val progress = if (mission.departureIcao == mission.arrivalIcao) {
            val wpDone = activeWaypointIndex.toFloat() / max(1, waypoints.size).toFloat()
            if (hasTakenOff && activeWaypointIndex >= waypoints.size) 0.9f else wpDone * 0.8f
        } else {
            (1f - (distToArrivalM / directDist)).coerceIn(0f, 1f)
        }

        // ILS / Glideslope cues when within 18 km of destination airport
        val showIls = activeWaypointIndex >= waypoints.size && distToArrivalM < 18_000f && !onGround
        val arr = mission.arrival
        val desiredAngleDeg = 3.2f
        val altAboveArr = max(0f, worldY - arr.elevationMeters)
        val actualSlopeDeg = Math.toDegrees(atan2(altAboveArr.toDouble(), max(100f, distToArrivalM).toDouble())).toFloat()
        val gsDevDeg = (actualSlopeDeg - desiredAngleDeg).coerceIn(-6f, 6f)
        val locDevDeg = HaitiGeography.angleDiffDegrees(bearingToTarget, arr.runwayHeadingDeg).coerceIn(-25f, 25f)

        val currentPhase = when {
            crash -> FlightPhase.CRASH
            missionComplete -> FlightPhase.MISSION_COMPLETE
            onGround && hasTakenOff && tasMps > 2f -> FlightPhase.ROLLOUT
            onGround && tasMps < 1.5f -> FlightPhase.PARKED
            onGround -> FlightPhase.TAKEOFF_ROLL
            stallWarning -> FlightPhase.STALL
            showIls && vsFpm < -100f -> FlightPhase.APPROACH
            vsFpm > 200f -> FlightPhase.CLIMB
            vsFpm < -200f -> FlightPhase.DESCENT
            else -> FlightPhase.CRUISE
        }

        _hudState.value = FlightHudSnapshot(
            aircraft = spec,
            mission = mission,
            worldX = worldX,
            worldY = worldY,
            worldZ = worldZ,
            iasKnots = iasKnots,
            tasKnots = tasKnots,
            groundSpeedKnots = gsKnots,
            altitudeFeet = altFeet,
            aglFeet = aglFeet,
            verticalSpeedFpm = vsFpm,
            headingDeg = headingDeg,
            pitchDeg = Math.toDegrees(pitchRad.toDouble()).toFloat(),
            rollDeg = Math.toDegrees(rollRad.toDouble()).toFloat(),
            aoaDeg = aoaDeg,
            throttle = throttleInput,
            enginePercent = (spoolThrottle * 100f).toInt(),
            flapSetting = flapSetting,
            gearDown = gearDown,
            brakesActive = brakesActive,
            fuelPercent = (fuelLiters / spec.fuelCapacityLiters * 100f).coerceIn(0f, 100f),
            windSpeedKnots = windSpeedKnots,
            windDirectionDeg = windDirectionDeg,
            onGround = onGround,
            onRunway = onRunwayNow,
            paused = paused,
            stallWarning = stallWarning,
            overspeedWarning = overspeedWarning,
            terrainWarning = terrainWarning,
            gearWarning = gearWarning,
            phase = currentPhase,
            cameraMode = cameraMode,
            distanceToTargetKm = distToTargetM / 1000f,
            bearingToTargetDeg = bearingToTarget,
            targetLabel = targetLbl,
            activeWaypointIndex = activeWaypointIndex,
            totalWaypoints = waypoints.size,
            maxAltitudeReachedFeet = maxAltitudeReachedFeet,
            routeProgress = progress,
            glideslopeDeviationDeg = gsDevDeg,
            localizerDeviationDeg = locDevDeg,
            showIlsCues = showIls,
            landingScore = landingScore,
            touchdownSinkFpm = touchdownSinkFpm,
            missionComplete = missionComplete,
            crash = crash,
            outcomeReason = outcomeReason,
            flightSeconds = flightSeconds,
            distanceFlownKm = distanceFlownMeters / 1000f,
            renderFps = renderFps,
            frameTimeMs = frameTimeMs,
            heapUsedMb = heapUsedMb,
            modelDiagnostics = modelDiagnostics,
            lastSoundEvent = lastSoundEvent,
            soundEventSeq = soundEventSeq
        )
    }

    private fun hypot2(x: Float, y: Float): Float = sqrt(x * x + y * y)
}
