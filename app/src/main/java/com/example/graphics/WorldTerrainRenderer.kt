package com.example.graphics

import android.opengl.GLES30
import android.opengl.Matrix
import com.example.data.GraphicsQuality
import com.example.data.HaitiGeography
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders the Caribbean sky dome, sunlit sea surface, dynamic snapped Haiti terrain mesh,
 * and floating cloud layer using GPU VBOs and atmospheric perspective.
 */
class WorldTerrainRenderer(private var quality: GraphicsQuality) {

    private var skyProgram = 0
    private var worldProgram = 0

    // Sky dome GPU buffer
    private var skyVbo = 0
    private var skyVertexCount = 0

    // Ocean quad GPU buffer
    private var oceanVbo = 0

    // Terrain dynamic grid VBO (snapped to world grid cells to eliminate vertex swimming)
    private var terrainVbo = 0
    private var terrainIbo = 0
    private var terrainIndexCount = 0
    private var gridHalf = quality.terrainGridHalfSize
    private var lastGridCenterX = Int.MIN_VALUE
    private var lastGridCenterZ = Int.MIN_VALUE
    private var terrainFloatData = FloatArray(0)
    private var terrainByteBuffer: FloatBuffer? = null

    // Cloud puff unit sphere/icosahedron VBO
    private var cloudVbo = 0
    private var cloudVertexCount = 0
    private val cloudPositions = mutableListOf<CloudCluster>()

    private val model = FloatArray(16)
    private val mvp = FloatArray(16)

    data class CloudCluster(
        val x: Float,
        val y: Float,
        val z: Float,
        val scaleX: Float,
        val scaleY: Float,
        val scaleZ: Float
    )

    fun init() {
        skyProgram = linkProgram(SKY_VS, SKY_FS)
        worldProgram = linkProgram(WORLD_VS, WORLD_FS)
        buildSkyDome()
        buildOceanQuad()
        buildCloudMesh()
        rebuildTerrainBuffers(quality)
        generateClouds(quality.cloudCount)
    }

    fun updateQuality(newQuality: GraphicsQuality) {
        if (newQuality == quality) return
        quality = newQuality
        lastGridCenterX = Int.MIN_VALUE
        lastGridCenterZ = Int.MIN_VALUE
        rebuildTerrainBuffers(newQuality)
        generateClouds(newQuality.cloudCount)
    }

    private fun buildSkyDome() {
        val rings = 12
        val sectors = 24
        val radius = 1.0f
        val verts = ArrayList<Float>()

        fun pushVertex(r: Int, s: Int) {
            val phi = Math.PI * 0.5 * (r.toFloat() / rings) - 0.12 // slightly below horizon
            val theta = 2.0 * Math.PI * (s.toFloat() / sectors)
            val y = sin(phi).toFloat() * radius
            val cosPhi = cos(phi).toFloat() * radius
            val x = (cosPhi * cos(theta)).toFloat()
            val z = (cosPhi * sin(theta)).toFloat()
            verts.add(x); verts.add(y); verts.add(z)
        }

        for (r in 0 until rings) {
            for (s in 0 until sectors) {
                pushVertex(r, s)
                pushVertex(r + 1, s)
                pushVertex(r + 1, s + 1)

                pushVertex(r, s)
                pushVertex(r + 1, s + 1)
                pushVertex(r, s + 1)
            }
        }
        skyVertexCount = verts.size / 3
        val arr = verts.toFloatArray()
        val buf = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(arr).position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        skyVbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, arr.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun buildOceanQuad() {
        val ext = 65_000f
        // pos(3), normal(3), color(3)
        val data = floatArrayOf(
            -ext, 0f, -ext, 0f, 1f, 0f, 0.05f, 0.28f, 0.48f,
            -ext, 0f,  ext, 0f, 1f, 0f, 0.05f, 0.28f, 0.48f,
             ext, 0f,  ext, 0f, 1f, 0f, 0.05f, 0.28f, 0.48f,
            -ext, 0f, -ext, 0f, 1f, 0f, 0.05f, 0.28f, 0.48f,
             ext, 0f,  ext, 0f, 1f, 0f, 0.05f, 0.28f, 0.48f,
             ext, 0f, -ext, 0f, 1f, 0f, 0.05f, 0.28f, 0.48f
        )
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(data).position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        oceanVbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, oceanVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun buildCloudMesh() {
        // Low-poly smooth cloud ellipsoid built from UV sphere
        val stacks = 5
        val slices = 8
        val verts = ArrayList<Float>()
        fun addVert(lat: Double, lon: Double) {
            val nx = (cos(lat) * cos(lon)).toFloat()
            val ny = sin(lat).toFloat()
            val nz = (cos(lat) * sin(lon)).toFloat()
            verts.add(nx); verts.add(ny); verts.add(nz)
            verts.add(nx); verts.add(ny); verts.add(nz)
            verts.add(0.95f); verts.add(0.97f); verts.add(1.0f)
        }
        for (i in 0 until stacks) {
            val lat0 = Math.PI * (-0.5 + i.toDouble() / stacks)
            val lat1 = Math.PI * (-0.5 + (i + 1).toDouble() / stacks)
            for (j in 0 until slices) {
                val lon0 = 2.0 * Math.PI * j.toDouble() / slices
                val lon1 = 2.0 * Math.PI * (j + 1).toDouble() / slices
                addVert(lat0, lon0); addVert(lat1, lon0); addVert(lat1, lon1)
                addVert(lat0, lon0); addVert(lat1, lon1); addVert(lat0, lon1)
            }
        }
        cloudVertexCount = verts.size / 9
        val arr = verts.toFloatArray()
        val buf = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(arr).position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        cloudVbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cloudVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, arr.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun generateClouds(count: Int) {
        cloudPositions.clear()
        // Distribute clouds across Haiti airspace (MTPP -> MTCH -> MTCA -> MTJE)
        var seed = 42197L
        fun nextRand(): Float {
            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return (seed and 0xFFFF).toFloat() / 65535f
        }
        for (i in 0 until count) {
            val ap = HaitiGeography.airports[i % HaitiGeography.airports.size]
            val offsetX = (nextRand() - 0.5f) * 48_000f
            val offsetZ = (nextRand() - 0.5f) * 48_000f
            val alt = 1150f + nextRand() * 1400f
            val sx = 900f + nextRand() * 1800f
            val sy = 140f + nextRand() * 160f
            val sz = 800f + nextRand() * 1400f
            cloudPositions.add(CloudCluster(ap.worldX + offsetX, alt, ap.worldZ + offsetZ, sx, sy, sz))
        }
    }

    private fun rebuildTerrainBuffers(q: GraphicsQuality) {
        if (terrainVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(terrainVbo), 0)
        if (terrainIbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(terrainIbo), 0)

        gridHalf = q.terrainGridHalfSize
        val dim = gridHalf * 2 + 1
        terrainFloatData = FloatArray(dim * dim * 9)
        terrainByteBuffer = ByteBuffer.allocateDirect(terrainFloatData.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()

        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        terrainVbo = ids[0]
        terrainIbo = ids[1]

        val indices = ShortArray((dim - 1) * (dim - 1) * 6)
        var ptr = 0
        for (r in 0 until dim - 1) {
            for (c in 0 until dim - 1) {
                val i0 = (r * dim + c).toShort()
                val i1 = (r * dim + c + 1).toShort()
                val i2 = ((r + 1) * dim + c).toShort()
                val i3 = ((r + 1) * dim + c + 1).toShort()
                indices[ptr++] = i0; indices[ptr++] = i2; indices[ptr++] = i1
                indices[ptr++] = i1; indices[ptr++] = i2; indices[ptr++] = i3
            }
        }
        terrainIndexCount = indices.size
        val idxBuf = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        idxBuf.put(indices).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, terrainIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, idxBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrainVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, terrainFloatData.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun updateTerrainGridIfMoved(focusX: Float, focusZ: Float) {
        val cellSize = 1100f
        val cx = floor(focusX / cellSize).toInt()
        val cz = floor(focusZ / cellSize).toInt()
        if (cx == lastGridCenterX && cz == lastGridCenterZ) return
        lastGridCenterX = cx
        lastGridCenterZ = cz

        val dim = gridHalf * 2 + 1
        var cursor = 0
        for (r in -gridHalf..gridHalf) {
            val z = (cz + r) * cellSize
            for (c in -gridHalf..gridHalf) {
                val x = (cx + c) * cellSize
                val elev = HaitiGeography.terrainElevationMeters(x, z)
                // Keep land slightly above sea level and water slightly below 0 so ocean quad cleanly takes over
                val y = if (elev <= 0.1f) -3.5f else elev

                val dx = (HaitiGeography.terrainElevationMeters(x + 250f, z) - HaitiGeography.terrainElevationMeters(x - 250f, z)) / 500f
                val dz = (HaitiGeography.terrainElevationMeters(x, z + 250f) - HaitiGeography.terrainElevationMeters(x, z - 250f)) / 500f
                val invLen = 1f / kotlin.math.sqrt(dx * dx + 1f + dz * dz)

                // Biome vertex colors (Haitian coastal reefs, valleys, mountains)
                val cr: Float
                val cg: Float
                val cb: Float
                when {
                    elev <= 0.5f -> { cr = 0.06f; cg = 0.34f; cb = 0.50f } // Turquoise coastal water
                    elev < 22f -> { cr = 0.32f; cg = 0.48f; cb = 0.24f } // Coastal palm lowlands
                    elev < 280f -> { cr = 0.18f; cg = 0.42f; cb = 0.19f } // Lush green plains
                    elev < 780f -> { cr = 0.24f; cg = 0.39f; cb = 0.20f } // Mountain slopes
                    else -> { cr = 0.34f; cg = 0.38f; cb = 0.28f } // High Massif ridges
                }

                terrainFloatData[cursor++] = x
                terrainFloatData[cursor++] = y
                terrainFloatData[cursor++] = z
                terrainFloatData[cursor++] = -dx * invLen
                terrainFloatData[cursor++] = invLen
                terrainFloatData[cursor++] = -dz * invLen
                terrainFloatData[cursor++] = cr
                terrainFloatData[cursor++] = cg
                terrainFloatData[cursor++] = cb
            }
        }

        val buf = terrainByteBuffer ?: return
        buf.clear()
        buf.put(terrainFloatData)
        buf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrainVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, terrainFloatData.size * 4, buf)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun drawSkyAndWorld(
        view: FloatArray,
        projection: FloatArray,
        cameraPos: FloatArray,
        focusX: Float,
        focusZ: Float
    ) {
        updateTerrainGridIfMoved(focusX, focusZ)

        // 1. Sky dome (centered on camera, depth write off)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(skyProgram)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, cameraPos[0], cameraPos[1], cameraPos[2])
        Matrix.scaleM(model, 0, 80_000f, 80_000f, 80_000f)
        val viewModel = FloatArray(16)
        Matrix.multiplyMM(viewModel, 0, view, 0, model, 0)
        Matrix.multiplyMM(mvp, 0, projection, 0, viewModel, 0)
        val skyMvpLoc = GLES30.glGetUniformLocation(skyProgram, "uMvp")
        val skyPosLoc = GLES30.glGetAttribLocation(skyProgram, "aPosition")
        GLES30.glUniformMatrix4fv(skyMvpLoc, 1, false, mvp, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glEnableVertexAttribArray(skyPosLoc)
        GLES30.glVertexAttribPointer(skyPosLoc, 3, GLES30.GL_FLOAT, false, 12, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, skyVertexCount)
        GLES30.glDisableVertexAttribArray(skyPosLoc)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDepthMask(true)

        // 2. World shader setup for ocean, terrain, and clouds
        GLES30.glUseProgram(worldProgram)
        val aPos = GLES30.glGetAttribLocation(worldProgram, "aPosition")
        val aNorm = GLES30.glGetAttribLocation(worldProgram, "aNormal")
        val aCol = GLES30.glGetAttribLocation(worldProgram, "aColor")
        val uMvp = GLES30.glGetUniformLocation(worldProgram, "uMvp")
        val uModel = GLES30.glGetUniformLocation(worldProgram, "uModel")
        val uCam = GLES30.glGetUniformLocation(worldProgram, "uCameraPos")
        val uFogDensity = GLES30.glGetUniformLocation(worldProgram, "uFogDensity")

        GLES30.glUniform3fv(uCam, 1, cameraPos, 0)
        GLES30.glUniform1f(uFogDensity, 0.000038f)

        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glEnableVertexAttribArray(aNorm)
        GLES30.glEnableVertexAttribArray(aCol)

        // 2a. Ocean plane centered horizontally under camera
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, cameraPos[0], 0f, cameraPos[2])
        Matrix.multiplyMM(viewModel, 0, view, 0, model, 0)
        Matrix.multiplyMM(mvp, 0, projection, 0, viewModel, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, oceanVbo)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 36, 0)
        GLES30.glVertexAttribPointer(aNorm, 3, GLES30.GL_FLOAT, false, 36, 12)
        GLES30.glVertexAttribPointer(aCol, 3, GLES30.GL_FLOAT, false, 36, 24)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)

        // 2b. Snapped Haiti terrain mesh
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        Matrix.setIdentityM(model, 0)
        Matrix.multiplyMM(mvp, 0, projection, 0, view, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrainVbo)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 36, 0)
        GLES30.glVertexAttribPointer(aNorm, 3, GLES30.GL_FLOAT, false, 36, 12)
        GLES30.glVertexAttribPointer(aCol, 3, GLES30.GL_FLOAT, false, 36, 24)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, terrainIbo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, terrainIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)

        // 2c. Clouds within 40 km draw distance
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cloudVbo)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 36, 0)
        GLES30.glVertexAttribPointer(aNorm, 3, GLES30.GL_FLOAT, false, 36, 12)
        GLES30.glVertexAttribPointer(aCol, 3, GLES30.GL_FLOAT, false, 36, 24)
        for (c in cloudPositions) {
            val dx = c.x - cameraPos[0]
            val dz = c.z - cameraPos[2]
            if (dx * dx + dz * dz > 40_000f * 40_000f) continue
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, c.x, c.y, c.z)
            Matrix.scaleM(model, 0, c.scaleX, c.scaleY, c.scaleZ)
            Matrix.multiplyMM(viewModel, 0, view, 0, model, 0)
            Matrix.multiplyMM(mvp, 0, projection, 0, viewModel, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
            GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cloudVertexCount)
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDisableVertexAttribArray(aCol)
        GLES30.glDisableVertexAttribArray(aNorm)
        GLES30.glDisableVertexAttribArray(aPos)
    }

    fun release() {
        val bufs = listOf(skyVbo, oceanVbo, terrainVbo, terrainIbo, cloudVbo).filter { it != 0 }.toIntArray()
        if (bufs.isNotEmpty()) GLES30.glDeleteBuffers(bufs.size, bufs, 0)
        skyVbo = 0; oceanVbo = 0; terrainVbo = 0; terrainIbo = 0; cloudVbo = 0
        if (skyProgram != 0) GLES30.glDeleteProgram(skyProgram)
        if (worldProgram != 0) GLES30.glDeleteProgram(worldProgram)
        skyProgram = 0; worldProgram = 0
    }

    private fun linkProgram(vsSrc: String, fsSrc: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "World shader error: ${GLES30.glGetShaderInfoLog(s)}" }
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
        private const val SKY_VS = """
            #version 300 es
            uniform mat4 uMvp;
            in vec3 aPosition;
            out vec3 vDir;
            void main() {
                vDir = normalize(aPosition);
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val SKY_FS = """
            #version 300 es
            precision mediump float;
            in vec3 vDir;
            out vec4 outColor;
            void main() {
                float h = clamp(vDir.y, 0.0, 1.0);
                vec3 horizon = vec3(0.56, 0.80, 0.94);
                vec3 midSky = vec3(0.20, 0.52, 0.82);
                vec3 zenith = vec3(0.06, 0.24, 0.52);
                vec3 sky = mix(horizon, midSky, smoothstep(0.0, 0.28, h));
                sky = mix(sky, zenith, smoothstep(0.25, 0.95, h));
                vec3 sunDir = normalize(vec3(0.45, 0.78, -0.42));
                float sunDot = max(dot(normalize(vDir), sunDir), 0.0);
                sky += vec3(1.0, 0.88, 0.65) * pow(sunDot, 24.0) * 0.35;
                sky += vec3(1.0, 0.95, 0.85) * smoothstep(0.996, 0.999, sunDot);
                outColor = vec4(sky, 1.0);
            }
        """

        private const val WORLD_VS = """
            #version 300 es
            uniform mat4 uMvp;
            uniform mat4 uModel;
            in vec3 aPosition;
            in vec3 aNormal;
            in vec3 aColor;
            out vec3 vNormal;
            out vec3 vColor;
            out vec3 vWorldPos;
            void main() {
                vec4 wp = uModel * vec4(aPosition, 1.0);
                vWorldPos = wp.xyz;
                vNormal = normalize(mat3(uModel) * aNormal);
                vColor = aColor;
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val WORLD_FS = """
            #version 300 es
            precision mediump float;
            uniform vec3 uCameraPos;
            uniform float uFogDensity;
            in vec3 vNormal;
            in vec3 vColor;
            in vec3 vWorldPos;
            out vec4 outColor;
            void main() {
                vec3 sunDir = normalize(vec3(0.45, 0.78, -0.42));
                float ndl = max(dot(normalize(vNormal), sunDir), 0.0);
                vec3 lit = vColor * (0.42 + 0.64 * ndl);
                float dist = length(uCameraPos - vWorldPos);
                float fog = 1.0 - exp(-dist * uFogDensity);
                fog = clamp(fog, 0.0, 0.96);
                vec3 fogColor = vec3(0.56, 0.80, 0.94);
                outColor = vec4(mix(lit, fogColor, fog), 1.0);
            }
        """
    }
}
