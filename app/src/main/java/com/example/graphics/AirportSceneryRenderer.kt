package com.example.graphics

import android.opengl.GLES30
import android.opengl.Matrix
import com.example.data.GraphicsQuality
import com.example.data.HaitiAirport
import com.example.data.HaitiGeography
import com.example.simulation.FlightSimulation
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Renders 3D Haitian airports within view range (runways, taxiways, aprons, markings, PAPI lights,
 * runway edge lights, GLB terminals, GLB control towers, and instanced GLB tropical palm trees).
 */
class AirportSceneryRenderer(private var quality: GraphicsQuality) {

    private var program = 0
    private var cubeVbo = 0
    private var aPositionLoc = 0
    private var aNormalLoc = 0
    private var uMvpLoc = 0
    private var uModelLoc = 0
    private var uColorLoc = 0
    private var uCameraPosLoc = 0
    private var uFogDensityLoc = 0

    private val airportMatrix = FloatArray(16)
    private val boxModel = FloatArray(16)
    private val viewModel = FloatArray(16)
    private val mvp = FloatArray(16)
    private val propMatrix = FloatArray(16)

    fun init() {
        program = linkProgram(VS, FS)
        aPositionLoc = GLES30.glGetAttribLocation(program, "aPosition")
        aNormalLoc = GLES30.glGetAttribLocation(program, "aNormal")
        uMvpLoc = GLES30.glGetUniformLocation(program, "uMvp")
        uModelLoc = GLES30.glGetUniformLocation(program, "uModel")
        uColorLoc = GLES30.glGetUniformLocation(program, "uColor")
        uCameraPosLoc = GLES30.glGetUniformLocation(program, "uCameraPos")
        uFogDensityLoc = GLES30.glGetUniformLocation(program, "uFogDensity")

        // Unit cube pos(3) + normal(3)
        val data = buildUnitCube()
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(data).position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        cubeVbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cubeVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun updateQuality(newQuality: GraphicsQuality) {
        quality = newQuality
    }

    fun drawVisibleAirports(
        flight: FlightSimulation,
        view: FloatArray,
        projection: FloatArray,
        cameraPos: FloatArray,
        terminalModel: GlbMesh?,
        towerModel: GlbMesh?,
        palmModel: GlbMesh?
    ) {
        val drawDistSq = when (quality) {
            GraphicsQuality.LOW -> 18_000f * 18_000f
            GraphicsQuality.MEDIUM -> 28_000f * 28_000f
            GraphicsQuality.HIGH -> 38_000f * 38_000f
        }

        for (ap in HaitiGeography.airports) {
            val dx = ap.worldX - cameraPos[0]
            val dz = ap.worldZ - cameraPos[2]
            if (dx * dx + dz * dz > drawDistSq) continue

            // Draw runway, apron, taxiway, markings, and approach lights
            drawAirportGeometry(ap, flight, view, projection, cameraPos)

            // Draw GLB terminal, control tower, and palm trees when close enough (< 8 km)
            if (dx * dx + dz * dz < 8500f * 8500f) {
                drawAirportGlbProps(ap, view, projection, cameraPos, terminalModel, towerModel, palmModel)
            }
        }

        // Draw active mission waypoint beacons in 3D sky
        drawWaypointBeacons(flight, view, projection, cameraPos)
    }

    private fun drawAirportGeometry(
        ap: HaitiAirport,
        flight: FlightSimulation,
        view: FloatArray,
        projection: FloatArray,
        cameraPos: FloatArray
    ) {
        GLES30.glUseProgram(program)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUniform3fv(uCameraPosLoc, 1, cameraPos, 0)
        GLES30.glUniform1f(uFogDensityLoc, 0.000040f)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cubeVbo)
        GLES30.glEnableVertexAttribArray(aPositionLoc)
        GLES30.glEnableVertexAttribArray(aNormalLoc)
        GLES30.glVertexAttribPointer(aPositionLoc, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glVertexAttribPointer(aNormalLoc, 3, GLES30.GL_FLOAT, false, 24, 12)

        Matrix.setIdentityM(airportMatrix, 0)
        Matrix.translateM(airportMatrix, 0, ap.worldX, ap.elevationMeters, ap.worldZ)
        // Rotate airport frame so -Z aligns with runwayHeadingDeg (0 deg = North = -Z)
        Matrix.rotateM(airportMatrix, 0, -ap.runwayHeadingDeg, 0f, 1f, 0f)

        val len = ap.runwayLengthMeters
        val wid = ap.runwayWidthMeters
        val halfLen = len * 0.5f

        // 1. Grass airfield clearing pad
        drawLocalBox(0f, -0.08f, 0f, wid * 3.8f, 0.16f, len * 1.12f, GRASS_PAD, view, projection)

        // 2. Main asphalt runway
        drawLocalBox(0f, 0.02f, 0f, wid, 0.10f, len, ASPHALT, view, projection)

        // 3. Parallel taxiway & terminal apron on the starboard (+X) side
        val apronOffsetX = wid * 0.5f + 78f
        drawLocalBox(wid * 0.5f + 32f, 0.01f, 0f, 16f, 0.08f, len * 0.86f, TAXIWAY, view, projection)
        // Connector taxiways
        drawLocalBox(wid * 0.5f + 16f, 0.01f, -halfLen * 0.72f, 34f, 0.08f, 16f, TAXIWAY, view, projection)
        drawLocalBox(wid * 0.5f + 16f, 0.01f, 0f, 34f, 0.08f, 16f, TAXIWAY, view, projection)
        drawLocalBox(wid * 0.5f + 16f, 0.01f, halfLen * 0.72f, 34f, 0.08f, 16f, TAXIWAY, view, projection)
        // Concrete apron
        drawLocalBox(apronOffsetX, 0.015f, -halfLen * 0.15f, 88f, 0.09f, 220f, APRON, view, projection)

        // 4. Centerline dashed markings
        val dashCount = (len / 75f).toInt().coerceIn(8, 36)
        for (i in 0 until dashCount) {
            val z = -halfLen + 55f + i * ((len - 110f) / dashCount)
            drawLocalBox(0f, 0.08f, z, 1.1f, 0.03f, 24f, WHITE_PAINT, view, projection)
        }

        // 5. Threshold piano keys at both ends
        for (bar in -3..3) {
            if (bar == 0) continue
            val bx = bar * (wid * 0.11f)
            drawLocalBox(bx, 0.08f, halfLen - 24f, 2.0f, 0.03f, 28f, WHITE_PAINT, view, projection)
            drawLocalBox(bx, 0.08f, -halfLen + 24f, 2.0f, 0.03f, 28f, WHITE_PAINT, view, projection)
        }

        // 6. Runway edge lights & threshold lights
        val edgeLights = if (quality == GraphicsQuality.LOW) 10 else 18
        for (i in 0..edgeLights) {
            val z = -halfLen + i * (len / edgeLights)
            drawLocalBox(-wid * 0.5f - 1.2f, 0.35f, z, 0.9f, 0.7f, 0.9f, EDGE_LIGHT, view, projection)
            drawLocalBox(wid * 0.5f + 1.2f, 0.35f, z, 0.9f, 0.7f, 0.9f, EDGE_LIGHT, view, projection)
        }
        // Green approach threshold lights (at +Z approach end) & red departure end lights
        for (k in -2..2) {
            drawLocalBox(k * (wid * 0.2f), 0.38f, halfLen, 1.1f, 0.7f, 1.1f, GREEN_LIGHT, view, projection)
            drawLocalBox(k * (wid * 0.2f), 0.38f, -halfLen, 1.1f, 0.7f, 1.1f, RED_LIGHT, view, projection)
        }

        // 7. PAPI Glideslope Indicator lights on left side of runway approach
        val snap = flight.hudState.value
        val gsDev = snap.glideslopeDeviationDeg
        for (i in 0..3) {
            val threshold = (i - 1.5f) * 0.8f
            val color = if (gsDev >= threshold) WHITE_PAINT else RED_LIGHT
            drawLocalBox(-wid * 0.5f - 8f - i * 4.5f, 0.65f, halfLen - 180f, 2.2f, 1.1f, 2.2f, color, view, projection)
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDisableVertexAttribArray(aNormalLoc)
        GLES30.glDisableVertexAttribArray(aPositionLoc)
    }

    private fun drawAirportGlbProps(
        ap: HaitiAirport,
        view: FloatArray,
        projection: FloatArray,
        cameraPos: FloatArray,
        terminalModel: GlbMesh?,
        towerModel: GlbMesh?,
        palmModel: GlbMesh?
    ) {
        val wid = ap.runwayWidthMeters
        val halfLen = ap.runwayLengthMeters * 0.5f
        val apronEdgeX = wid * 0.5f + 128f

        if (terminalModel != null) {
            val scale = 42f
            Matrix.setIdentityM(propMatrix, 0)
            Matrix.translateM(propMatrix, 0, ap.worldX, ap.elevationMeters, ap.worldZ)
            Matrix.rotateM(propMatrix, 0, -ap.runwayHeadingDeg, 0f, 1f, 0f)
            Matrix.translateM(propMatrix, 0, apronEdgeX, -terminalModel.minY * scale, -halfLen * 0.15f)
            Matrix.rotateM(propMatrix, 0, -90f, 0f, 1f, 0f)
            Matrix.scaleM(propMatrix, 0, scale, scale, scale)
            terminalModel.drawWithMatrix(propMatrix, view, projection, cameraPos)
        }

        if (towerModel != null) {
            val scale = 24f
            Matrix.setIdentityM(propMatrix, 0)
            Matrix.translateM(propMatrix, 0, ap.worldX, ap.elevationMeters, ap.worldZ)
            Matrix.rotateM(propMatrix, 0, -ap.runwayHeadingDeg, 0f, 1f, 0f)
            Matrix.translateM(propMatrix, 0, apronEdgeX + 18f, -towerModel.minY * scale, -halfLen * 0.15f - 95f)
            Matrix.scaleM(propMatrix, 0, scale, scale, scale)
            towerModel.drawWithMatrix(propMatrix, view, projection, cameraPos)
        }

        if (palmModel != null) {
            val palmCount = when (quality) {
                GraphicsQuality.LOW -> 4
                GraphicsQuality.MEDIUM -> 8
                GraphicsQuality.HIGH -> 12
            }
            val scale = 7.5f
            for (i in 0 until palmCount) {
                val side = if (i % 2 == 0) 1f else -1f
                val px = if (side > 0) apronEdgeX + 28f else -wid * 0.5f - 52f
                val pz = -halfLen * 0.45f + (i / 2) * 95f
                Matrix.setIdentityM(propMatrix, 0)
                Matrix.translateM(propMatrix, 0, ap.worldX, ap.elevationMeters, ap.worldZ)
                Matrix.rotateM(propMatrix, 0, -ap.runwayHeadingDeg, 0f, 1f, 0f)
                Matrix.translateM(propMatrix, 0, px, -palmModel.minY * scale, pz)
                Matrix.rotateM(propMatrix, 0, (i * 53f) % 360f, 0f, 1f, 0f)
                Matrix.scaleM(propMatrix, 0, scale, scale, scale)
                palmModel.drawWithMatrix(propMatrix, view, projection, cameraPos)
            }
        }
    }

    private fun drawWaypointBeacons(
        flight: FlightSimulation,
        view: FloatArray,
        projection: FloatArray,
        cameraPos: FloatArray
    ) {
        if (flight.inHangarMode) return
        val snap = flight.hudState.value
        val wps = snap.mission.waypoints
        val activeIdx = snap.activeWaypointIndex
        if (activeIdx >= wps.size) return

        val wp = wps[activeIdx]
        val dx = wp.worldX - cameraPos[0]
        val dz = wp.worldZ - cameraPos[2]
        if (dx * dx + dz * dz > 45_000f * 45_000f) return

        GLES30.glUseProgram(program)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUniform3fv(uCameraPosLoc, 1, cameraPos, 0)
        GLES30.glUniform1f(uFogDensityLoc, 0.000018f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cubeVbo)
        GLES30.glEnableVertexAttribArray(aPositionLoc)
        GLES30.glEnableVertexAttribArray(aNormalLoc)
        GLES30.glVertexAttribPointer(aPositionLoc, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glVertexAttribPointer(aNormalLoc, 3, GLES30.GL_FLOAT, false, 24, 12)

        val altM = wp.targetAltitudeFeet / 3.28084f
        Matrix.setIdentityM(airportMatrix, 0)
        Matrix.translateM(airportMatrix, 0, wp.worldX, altM, wp.worldZ)
        // Four glowing corner pillars forming a visual sky gate
        val r = 120f
        drawLocalBox(-r, 0f, 0f, 8f, 180f, 8f, WAYPOINT_AMBER, view, projection)
        drawLocalBox(r, 0f, 0f, 8f, 180f, 8f, WAYPOINT_AMBER, view, projection)
        drawLocalBox(0f, 90f, 0f, r * 2f, 8f, 8f, WAYPOINT_AMBER, view, projection)
        drawLocalBox(0f, -90f, 0f, r * 2f, 8f, 8f, WAYPOINT_AMBER, view, projection)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDisableVertexAttribArray(aNormalLoc)
        GLES30.glDisableVertexAttribArray(aPositionLoc)
    }

    private fun drawLocalBox(
        lx: Float, ly: Float, lz: Float,
        sx: Float, sy: Float, sz: Float,
        rgba: FloatArray,
        view: FloatArray,
        projection: FloatArray
    ) {
        Matrix.setIdentityM(boxModel, 0)
        Matrix.translateM(boxModel, 0, lx, ly, lz)
        Matrix.scaleM(boxModel, 0, sx * 0.5f, sy * 0.5f, sz * 0.5f)
        Matrix.multiplyMM(propMatrix, 0, airportMatrix, 0, boxModel, 0)
        Matrix.multiplyMM(viewModel, 0, view, 0, propMatrix, 0)
        Matrix.multiplyMM(mvp, 0, projection, 0, viewModel, 0)
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, propMatrix, 0)
        GLES30.glUniform4fv(uColorLoc, 1, rgba, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 36)
    }

    fun release() {
        if (cubeVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(cubeVbo), 0)
        if (program != 0) GLES30.glDeleteProgram(program)
        cubeVbo = 0
        program = 0
    }

    private fun buildUnitCube(): FloatArray {
        val raw = floatArrayOf(
            -1f,-1f,-1f, 1f,-1f,-1f, 1f,1f,-1f, -1f,-1f,-1f, 1f,1f,-1f, -1f,1f,-1f,
            -1f,-1f,1f, 1f,1f,1f, 1f,-1f,1f, -1f,-1f,1f, -1f,1f,1f, 1f,1f,1f,
            -1f,-1f,-1f, -1f,-1f,1f, 1f,-1f,1f, -1f,-1f,-1f, 1f,-1f,1f, 1f,-1f,-1f,
            -1f,1f,-1f, 1f,1f,1f, -1f,1f,1f, -1f,1f,-1f, 1f,1f,-1f, 1f,1f,1f,
            -1f,-1f,-1f, -1f,1f,1f, -1f,-1f,1f, -1f,-1f,-1f, -1f,1f,-1f, -1f,1f,1f,
            1f,-1f,-1f, 1f,-1f,1f, 1f,1f,1f, 1f,-1f,-1f, 1f,1f,1f, 1f,1f,-1f
        )
        val norms = arrayOf(
            floatArrayOf(0f, 0f, -1f), floatArrayOf(0f, 0f, 1f),
            floatArrayOf(0f, -1f, 0f), floatArrayOf(0f, 1f, 0f),
            floatArrayOf(-1f, 0f, 0f), floatArrayOf(1f, 0f, 0f)
        )
        val out = FloatArray(36 * 6)
        for (f in 0..5) {
            for (v in 0..5) {
                val src = (f * 6 + v) * 3
                val dst = (f * 6 + v) * 6
                out[dst] = raw[src]
                out[dst + 1] = raw[src + 1]
                out[dst + 2] = raw[src + 2]
                out[dst + 3] = norms[f][0]
                out[dst + 4] = norms[f][1]
                out[dst + 5] = norms[f][2]
            }
        }
        return out
    }

    private fun linkProgram(vsSrc: String, fsSrc: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Airport shader error: ${GLES30.glGetShaderInfoLog(s)}" }
            return s
        }
        val vs = compile(GLES30.GL_VERTEX_SHADER, vsSrc)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fsSrc)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, vs)
        GLES30.glAttachShader(p, fs)
        GLES30.glLinkProgram(p)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return p
    }

    companion object {
        private val GRASS_PAD = floatArrayOf(0.20f, 0.44f, 0.21f, 1f)
        private val ASPHALT = floatArrayOf(0.16f, 0.18f, 0.21f, 1f)
        private val TAXIWAY = floatArrayOf(0.22f, 0.24f, 0.27f, 1f)
        private val APRON = floatArrayOf(0.36f, 0.38f, 0.40f, 1f)
        private val WHITE_PAINT = floatArrayOf(0.95f, 0.96f, 0.93f, 1f)
        private val EDGE_LIGHT = floatArrayOf(0.98f, 0.88f, 0.48f, 1f)
        private val GREEN_LIGHT = floatArrayOf(0.18f, 0.94f, 0.42f, 1f)
        private val RED_LIGHT = floatArrayOf(0.96f, 0.22f, 0.20f, 1f)
        private val WAYPOINT_AMBER = floatArrayOf(1.0f, 0.62f, 0.14f, 0.72f)

        private const val VS = """
            #version 300 es
            uniform mat4 uMvp;
            uniform mat4 uModel;
            in vec3 aPosition;
            in vec3 aNormal;
            out vec3 vNormal;
            out vec3 vWorldPos;
            void main() {
                vec4 wp = uModel * vec4(aPosition, 1.0);
                vWorldPos = wp.xyz;
                vNormal = normalize(mat3(uModel) * aNormal);
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val FS = """
            #version 300 es
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uCameraPos;
            uniform float uFogDensity;
            in vec3 vNormal;
            in vec3 vWorldPos;
            out vec4 outColor;
            void main() {
                vec3 sunDir = normalize(vec3(0.45, 0.78, -0.42));
                float ndl = max(dot(normalize(vNormal), sunDir), 0.0);
                vec3 lit = uColor.rgb * (0.44 + 0.60 * ndl);
                float dist = length(uCameraPos - vWorldPos);
                float fog = 1.0 - exp(-dist * uFogDensity);
                fog = clamp(fog, 0.0, 0.92);
                vec3 fogColor = vec3(0.56, 0.80, 0.94);
                outColor = vec4(mix(lit, fogColor, fog), uColor.a);
            }
        """
    }
}
