package com.example.graphics

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.example.data.AircraftCatalog
import com.example.data.GraphicsQuality
import com.example.data.HaitiGeography
import com.example.simulation.CameraMode
import com.example.simulation.FlightSimulation
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Main OpenGL ES 3.0 flight renderer.
 *
 * Features:
 * - Supports 5 camera modes (Chase, External Orbit, Side, Top, Cockpit) + Hangar Turntable inspection.
 * - Renders verified CC0 GLB aircraft on demand, plus terminal, control tower, palm trees, and cockpit.
 * - Renders animated propeller blades, nav/strobe lights, and ground contact shadow beneath aircraft.
 * - Scales texture & terrain detail per GraphicsQuality (LOW / MEDIUM / HIGH) for 2-3 GB RAM devices.
 * - Safely recreates/releases GPU resources on EGL surface lifecycle events.
 */
class FlightRenderer(
    private val context: Context,
    private val flight: FlightSimulation,
    initialQuality: GraphicsQuality = GraphicsQuality.MEDIUM
) : GLSurfaceView.Renderer {

    @Volatile
    private var requestedQuality: GraphicsQuality = initialQuality
    private var activeQuality: GraphicsQuality = initialQuality

    private val worldRenderer = WorldTerrainRenderer(initialQuality)
    private val airportRenderer = AirportSceneryRenderer(initialQuality)

    private var activeAircraftModel: GlbMesh? = null
    private var loadedAircraftId = -1
    private var terminalModel: GlbMesh? = null
    private var towerModel: GlbMesh? = null
    private var palmModel: GlbMesh? = null
    private var cockpitModel: GlbMesh? = null

    // Simple unlit/alpha shader for propeller blades, nav strobes, and ground shadow
    private var fxProgram = 0
    private var fxVbo = 0
    private var fxPosLoc = 0
    private var fxMvpLoc = 0
    private var fxColorLoc = 0

    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val fxModel = FloatArray(16)
    private val fxViewModel = FloatArray(16)
    private val fxMvp = FloatArray(16)
    private val cameraPos = FloatArray(3)

    private var lastFrameNanos = 0L
    private var metricsStartNanos = 0L
    private var metricsFrameCount = 0
    private var hangarOrbitAngleDeg = 32f
    private var strobeClock = 0f

    fun setGraphicsQuality(quality: GraphicsQuality) {
        requestedQuality = quality
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.56f, 0.80f, 0.94f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        activeQuality = requestedQuality
        worldRenderer.updateQuality(activeQuality)
        airportRenderer.updateQuality(activeQuality)
        worldRenderer.init()
        airportRenderer.init()
        initFxShader()

        // Release stale references if EGL context was recreated
        releaseModels()
        loadSceneryModels()
        lastFrameNanos = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1)
        // Far plane 55,000m covers mountain ranges, clouds, and coastal horizon cleanly
        Matrix.perspectiveM(projection, 0, 56f, aspect, 0.35f, 55_000f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (lastFrameNanos == 0L) 0.016f
        else ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.06f)
        lastFrameNanos = now
        strobeClock += dt

        // Handle live quality switch cleanly on GL thread
        if (requestedQuality != activeQuality) {
            activeQuality = requestedQuality
            worldRenderer.updateQuality(activeQuality)
            airportRenderer.updateQuality(activeQuality)
            releaseModels()
            loadSceneryModels()
        }

        // Advance fixed-timestep flight simulation
        flight.stepFrame(dt)

        // Update FPS & memory metrics once per second
        metricsFrameCount++
        if (metricsStartNanos == 0L) metricsStartNanos = now
        val elapsedMetrics = now - metricsStartNanos
        if (elapsedMetrics >= 1_000_000_000L) {
            val fps = (metricsFrameCount * 1_000_000_000L / elapsedMetrics).toInt()
            flight.renderFps = fps
            flight.frameTimeMs = if (fps > 0) 1000 / fps else 0
            val rt = Runtime.getRuntime()
            flight.heapUsedMb = ((rt.totalMemory() - rt.freeMemory()) / 1_048_576L).toInt()
            metricsFrameCount = 0
            metricsStartNanos = now
        }

        // Load or swap selected aircraft GLB on demand
        val targetId = flight.selectedAircraftId
        if (loadedAircraftId != targetId || activeAircraftModel == null) {
            activeAircraftModel?.release()
            activeAircraftModel = loadModel("AIRCRAFT", AircraftCatalog.byId(targetId).assetPath)
            loadedAircraftId = targetId
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val spec = AircraftCatalog.byId(targetId)
        updateCamera(dt, spec.wingspanMeters)

        // 1. Sky dome, Caribbean Sea, Haiti terrain, clouds
        worldRenderer.drawSkyAndWorld(view, projection, cameraPos, flight.worldX, flight.worldZ)

        // 2. Haitian airports (runways, PAPI, terminals, towers, palm trees, waypoint gates)
        airportRenderer.drawVisibleAirports(
            flight = flight,
            view = view,
            projection = projection,
            cameraPos = cameraPos,
            terminalModel = terminalModel,
            towerModel = towerModel,
            palmModel = palmModel
        )

        // 3. Player aircraft OR Cockpit interior
        if (!flight.inHangarMode && flight.cameraMode == CameraMode.COCKPIT) {
            drawCockpitView()
        } else {
            drawAircraftExterior(spec.id)
        }
    }

    private fun updateCamera(dt: Float, wingspanMeters: Float) {
        val px = flight.worldX
        val py = flight.worldY
        val pz = flight.worldZ
        val hdgRad = Math.toRadians(flight.headingDeg.toDouble())
        val fwdX = sin(hdgRad).toFloat()
        val fwdZ = -cos(hdgRad).toFloat()

        if (flight.inHangarMode) {
            hangarOrbitAngleDeg = (hangarOrbitAngleDeg + 7.5f * dt) % 360f
            val totalYawRad = Math.toRadians((flight.headingDeg + hangarOrbitAngleDeg + flight.orbitYawOffsetDeg).toDouble())
            val pitchRad = Math.toRadians(flight.orbitPitchOffsetDeg.coerceIn(4f, 45f).toDouble())
            val dist = (wingspanMeters * 1.12f * flight.orbitZoomFactor).coerceIn(10f, 55f)
            val horiz = dist * cos(pitchRad).toFloat()
            val camX = px + sin(totalYawRad).toFloat() * horiz
            val camZ = pz - cos(totalYawRad).toFloat() * horiz
            val camY = py + wingspanMeters * 0.14f + dist * sin(pitchRad).toFloat()
            cameraPos[0] = camX; cameraPos[1] = camY; cameraPos[2] = camZ
            Matrix.setLookAtM(view, 0, camX, camY, camZ, px, py + wingspanMeters * 0.10f, pz, 0f, 1f, 0f)
            return
        }

        when (flight.cameraMode) {
            CameraMode.CHASE -> {
                val yaw = Math.toRadians((flight.headingDeg + flight.orbitYawOffsetDeg).toDouble())
                val dist = (wingspanMeters * 1.25f * flight.orbitZoomFactor).coerceIn(11f, 68f)
                val height = wingspanMeters * 0.34f + (flight.orbitPitchOffsetDeg - 14f) * 0.15f
                val camX = px - sin(yaw).toFloat() * dist
                val camZ = pz + cos(yaw).toFloat() * dist
                val groundHere = HaitiGeography.terrainElevationMeters(camX, camZ)
                val camY = max(groundHere + 1.5f, py + height)
                cameraPos[0] = camX; cameraPos[1] = camY; cameraPos[2] = camZ
                Matrix.setLookAtM(view, 0, camX, camY, camZ, px + fwdX * 8f, py + 1.2f, pz + fwdZ * 8f, 0f, 1f, 0f)
            }
            CameraMode.EXTERNAL_ORBIT -> {
                val yaw = Math.toRadians((flight.headingDeg + 180f + flight.orbitYawOffsetDeg).toDouble())
                val pitch = Math.toRadians(flight.orbitPitchOffsetDeg.coerceIn(-10f, 70f).toDouble())
                val dist = (wingspanMeters * 1.30f * flight.orbitZoomFactor).coerceIn(10f, 75f)
                val horiz = dist * cos(pitch).toFloat()
                val camX = px + sin(yaw).toFloat() * horiz
                val camZ = pz - cos(yaw).toFloat() * horiz
                val groundHere = HaitiGeography.terrainElevationMeters(camX, camZ)
                val camY = max(groundHere + 1.5f, py + 1.5f + dist * sin(pitch).toFloat())
                cameraPos[0] = camX; cameraPos[1] = camY; cameraPos[2] = camZ
                Matrix.setLookAtM(view, 0, camX, camY, camZ, px, py + 1.2f, pz, 0f, 1f, 0f)
            }
            CameraMode.SIDE -> {
                val rightX = -fwdZ
                val rightZ = fwdX
                val dist = wingspanMeters * 1.18f * flight.orbitZoomFactor
                val camX = px + rightX * dist
                val camZ = pz + rightZ * dist
                val groundHere = HaitiGeography.terrainElevationMeters(camX, camZ)
                val camY = max(groundHere + 1.5f, py + wingspanMeters * 0.18f)
                cameraPos[0] = camX; cameraPos[1] = camY; cameraPos[2] = camZ
                Matrix.setLookAtM(view, 0, camX, camY, camZ, px, py + 1.0f, pz, 0f, 1f, 0f)
            }
            CameraMode.TOP -> {
                val dist = wingspanMeters * 2.1f * flight.orbitZoomFactor
                val camX = px - fwdX * 6f
                val camZ = pz - fwdZ * 6f
                val camY = py + dist
                cameraPos[0] = camX; cameraPos[1] = camY; cameraPos[2] = camZ
                Matrix.setLookAtM(view, 0, camX, camY, camZ, px + fwdX * 10f, py, pz + fwdZ * 10f, fwdX, 0f, fwdZ)
            }
            CameraMode.COCKPIT -> {
                // Eye positioned inside aircraft cockpit looking forward out the windshield
                val eyeHeight = wingspanMeters * 0.11f
                val eyeFwd = wingspanMeters * 0.22f
                val camX = px + fwdX * eyeFwd
                val camY = py + eyeHeight
                val camZ = pz + fwdZ * eyeFwd
                cameraPos[0] = camX; cameraPos[1] = camY; cameraPos[2] = camZ

                val lookPitch = flight.pitchRad + Math.toRadians((-flight.orbitPitchOffsetDeg + 14f).toDouble()).toFloat() * 0.4f
                val lookYaw = hdgRad + Math.toRadians(flight.orbitYawOffsetDeg.toDouble())
                val lx = camX + sin(lookYaw).toFloat() * cos(lookPitch.toDouble()).toFloat() * 50f
                val ly = camY + sin(lookPitch.toDouble()).toFloat() * 50f
                val lz = camZ - cos(lookYaw).toFloat() * cos(lookPitch.toDouble()).toFloat() * 50f
                val upRoll = flight.rollRad
                val rightX = -cos(lookYaw).toFloat()
                val rightZ = -sin(lookYaw).toFloat()
                val upX = rightX * sin(upRoll.toDouble()).toFloat()
                val upY = cos(upRoll.toDouble()).toFloat()
                val upZ = rightZ * sin(upRoll.toDouble()).toFloat()
                Matrix.setLookAtM(view, 0, camX, camY, camZ, lx, ly, lz, upX, upY, upZ)
            }
        }
    }

    private fun drawAircraftExterior(aircraftId: Int) {
        val model = activeAircraftModel ?: return
        val spec = AircraftCatalog.byId(aircraftId)
        val scale = spec.modelScale
        val groundOffset = -model.minY * scale

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, flight.worldX, flight.worldY, flight.worldZ)
        // Rotate heading (0 = North = -Z)
        Matrix.rotateM(modelMatrix, 0, -flight.headingDeg, 0f, 1f, 0f)
        // Apply aerodynamic pitch & roll around aircraft center
        Matrix.translateM(modelMatrix, 0, 0f, groundOffset, 0f)
        Matrix.rotateM(modelMatrix, 0, Math.toDegrees(flight.pitchRad.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, -Math.toDegrees(flight.rollRad.toDouble()).toFloat(), 0f, 0f, 1f)
        // Model-specific yaw alignment so nose always points -Z
        Matrix.rotateM(modelMatrix, 0, spec.modelYawOffsetDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, scale, scale, scale)

        model.drawWithMatrix(modelMatrix, view, projection, cameraPos)

        // Draw contact shadow, spinning propellers, and navigation lights in aircraft world frame
        drawAircraftEffects(spec.id, groundOffset, spec.wingspanMeters, spec.lengthMeters)
    }

    private fun drawCockpitView() {
        val cockpit = cockpitModel ?: return
        val spec = AircraftCatalog.byId(flight.selectedAircraftId)
        val eyeHeight = spec.wingspanMeters * 0.11f
        val eyeFwd = spec.wingspanMeters * 0.22f

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, flight.worldX, flight.worldY, flight.worldZ)
        Matrix.rotateM(modelMatrix, 0, -flight.headingDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, eyeHeight - 0.18f, -eyeFwd)
        Matrix.rotateM(modelMatrix, 0, Math.toDegrees(flight.pitchRad.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, -Math.toDegrees(flight.rollRad.toDouble()).toFloat(), 0f, 0f, 1f)
        // Verified: airliner-cockpit.glb open windshield side is +Z -> rotate 180 deg to -Z
        Matrix.rotateM(modelMatrix, 0, 180f, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, 1.5f, 1.5f, 1.5f)
        cockpit.drawWithMatrix(modelMatrix, view, projection, cameraPos, fogDensity = 0f)
    }

    private fun drawAircraftEffects(
        aircraftId: Int,
        groundOffset: Float,
        wingspan: Float,
        length: Float
    ) {
        val spec = AircraftCatalog.byId(aircraftId)
        GLES30.glUseProgram(fxProgram)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fxVbo)
        GLES30.glEnableVertexAttribArray(fxPosLoc)
        GLES30.glVertexAttribPointer(fxPosLoc, 3, GLES30.GL_FLOAT, false, 12, 0)

        // 1. Ground contact shadow directly on terrain beneath aircraft
        val groundY = HaitiGeography.terrainElevationMeters(flight.worldX, flight.worldZ)
        val agl = max(0f, flight.worldY - groundY)
        if (agl < 180f) {
            val fade = (1f - agl / 180f) * 0.42f
            val shadowScale = 1f + agl * 0.015f
            Matrix.setIdentityM(fxModel, 0)
            Matrix.translateM(fxModel, 0, flight.worldX, groundY + 0.14f, flight.worldZ)
            Matrix.rotateM(fxModel, 0, -flight.headingDeg, 0f, 1f, 0f)
            Matrix.scaleM(fxModel, 0, wingspan * 0.42f * shadowScale, 0.02f, length * 0.48f * shadowScale)
            drawFxBox(floatArrayOf(0.03f, 0.05f, 0.07f, fade))
        }

        // Build aircraft body frame (without modelYawOffsetDeg, so -Z is always nose)
        val acFrame = FloatArray(16)
        Matrix.setIdentityM(acFrame, 0)
        Matrix.translateM(acFrame, 0, flight.worldX, flight.worldY, flight.worldZ)
        Matrix.rotateM(acFrame, 0, -flight.headingDeg, 0f, 1f, 0f)
        Matrix.translateM(acFrame, 0, 0f, groundOffset, 0f)
        Matrix.rotateM(acFrame, 0, Math.toDegrees(flight.pitchRad.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(acFrame, 0, -Math.toDegrees(flight.rollRad.toDouble()).toFloat(), 0f, 0f, 1f)

        // 2. Spinning propeller blades for propeller aircraft
        if (spec.hasPropeller) {
            val bladeLen = if (aircraftId == 0) 1.65f else 2.2f
            for ((px, py, pz) in spec.propellerOffsets) {
                for (angleOffset in floatArrayOf(0f, 90f)) {
                    val local = FloatArray(16)
                    Matrix.setIdentityM(local, 0)
                    Matrix.translateM(local, 0, px, py, pz)
                    Matrix.rotateM(local, 0, flight.propellerAngleDeg + angleOffset, 0f, 0f, 1f)
                    Matrix.scaleM(local, 0, 0.08f, bladeLen * 0.5f, 0.03f)
                    Matrix.multiplyMM(fxModel, 0, acFrame, 0, local, 0)
                    drawFxBox(floatArrayOf(0.22f, 0.24f, 0.28f, 0.55f))
                }
            }
        }

        // 3. Wingtip Navigation Lights (Red Port, Green Starboard) & Flashing Strobe
        val halfWing = wingspan * 0.47f
        drawLocalFx(acFrame, -halfWing, 0.1f, 0.4f, 0.22f, floatArrayOf(1f, 0.15f, 0.15f, 0.92f))
        drawLocalFx(acFrame, halfWing, 0.1f, 0.4f, 0.22f, floatArrayOf(0.15f, 1f, 0.35f, 0.92f))
        if ((strobeClock % 1.4f) < 0.14f) {
            drawLocalFx(acFrame, 0f, wingspan * 0.15f, length * 0.45f, 0.30f, floatArrayOf(1f, 0.98f, 0.90f, 0.98f))
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDisableVertexAttribArray(fxPosLoc)
    }

    private fun drawLocalFx(parent: FloatArray, x: Float, y: Float, z: Float, size: Float, rgba: FloatArray) {
        val local = FloatArray(16)
        Matrix.setIdentityM(local, 0)
        Matrix.translateM(local, 0, x, y, z)
        Matrix.scaleM(local, 0, size, size, size)
        Matrix.multiplyMM(fxModel, 0, parent, 0, local, 0)
        drawFxBox(rgba)
    }

    private fun drawFxBox(rgba: FloatArray) {
        Matrix.multiplyMM(fxViewModel, 0, view, 0, fxModel, 0)
        Matrix.multiplyMM(fxMvp, 0, projection, 0, fxViewModel, 0)
        GLES30.glUniformMatrix4fv(fxMvpLoc, 1, false, fxMvp, 0)
        GLES30.glUniform4fv(fxColorLoc, 1, rgba, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 36)
    }

    private fun loadSceneryModels() {
        val diag = mutableListOf<String>()
        terminalModel = loadModel("TERMINAL", "aircraft/airport-terminal.glb", diag)
        towerModel = loadModel("TOWER", "aircraft/airport-control-tower.glb", diag)
        palmModel = loadModel("PALM", "aircraft/palm-tree.glb", diag)
        cockpitModel = loadModel("COCKPIT", "aircraft/airliner-cockpit.glb", diag)
        flight.modelDiagnostics = diag.joinToString(" • ")
    }

    private fun loadModel(
        label: String,
        assetPath: String,
        diag: MutableList<String>? = null
    ): GlbMesh? = try {
        GlbMesh(context, assetPath, activeQuality.maxTextureDim).also {
            diag?.add("$label: OK")
        }
    } catch (t: Throwable) {
        Log.e("VertilFlightAssets", "Failed loading $assetPath", t)
        diag?.add("$label: ERR(${t.javaClass.simpleName})")
        null
    }

    private fun initFxShader() {
        val vs = GLES30.glCreateShader(GLES30.GL_VERTEX_SHADER).also {
            GLES30.glShaderSource(it, FX_VS)
            GLES30.glCompileShader(it)
        }
        val fs = GLES30.glCreateShader(GLES30.GL_FRAGMENT_SHADER).also {
            GLES30.glShaderSource(it, FX_FS)
            GLES30.glCompileShader(it)
        }
        fxProgram = GLES30.glCreateProgram().also {
            GLES30.glAttachShader(it, vs)
            GLES30.glAttachShader(it, fs)
            GLES30.glLinkProgram(it)
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)

        fxPosLoc = GLES30.glGetAttribLocation(fxProgram, "aPosition")
        fxMvpLoc = GLES30.glGetUniformLocation(fxProgram, "uMvp")
        fxColorLoc = GLES30.glGetUniformLocation(fxProgram, "uColor")

        val cube = floatArrayOf(
            -1f,-1f,-1f, 1f,-1f,-1f, 1f,1f,-1f, -1f,-1f,-1f, 1f,1f,-1f, -1f,1f,-1f,
            -1f,-1f,1f, 1f,1f,1f, 1f,-1f,1f, -1f,-1f,1f, -1f,1f,1f, 1f,1f,1f,
            -1f,-1f,-1f, -1f,-1f,1f, 1f,-1f,1f, -1f,-1f,-1f, 1f,-1f,1f, 1f,-1f,-1f,
            -1f,1f,-1f, 1f,1f,1f, -1f,1f,1f, -1f,1f,-1f, 1f,1f,-1f, 1f,1f,1f,
            -1f,-1f,-1f, -1f,1f,1f, -1f,-1f,1f, -1f,-1f,-1f, -1f,1f,-1f, -1f,1f,1f,
            1f,-1f,-1f, 1f,-1f,1f, 1f,1f,1f, 1f,-1f,-1f, 1f,1f,1f, 1f,1f,-1f
        )
        val buf = ByteBuffer.allocateDirect(cube.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(cube).position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        fxVbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fxVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, cube.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun releaseModels() {
        activeAircraftModel?.release(); activeAircraftModel = null; loadedAircraftId = -1
        terminalModel?.release(); terminalModel = null
        towerModel?.release(); towerModel = null
        palmModel?.release(); palmModel = null
        cockpitModel?.release(); cockpitModel = null
    }

    fun release() {
        releaseModels()
        worldRenderer.release()
        airportRenderer.release()
        if (fxVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(fxVbo), 0)
        if (fxProgram != 0) GLES30.glDeleteProgram(fxProgram)
        fxVbo = 0
        fxProgram = 0
    }

    companion object {
        private const val FX_VS = """
            #version 300 es
            uniform mat4 uMvp;
            in vec3 aPosition;
            void main() { gl_Position = uMvp * vec4(aPosition, 1.0); }
        """

        private const val FX_FS = """
            #version 300 es
            precision mediump float;
            uniform vec4 uColor;
            out vec4 outColor;
            void main() { outColor = uColor; }
        """
    }
}
