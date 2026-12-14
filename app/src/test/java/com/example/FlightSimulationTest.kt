package com.example

import com.example.data.HaitiGeography
import com.example.data.MissionCatalog
import com.example.simulation.FlightSimulation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlightSimulationTest {

    @Test
    fun `throttle builds airspeed on runway`() {
        val sim = FlightSimulation().apply { inHangarMode = false }
        sim.throttleInput = 1f
        repeat(480) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.publishSnapshot()
        assertTrue("Expected IAS > 45 kt after 8s, got ${sim.hudState.value.iasKnots}", sim.hudState.value.iasKnots > 45f)
    }

    @Test
    fun `all four aircraft profiles can take off and climb`() {
        for (id in 0..3) {
            val sim = FlightSimulation().apply {
                inHangarMode = false
                resetFlight(aircraftId = id, mission = MissionCatalog.all[0])
                throttleInput = 1f
                flapSetting = 2
            }
            // Accelerate to rotation speed then pull back gently
            repeat(600) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
            sim.stickPitchInput = 0.75f
            repeat(450) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
            sim.publishSnapshot()

            val snap = sim.hudState.value
            assertFalse("Aircraft $id should lift off runway", snap.onGround)
            assertTrue("Aircraft $id should climb above departure elev", snap.aglFeet > 20f)
        }
    }

    @Test
    fun `pause freezes simulation position and airspeed`() {
        val sim = FlightSimulation().apply {
            inHangarMode = false
            throttleInput = 1f
        }
        repeat(200) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.publishSnapshot()
        val beforeSnap = sim.hudState.value

        sim.paused = true
        repeat(120) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.publishSnapshot()
        val afterSnap = sim.hudState.value

        assertEquals(beforeSnap.iasKnots, afterSnap.iasKnots, 0.001f)
        assertEquals(beforeSnap.worldX, afterSnap.worldX, 0.001f)
        assertEquals(beforeSnap.worldZ, afterSnap.worldZ, 0.001f)
    }

    @Test
    fun `roll bank turns heading in flight`() {
        val sim = FlightSimulation().apply {
            inHangarMode = false
            resetFlight(aircraftId = 0)
            throttleInput = 1f
        }
        repeat(450) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.stickPitchInput = 0.7f
        repeat(240) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.stickPitchInput = 0f

        val headingBefore = sim.headingDeg
        sim.stickRollInput = 0.8f
        repeat(180) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        val diff = HaitiGeography.angleDiffDegrees(sim.headingDeg, headingBefore)
        assertTrue("Positive roll should turn heading right, delta=$diff", diff > 10f)
    }

    @Test
    fun `brakes decelerate aircraft rapidly on ground`() {
        val sim = FlightSimulation().apply {
            inHangarMode = false
            resetFlight(aircraftId = 0)
            throttleInput = 1f
        }
        repeat(240) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.publishSnapshot()
        val speedBefore = sim.hudState.value.groundSpeedKnots
        assertTrue(speedBefore > 20f)

        sim.throttleInput = 0f
        sim.brakesActive = true
        repeat(180) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.publishSnapshot()
        val speedAfter = sim.hudState.value.groundSpeedKnots
        assertTrue("Brakes should slow aircraft down, before=$speedBefore after=$speedAfter", speedAfter < speedBefore * 0.45f)
    }

    @Test
    fun `fuel burns under throttle`() {
        val sim = FlightSimulation().apply {
            inHangarMode = false
            resetFlight(aircraftId = 0)
            throttleInput = 1f
        }
        repeat(600) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.publishSnapshot()
        assertTrue("Fuel should decrease under full thrust", sim.hudState.value.fuelPercent < 100f)
    }

    @Test
    fun `retractable gear aircraft crashes if landing gear up`() {
        val sim = FlightSimulation().apply {
            inHangarMode = false
            resetFlight(aircraftId = 2)
            throttleInput = 1f
        }
        // Take off
        repeat(600) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.stickPitchInput = 0.7f
        repeat(240) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        // Retract gear and pitch down to impact runway
        sim.toggleGear()
        assertFalse(sim.gearDown)
        sim.throttleInput = 0f
        sim.stickPitchInput = -0.8f
        repeat(600) {
            sim.stepPhysics(FlightSimulation.FIXED_DT)
            if (sim.hudState.value.crash) return@repeat
            sim.publishSnapshot()
        }
        sim.publishSnapshot()
        assertTrue("Landing with gear up should trigger crash", sim.hudState.value.crash)
        assertEquals(0, sim.hudState.value.landingScore)
    }

    @Test
    fun `smooth landing on runway after climb completes waypoint-free training mission`() {
        val mtpp = HaitiGeography.airportByIcao("MTPP")
        val quickLandingMission = MissionCatalog.all[0].copy(
            waypoints = emptyList(),
            minCruiseAltitudeFeet = 250f
        )
        val sim = FlightSimulation().apply {
            inHangarMode = false
            resetFlight(aircraftId = 0, mission = quickLandingMission)
            throttleInput = 1f
            flapSetting = 2
        }
        // Accelerate, rotate, climb above 250 ft, then glide onto MTPP runway
        repeat(480) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.stickPitchInput = 0.65f
        repeat(450) { sim.stepPhysics(FlightSimulation.FIXED_DT) }
        sim.publishSnapshot()
        assertFalse("Should be airborne", sim.hudState.value.onGround)
        assertTrue(
            "Should exceed 250 ft cruise alt, got ${sim.hudState.value.maxAltitudeReachedFeet}",
            sim.hudState.value.maxAltitudeReachedFeet >= 250f
        )

        // Level off gently after climb
        sim.throttleInput = 0.35f
        sim.stickPitchInput = -0.25f
        repeat(90) { sim.stepPhysics(FlightSimulation.FIXED_DT) }

        // Position aligned on final for MTPP at 28 m AGL, 650 m before runway midpoint
        val rwyRad = Math.toRadians(mtpp.runwayHeadingDeg.toDouble())
        val fwdX = kotlin.math.sin(rwyRad).toFloat()
        val fwdZ = -kotlin.math.cos(rwyRad).toFloat()
        sim.worldX = mtpp.worldX - fwdX * 650f
        sim.worldZ = mtpp.worldZ - fwdZ * 650f
        sim.worldY = mtpp.elevationMeters + 26f
        sim.headingDeg = mtpp.runwayHeadingDeg
        sim.pitchRad = Math.toRadians(0.5).toFloat()
        sim.rollRad = 0f

        val aimX = mtpp.worldX + fwdX * 300f
        val aimZ = mtpp.worldZ + fwdZ * 300f

        for (i in 0 until 2400) {
            val snap = sim.hudState.value
            if (!snap.onGround) {
                val targetVsFpm = if (snap.aglFeet < 32f) -140f else -300f
                val vsError = targetVsFpm - snap.verticalSpeedFpm
                sim.stickPitchInput = (vsError / 420f).coerceIn(-0.45f, 0.55f)
                sim.throttleInput = if (snap.aglFeet < 10f) 0f else if (snap.iasKnots < 62f) 0.34f else 0.16f

                // Track runway centerline laterally into the wind
                val desiredTrack = HaitiGeography.bearingDegrees(snap.worldX, snap.worldZ, aimX, aimZ)
                val trackErr = HaitiGeography.angleDiffDegrees(desiredTrack, snap.headingDeg)
                val targetBank = (trackErr * 0.9f).coerceIn(-12f, 12f)
                sim.stickRollInput = ((targetBank - snap.rollDeg) / 14f).coerceIn(-0.4f, 0.4f)
            } else if (!snap.crash) {
                sim.throttleInput = 0f
                sim.stickPitchInput = 0f
                sim.stickRollInput = 0f
                sim.brakesActive = true
            }
            sim.stepPhysics(FlightSimulation.FIXED_DT)
            sim.publishSnapshot()
            if (sim.hudState.value.missionComplete || sim.hudState.value.crash) break
        }
        sim.publishSnapshot()
        val finalSnap = sim.hudState.value
        assertTrue("Aircraft should touch down safely: ${finalSnap.outcomeReason}", finalSnap.onGround)
        assertFalse("Landing should not crash: ${finalSnap.outcomeReason}", finalSnap.crash)
        assertTrue(
            "Mission should complete after rollout (onGround=${finalSnap.onGround}, gs=${finalSnap.groundSpeedKnots}, onRunway=${finalSnap.onRunway}, maxAlt=${finalSnap.maxAltitudeReachedFeet}): ${finalSnap.outcomeReason}",
            finalSnap.missionComplete
        )
        assertTrue("Landing score should be >= 25, got ${finalSnap.landingScore}", finalSnap.landingScore >= 25)
    }
}
