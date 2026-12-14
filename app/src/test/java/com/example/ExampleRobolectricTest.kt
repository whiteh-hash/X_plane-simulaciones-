package com.example

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.PilotProfileState
import com.example.simulation.FlightSimulation
import com.example.ui.screens.FlightHudScreen
import com.example.ui.screens.HangarScreen
import com.example.ui.theme.VertilFlightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w720dp-h360dp-land")
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `app name matches Vertil Flight`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Vertil Flight", appName)
    }

    @Test
    fun `hangar screen allows collapsing bottom panel and launching flight`() {
        val sim = FlightSimulation().apply { inHangarMode = true }
        var launched = false
        var selectedAircraft = -1

        composeRule.setContent {
            val snapshot by sim.hudState.collectAsState()
            VertilFlightTheme {
                HangarScreen(
                    snapshot = snapshot,
                    profile = PilotProfileState(),
                    onOrbitDrag = { _, _ -> },
                    onSelectAircraft = {
                        selectedAircraft = it
                        sim.selectAircraft(it)
                    },
                    onSelectMission = { sim.selectMission(it) },
                    onUpdateGraphics = {},
                    onUpdateSensitivity = {},
                    onUpdateInvertPitch = {},
                    onUpdateVolume = {},
                    onUpdateMuted = {},
                    onUpdateDiagnostics = {},
                    onStartFlight = { launched = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("start_flight_button").assertIsDisplayed()

        // Collapse bottom panel so 3D viewport occupies full screen
        composeRule.onNodeWithTag("toggle_bottom_panel_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("MOSTRAR PANEL DE VUELO").assertIsDisplayed()

        // Re-expand and select Cessna 172 then launch
        composeRule.onNodeWithTag("toggle_bottom_panel_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_aircraft_0").performClick()
        composeRule.waitForIdle()
        assertEquals(0, selectedAircraft)

        composeRule.onNodeWithTag("start_flight_button").performClick()
        composeRule.waitForIdle()
        assertTrue("Start button should trigger flight launch", launched)
    }

    @Test
    fun `flight hud controls update simulation state`() {
        val sim = FlightSimulation().apply {
            inHangarMode = false
            resetFlight(aircraftId = 2)
        }

        composeRule.setContent {
            val snapshot by sim.hudState.collectAsState()
            VertilFlightTheme {
                FlightHudScreen(
                    snapshot = snapshot,
                    profile = PilotProfileState(),
                    onCameraDrag = { _, _ -> },
                    onStickChanged = { p, r ->
                        sim.stickPitchInput = p
                        sim.stickRollInput = r
                    },
                    onYawChanged = { sim.rudderYawInput = it },
                    onThrottleChanged = { sim.throttleInput = it },
                    onToggleBrakes = {
                        sim.brakesActive = !sim.brakesActive
                        sim.publishSnapshot()
                    },
                    onCycleFlaps = { sim.cycleFlaps() },
                    onToggleGear = { sim.toggleGear() },
                    onCycleCamera = { sim.cycleCameraMode() },
                    onTogglePause = {
                        sim.paused = !sim.paused
                        sim.publishSnapshot()
                    },
                    onRestartFlight = { sim.resetFlight() },
                    onReturnToHangar = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("virtual_flight_stick").assertIsDisplayed()
        composeRule.onNodeWithTag("throttle_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("flight_nav_radar").assertIsDisplayed()

        val initialFlaps = sim.flapSetting
        composeRule.onNodeWithTag("flaps_button").performClick()
        composeRule.waitForIdle()
        assertEquals((initialFlaps + 1) % 4, sim.flapSetting)

        composeRule.onNodeWithTag("gear_button").performClick()
        composeRule.waitForIdle()
        assertEquals(false, sim.gearDown)

        composeRule.onNodeWithTag("brakes_button").performClick()
        composeRule.waitForIdle()
        assertEquals(true, sim.brakesActive)

        composeRule.onNodeWithTag("camera_cycle_button").performClick()
        composeRule.waitForIdle()
        assertEquals("EXTERIOR", sim.cameraMode.labelEs)
        composeRule.onNodeWithText("EXTERIOR").assertIsDisplayed()
    }
}
