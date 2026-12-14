package com.example

import android.opengl.GLSurfaceView
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.graphics.FlightRenderer
import com.example.ui.MainViewModel
import com.example.ui.screens.FlightHudScreen
import com.example.ui.screens.HangarScreen
import com.example.ui.theme.VertilFlightTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()

        setContent {
            VertilFlightTheme {
                VertilFlightApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        viewModel.onAppResume()
    }

    override fun onPause() {
        viewModel.onAppPause()
        super.onPause()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
fun VertilFlightApp(viewModel: MainViewModel) {
    val snapshot by viewModel.simulation.hudState.collectAsStateWithLifecycle()
    val profile by viewModel.profileState.collectAsStateWithLifecycle()
    val isInFlight by viewModel.isInFlight.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val renderer = remember {
        FlightRenderer(context.applicationContext, viewModel.simulation, profile.graphicsQuality)
    }

    LaunchedEffect(profile.graphicsQuality) {
        renderer.setGraphicsQuality(profile.graphicsQuality)
    }

    BackHandler(enabled = isInFlight) {
        if (snapshot.crash || snapshot.missionComplete) {
            viewModel.returnToHangar()
        } else {
            viewModel.simulation.paused = !viewModel.simulation.paused
            viewModel.simulation.publishSnapshot()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        FlightGlViewport(
            renderer = renderer,
            modifier = Modifier.fillMaxSize()
        )

        if (isInFlight) {
            FlightHudScreen(
                snapshot = snapshot,
                profile = profile,
                onCameraDrag = { dx, dy -> viewModel.orbitCamera(dx, dy) },
                onStickChanged = { pitch, roll ->
                    viewModel.simulation.stickPitchInput = pitch
                    viewModel.simulation.stickRollInput = roll
                },
                onYawChanged = { yaw ->
                    viewModel.simulation.rudderYawInput = yaw
                },
                onThrottleChanged = { thr ->
                    viewModel.simulation.throttleInput = thr
                },
                onToggleBrakes = {
                    viewModel.simulation.brakesActive = !viewModel.simulation.brakesActive
                    viewModel.simulation.publishSnapshot()
                },
                onCycleFlaps = { viewModel.simulation.cycleFlaps() },
                onToggleGear = { viewModel.simulation.toggleGear() },
                onCycleCamera = { viewModel.simulation.cycleCameraMode() },
                onTogglePause = {
                    viewModel.simulation.paused = !viewModel.simulation.paused
                    viewModel.simulation.publishSnapshot()
                },
                onRestartFlight = { viewModel.restartFlight() },
                onReturnToHangar = { viewModel.returnToHangar() }
            )
        } else {
            HangarScreen(
                snapshot = snapshot,
                profile = profile,
                onOrbitDrag = { dx, dy -> viewModel.orbitCamera(dx, dy) },
                onSelectAircraft = { viewModel.selectAircraft(it) },
                onSelectMission = { viewModel.selectMission(it) },
                onUpdateGraphics = { viewModel.updateGraphicsQuality(it) },
                onUpdateSensitivity = { viewModel.updateSensitivity(it) },
                onUpdateInvertPitch = { viewModel.updateInvertPitch(it) },
                onUpdateVolume = { viewModel.updateAudioVolume(it) },
                onUpdateMuted = { viewModel.updateAudioMuted(it) },
                onUpdateDiagnostics = { viewModel.updateDiagnostics(it) },
                onStartFlight = { viewModel.startFlight() }
            )
        }
    }
}

@Composable
private fun FlightGlViewport(
    renderer: FlightRenderer,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val glView = remember {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(3)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, glView) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> glView.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.queueEvent { renderer.release() }
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier
    )
}
