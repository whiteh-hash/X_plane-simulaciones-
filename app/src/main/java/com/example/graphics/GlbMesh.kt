package com.example.graphics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Optimized OpenGL ES 3.0 GLB 2.0 static-scene loader and renderer.
 *
 * Improvements over legacy loader:
 * - Uploads vertex attributes and indices to GPU VBOs/IBOs once at load time (zero per-frame CPU uploads).
 * - Uses 16-bit unsigned short indices when vertex count <= 65535 (halves index memory).
 * - Computes exact transformed AABB (minY, center, radius) for accurate ground placement & culling.
 * - Downsamples embedded 2048x2048 textures using BitmapFactory inSampleSize per GraphicsQuality
 *   to keep RAM footprint safe on 2-3 GB Android devices.
 * - Zero per-frame heap allocations inside draw().
 */
class GlbMesh(
    context: Context,
    assetPath: String,
    maxTextureDim: Int = 1024
) {
    private data class PrimitiveGpu(
        val vboId: Int,
        val iboId: Int,
        val indexCount: Int,
        val indexType: Int,
        val textureId: Int,
        val baseColor: FloatArray,
        val doubleSided: Boolean,
        val nodeMatrix: FloatArray
    )

    val minX: Float
    val maxX: Float
    val minY: Float
    val maxY: Float
    val minZ: Float
    val maxZ: Float
    val boundingRadius: Float

    private val primitives: List<PrimitiveGpu>
    private val program: Int
    private val aPositionLoc: Int
    private val aNormalLoc: Int
    private val aUvLoc: Int
    private val uMvpLoc: Int
    private val uModelLoc: Int
    private val uTextureLoc: Int
    private val uBaseColorLoc: Int
    private val uHasTextureLoc: Int
    private val uFogColorLoc: Int
    private val uFogDensityLoc: Int
    private val uCameraPosLoc: Int

    // Pre-allocated scratch matrices to guarantee 0 GC allocations during render
    private val tempWorld = FloatArray(16)
    private val tempViewModel = FloatArray(16)
    private val tempMvp = FloatArray(16)

    init {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        require(bytes.size >= 20) { "GLB truncated: $assetPath" }
        val glb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(glb.int == 0x46546C67) { "Invalid GLB magic: $assetPath" }
        require(glb.int == 2) { "Unsupported glTF version: $assetPath" }
        val totalLength = glb.int
        require(totalLength in 20..bytes.size) { "Invalid GLB length: $assetPath" }

        var jsonText = ""
        var binBuffer: ByteBuffer? = null
        while (glb.position() + 8 <= totalLength) {
            val chunkLen = glb.int
            val chunkType = glb.int
            require(chunkLen >= 0 && glb.position() + chunkLen <= totalLength) {
                "Corrupt GLB chunk in $assetPath"
            }
            when (chunkType) {
                0x4E4F534A -> {
                    val raw = ByteArray(chunkLen)
                    glb.get(raw)
                    jsonText = String(raw, Charsets.UTF_8)
                }
                0x004E4942 -> {
                    val slice = glb.slice().order(ByteOrder.LITTLE_ENDIAN)
                    slice.limit(chunkLen)
                    binBuffer = slice
                    glb.position(glb.position() + chunkLen)
                }
                else -> glb.position(glb.position() + chunkLen)
            }
        }

        val bin = binBuffer ?: error("Missing BIN chunk in $assetPath")
        val json = JSONObject(jsonText)
        val bufferViews = json.optJSONArray("bufferViews") ?: JSONArray()
        val accessors = json.optJSONArray("accessors") ?: JSONArray()
        val meshes = json.optJSONArray("meshes") ?: JSONArray()
        require(meshes.length() > 0) { "No meshes in $assetPath" }

        val textureCache = HashMap<Int, Int>()

        fun readFloats(accessorIdx: Int, expectedComponents: Int): FloatArray {
            val acc = accessors.getJSONObject(accessorIdx)
            val count = acc.getInt("count")
            val type = acc.getString("type")
            val comps = when (type) {
                "SCALAR" -> 1
                "VEC2" -> 2
                "VEC3" -> 3
                "VEC4" -> 4
                else -> error("Unsupported accessor type $type")
            }
            require(comps == expectedComponents) { "Component mismatch in $assetPath" }
            val out = FloatArray(count * comps)
            val bvIdx = acc.optInt("bufferView", -1)
            if (bvIdx < 0) return out
            val bv = bufferViews.getJSONObject(bvIdx)
            val compType = acc.getInt("componentType")
            val bpc = when (compType) {
                5120, 5121 -> 1
                5122, 5123 -> 2
                5125, 5126 -> 4
                else -> error("Unsupported componentType $compType")
            }
            val stride = bv.optInt("byteStride", comps * bpc)
            val base = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val normalized = acc.optBoolean("normalized", false)
            val data = bin.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) {
                for (j in 0 until comps) {
                    val off = base + i * stride + j * bpc
                    val value = when (compType) {
                        5120 -> data.get(off).toFloat().let { if (normalized) max(-1f, it / 127f) else it }
                        5121 -> (data.get(off).toInt() and 0xFF).toFloat().let { if (normalized) it / 255f else it }
                        5122 -> data.getShort(off).toFloat().let { if (normalized) max(-1f, it / 32767f) else it }
                        5123 -> (data.getShort(off).toInt() and 0xFFFF).toFloat().let { if (normalized) it / 65535f else it }
                        5125 -> (data.getInt(off).toLong() and 0xFFFFFFFFL).toFloat()
                        5126 -> data.getFloat(off)
                        else -> 0f
                    }
                    out[i * comps + j] = value
                }
            }
            return out
        }

        fun readIndices(accessorIdx: Int, vertexCount: Int): IntArray {
            val acc = accessors.getJSONObject(accessorIdx)
            val count = acc.getInt("count")
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val compType = acc.getInt("componentType")
            val bpc = when (compType) {
                5121 -> 1
                5123 -> 2
                5125 -> 4
                else -> error("Unsupported index componentType $compType")
            }
            val stride = bv.optInt("byteStride", bpc)
            val base = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val data = bin.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val out = IntArray(count)
            for (i in 0 until count) {
                val off = base + i * stride
                val v = when (compType) {
                    5121 -> data.get(off).toInt() and 0xFF
                    5123 -> data.getShort(off).toInt() and 0xFFFF
                    5125 -> data.getInt(off)
                    else -> 0
                }
                require(v in 0 until vertexCount) { "Index out of bounds in $assetPath" }
                out[i] = v
            }
            return out
        }

        fun loadTextureForMaterial(materialIndex: Int): Int {
            if (materialIndex < 0) return 0
            val materials = json.optJSONArray("materials") ?: return 0
            if (materialIndex >= materials.length()) return 0
            val pbr = materials.getJSONObject(materialIndex).optJSONObject("pbrMetallicRoughness") ?: return 0
            val texIdx = pbr.optJSONObject("baseColorTexture")?.optInt("index", -1) ?: -1
            if (texIdx < 0) return 0
            textureCache[texIdx]?.let { return it }

            return try {
                val texObj = json.getJSONArray("textures").getJSONObject(texIdx)
                val imgIdx = texObj.getInt("source")
                val imgObj = json.getJSONArray("images").getJSONObject(imgIdx)
                val imgBytes = if (imgObj.has("bufferView")) {
                    val bv = bufferViews.getJSONObject(imgObj.getInt("bufferView"))
                    val start = bv.optInt("byteOffset", 0)
                    val len = bv.getInt("byteLength")
                    ByteArray(len).also { buf ->
                        val dup = bin.duplicate()
                        dup.position(start)
                        dup.get(buf)
                    }
                } else {
                    val uri = imgObj.optString("uri", "")
                    if (!uri.startsWith("data:")) return 0
                    android.util.Base64.decode(uri.substringAfter("base64,"), android.util.Base64.DEFAULT)
                }

                // First pass: bounds only to compute downsampling for memory efficiency
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size, boundsOpts)
                var sampleSize = 1
                while (boundsOpts.outWidth / sampleSize > maxTextureDim ||
                    boundsOpts.outHeight / sampleSize > maxTextureDim
                ) {
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = if (maxTextureDim <= 512) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                }
                val bitmap = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size, decodeOpts) ?: return 0
                val ids = IntArray(1)
                GLES30.glGenTextures(1, ids, 0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                bitmap.recycle()
                textureCache[texIdx] = ids[0]
                ids[0]
            } catch (_: Exception) {
                0
            }
        }

        fun materialColor(materialIndex: Int): Pair<FloatArray, Boolean> {
            val materials = json.optJSONArray("materials") ?: return floatArrayOf(1f, 1f, 1f, 1f) to false
            if (materialIndex !in 0 until materials.length()) return floatArrayOf(1f, 1f, 1f, 1f) to false
            val mat = materials.getJSONObject(materialIndex)
            val doubleSided = mat.optBoolean("doubleSided", false)
            val factor = mat.optJSONObject("pbrMetallicRoughness")?.optJSONArray("baseColorFactor")
            val color = if (factor != null) {
                FloatArray(4) { i -> factor.optDouble(i, 1.0).toFloat() }
            } else {
                floatArrayOf(1f, 1f, 1f, 1f)
            }
            return color to doubleSided
        }

        fun identity(): FloatArray = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

        fun nodeTransform(node: JSONObject): FloatArray {
            val matArr = node.optJSONArray("matrix")
            if (matArr != null && matArr.length() == 16) {
                return FloatArray(16) { matArr.getDouble(it).toFloat() }
            }
            val t = node.optJSONArray("translation")
            val r = node.optJSONArray("rotation")
            val s = node.optJSONArray("scale")
            val tx = t?.optDouble(0, 0.0)?.toFloat() ?: 0f
            val ty = t?.optDouble(1, 0.0)?.toFloat() ?: 0f
            val tz = t?.optDouble(2, 0.0)?.toFloat() ?: 0f
            val qx = r?.optDouble(0, 0.0)?.toFloat() ?: 0f
            val qy = r?.optDouble(1, 0.0)?.toFloat() ?: 0f
            val qz = r?.optDouble(2, 0.0)?.toFloat() ?: 0f
            val qw = r?.optDouble(3, 1.0)?.toFloat() ?: 1f
            val sx = s?.optDouble(0, 1.0)?.toFloat() ?: 1f
            val sy = s?.optDouble(1, 1.0)?.toFloat() ?: 1f
            val sz = s?.optDouble(2, 1.0)?.toFloat() ?: 1f

            val out = identity()
            Matrix.translateM(out, 0, tx, ty, tz)
            val rot = identity()
            rot[0] = 1f - 2f * (qy * qy + qz * qz)
            rot[1] = 2f * (qx * qy + qz * qw)
            rot[2] = 2f * (qx * qz - qy * qw)
            rot[4] = 2f * (qx * qy - qz * qw)
            rot[5] = 1f - 2f * (qx * qx + qz * qz)
            rot[6] = 2f * (qy * qz + qx * qw)
            rot[8] = 2f * (qx * qz + qy * qw)
            rot[9] = 2f * (qy * qz - qx * qw)
            rot[10] = 1f - 2f * (qx * qx + qy * qy)
            Matrix.multiplyMM(out, 0, out, 0, rot, 0)
            Matrix.scaleM(out, 0, sx, sy, sz)
            return out
        }

        var bMinX = Float.MAX_VALUE
        var bMinY = Float.MAX_VALUE
        var bMinZ = Float.MAX_VALUE
        var bMaxX = -Float.MAX_VALUE
        var bMaxY = -Float.MAX_VALUE
        var bMaxZ = -Float.MAX_VALUE

        val list = ArrayList<PrimitiveGpu>()

        fun addMesh(meshIdx: Int, worldMat: FloatArray) {
            val mesh = meshes.getJSONObject(meshIdx)
            val prims = mesh.getJSONArray("primitives")
            for (pIdx in 0 until prims.length()) {
                val prim = prims.getJSONObject(pIdx)
                if (prim.optInt("mode", 4) != 4) continue
                val attrs = prim.getJSONObject("attributes")
                if (!attrs.has("POSITION")) continue

                val pos = readFloats(attrs.getInt("POSITION"), 3)
                val vertexCount = pos.size / 3
                val norm = if (attrs.has("NORMAL")) readFloats(attrs.getInt("NORMAL"), 3)
                else FloatArray(pos.size).also { arr -> for (k in 1 until arr.size step 3) arr[k] = 1f }
                val uv = if (attrs.has("TEXCOORD_0")) readFloats(attrs.getInt("TEXCOORD_0"), 2)
                else FloatArray(vertexCount * 2)

                val idx = if (prim.has("indices")) {
                    readIndices(prim.getInt("indices"), vertexCount)
                } else {
                    IntArray(vertexCount) { it }
                }

                // Update bounding box with transformed vertices
                val pt = FloatArray(4)
                val outPt = FloatArray(4)
                for (v in 0 until vertexCount) {
                    pt[0] = pos[v * 3]
                    pt[1] = pos[v * 3 + 1]
                    pt[2] = pos[v * 3 + 2]
                    pt[3] = 1f
                    Matrix.multiplyMV(outPt, 0, worldMat, 0, pt, 0)
                    bMinX = min(bMinX, outPt[0])
                    bMinY = min(bMinY, outPt[1])
                    bMinZ = min(bMinZ, outPt[2])
                    bMaxX = max(bMaxX, outPt[0])
                    bMaxY = max(bMaxY, outPt[1])
                    bMaxZ = max(bMaxZ, outPt[2])
                }

                // Interleave [pos(3), norm(3), uv(2)] = 8 floats = 32 bytes per vertex
                val interleaved = FloatArray(vertexCount * 8)
                for (v in 0 until vertexCount) {
                    val dst = v * 8
                    val pSrc = v * 3
                    val uSrc = v * 2
                    interleaved[dst] = pos[pSrc]
                    interleaved[dst + 1] = pos[pSrc + 1]
                    interleaved[dst + 2] = pos[pSrc + 2]
                    interleaved[dst + 3] = norm[pSrc]
                    interleaved[dst + 4] = norm[pSrc + 1]
                    interleaved[dst + 5] = norm[pSrc + 2]
                    interleaved[dst + 6] = uv[uSrc]
                    interleaved[dst + 7] = uv[uSrc + 1]
                }

                val vboBuf = ByteBuffer.allocateDirect(interleaved.size * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                        put(interleaved)
                        position(0)
                    }

                val buffers = IntArray(2)
                GLES30.glGenBuffers(2, buffers, 0)
                val vboId = buffers[0]
                val iboId = buffers[1]

                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
                GLES30.glBufferData(
                    GLES30.GL_ARRAY_BUFFER,
                    interleaved.size * 4,
                    vboBuf,
                    GLES30.GL_STATIC_DRAW
                )
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

                val useShort = vertexCount <= 65535
                val indexType = if (useShort) GLES30.GL_UNSIGNED_SHORT else GLES30.GL_UNSIGNED_INT
                if (useShort) {
                    val iboBuf: ShortBuffer = ByteBuffer.allocateDirect(idx.size * 2)
                        .order(ByteOrder.nativeOrder()).asShortBuffer().apply {
                            for (value in idx) put(value.toShort())
                            position(0)
                        }
                    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, iboId)
                    GLES30.glBufferData(
                        GLES30.GL_ELEMENT_ARRAY_BUFFER,
                        idx.size * 2,
                        iboBuf,
                        GLES30.GL_STATIC_DRAW
                    )
                } else {
                    val iboBuf = ByteBuffer.allocateDirect(idx.size * 4)
                        .order(ByteOrder.nativeOrder()).asIntBuffer().apply {
                            put(idx)
                            position(0)
                        }
                    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, iboId)
                    GLES30.glBufferData(
                        GLES30.GL_ELEMENT_ARRAY_BUFFER,
                        idx.size * 4,
                        iboBuf,
                        GLES30.GL_STATIC_DRAW
                    )
                }
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)

                val matIdx = prim.optInt("material", -1)
                val texId = loadTextureForMaterial(matIdx)
                val (color, doubleSided) = materialColor(matIdx)
                list.add(PrimitiveGpu(vboId, iboId, idx.size, indexType, texId, color, doubleSided, worldMat.copyOf()))
            }
        }

        val nodes = json.optJSONArray("nodes") ?: JSONArray()
        val visited = HashSet<Int>()
        fun visitNode(nodeIdx: Int, parent: FloatArray) {
            if (nodeIdx !in 0 until nodes.length() || !visited.add(nodeIdx)) return
            val node = nodes.getJSONObject(nodeIdx)
            val local = nodeTransform(node)
            val world = FloatArray(16)
            Matrix.multiplyMM(world, 0, parent, 0, local, 0)
            if (node.has("mesh")) addMesh(node.getInt("mesh"), world)
            val children = node.optJSONArray("children") ?: JSONArray()
            for (i in 0 until children.length()) visitNode(children.getInt(i), world)
            visited.remove(nodeIdx)
        }

        val scenes = json.optJSONArray("scenes")
        if (nodes.length() > 0 && scenes != null && scenes.length() > 0) {
            val sceneIdx = json.optInt("scene", 0).coerceIn(0, scenes.length() - 1)
            val roots = scenes.getJSONObject(sceneIdx).optJSONArray("nodes") ?: JSONArray()
            for (i in 0 until roots.length()) visitNode(roots.getInt(i), identity())
        } else {
            for (i in 0 until meshes.length()) addMesh(i, identity())
        }

        require(list.isNotEmpty()) { "No renderable primitives in $assetPath" }
        primitives = list

        if (bMinX > bMaxX) {
            bMinX = -1f; bMaxX = 1f; bMinY = -1f; bMaxY = 1f; bMinZ = -1f; bMaxZ = 1f
        }
        minX = bMinX; maxX = bMaxX
        minY = bMinY; maxY = bMaxY
        minZ = bMinZ; maxZ = bMaxZ
        val dx = (maxX - minX) * 0.5f
        val dy = (maxY - minY) * 0.5f
        val dz = (maxZ - minZ) * 0.5f
        boundingRadius = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)

        program = linkProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPositionLoc = GLES30.glGetAttribLocation(program, "aPosition")
        aNormalLoc = GLES30.glGetAttribLocation(program, "aNormal")
        aUvLoc = GLES30.glGetAttribLocation(program, "aUv")
        uMvpLoc = GLES30.glGetUniformLocation(program, "uMvp")
        uModelLoc = GLES30.glGetUniformLocation(program, "uModel")
        uTextureLoc = GLES30.glGetUniformLocation(program, "uTexture")
        uBaseColorLoc = GLES30.glGetUniformLocation(program, "uBaseColor")
        uHasTextureLoc = GLES30.glGetUniformLocation(program, "uHasTexture")
        uFogColorLoc = GLES30.glGetUniformLocation(program, "uFogColor")
        uFogDensityLoc = GLES30.glGetUniformLocation(program, "uFogDensity")
        uCameraPosLoc = GLES30.glGetUniformLocation(program, "uCameraPos")
    }

    fun drawWithMatrix(
        baseModelMatrix: FloatArray,
        view: FloatArray,
        projection: FloatArray,
        cameraPos: FloatArray,
        fogColor: FloatArray = DEFAULT_FOG_COLOR,
        fogDensity: Float = 0.000045f
    ) {
        GLES30.glUseProgram(program)
        GLES30.glUniform3fv(uFogColorLoc, 1, fogColor, 0)
        GLES30.glUniform1f(uFogDensityLoc, fogDensity)
        GLES30.glUniform3fv(uCameraPosLoc, 1, cameraPos, 0)

        GLES30.glEnableVertexAttribArray(aPositionLoc)
        GLES30.glEnableVertexAttribArray(aNormalLoc)
        GLES30.glEnableVertexAttribArray(aUvLoc)

        for (i in primitives.indices) {
            val prim = primitives[i]
            if (prim.doubleSided) {
                GLES30.glDisable(GLES30.GL_CULL_FACE)
            } else {
                GLES30.glEnable(GLES30.GL_CULL_FACE)
            }

            Matrix.multiplyMM(tempWorld, 0, baseModelMatrix, 0, prim.nodeMatrix, 0)
            Matrix.multiplyMM(tempViewModel, 0, view, 0, tempWorld, 0)
            Matrix.multiplyMM(tempMvp, 0, projection, 0, tempViewModel, 0)

            GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, tempMvp, 0)
            GLES30.glUniformMatrix4fv(uModelLoc, 1, false, tempWorld, 0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, prim.vboId)
            GLES30.glVertexAttribPointer(aPositionLoc, 3, GLES30.GL_FLOAT, false, 32, 0)
            GLES30.glVertexAttribPointer(aNormalLoc, 3, GLES30.GL_FLOAT, false, 32, 12)
            GLES30.glVertexAttribPointer(aUvLoc, 2, GLES30.GL_FLOAT, false, 32, 24)

            GLES30.glUniform4fv(uBaseColorLoc, 1, prim.baseColor, 0)
            GLES30.glUniform1i(uHasTextureLoc, if (prim.textureId != 0) 1 else 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, prim.textureId)
            GLES30.glUniform1i(uTextureLoc, 0)

            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, prim.iboId)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, prim.indexCount, prim.indexType, 0)
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES30.glDisableVertexAttribArray(aUvLoc)
        GLES30.glDisableVertexAttribArray(aNormalLoc)
        GLES30.glDisableVertexAttribArray(aPositionLoc)
    }

    fun release() {
        val textures = primitives.map { it.textureId }.filter { it != 0 }.distinct().toIntArray()
        if (textures.isNotEmpty()) GLES30.glDeleteTextures(textures.size, textures, 0)
        val bufs = IntArray(primitives.size * 2)
        primitives.forEachIndexed { idx, p ->
            bufs[idx * 2] = p.vboId
            bufs[idx * 2 + 1] = p.iboId
        }
        if (bufs.isNotEmpty()) GLES30.glDeleteBuffers(bufs.size, bufs, 0)
        if (program != 0) GLES30.glDeleteProgram(program)
    }

    private fun linkProgram(vsSource: String, fsSource: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Shader compile failed: ${GLES30.glGetShaderInfoLog(s)}" }
            return s
        }
        val vs = compile(GLES30.GL_VERTEX_SHADER, vsSource)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fsSource)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Program link failed: ${GLES30.glGetProgramInfoLog(prog)}" }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    companion object {
        val DEFAULT_FOG_COLOR = floatArrayOf(0.55f, 0.78f, 0.92f)

        private const val VERTEX_SHADER = """
            #version 300 es
            uniform mat4 uMvp;
            uniform mat4 uModel;
            in vec3 aPosition;
            in vec3 aNormal;
            in vec2 aUv;
            out vec3 vNormal;
            out vec2 vUv;
            out vec3 vWorldPos;
            void main() {
                vec4 wp = uModel * vec4(aPosition, 1.0);
                vWorldPos = wp.xyz;
                gl_Position = uMvp * vec4(aPosition, 1.0);
                vNormal = normalize(mat3(uModel) * aNormal);
                vUv = aUv;
            }
        """

        private const val FRAGMENT_SHADER = """
            #version 300 es
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec4 uBaseColor;
            uniform int uHasTexture;
            uniform vec3 uFogColor;
            uniform float uFogDensity;
            uniform vec3 uCameraPos;
            in vec3 vNormal;
            in vec2 vUv;
            in vec3 vWorldPos;
            out vec4 outColor;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 sunDir = normalize(vec3(0.45, 0.78, -0.42));
                vec3 viewDir = normalize(uCameraPos - vWorldPos);
                vec3 halfDir = normalize(sunDir + viewDir);
                float ndl = max(dot(n, sunDir), 0.0);
                float skyFill = 0.5 + 0.5 * n.y;
                float spec = pow(max(dot(n, halfDir), 0.0), 28.0) * 0.22;
                vec4 tex = uHasTexture == 1 ? texture(uTexture, vUv) : vec4(1.0);
                vec3 albedo = tex.rgb * uBaseColor.rgb;
                vec3 lit = albedo * (0.28 + 0.20 * skyFill + 0.72 * ndl) + vec3(spec);
                float dist = length(uCameraPos - vWorldPos);
                float fog = 1.0 - exp(-dist * uFogDensity);
                fog = clamp(fog, 0.0, 0.92);
                outColor = vec4(mix(lit, uFogColor, fog), tex.a * uBaseColor.a);
            }
        """
    }
}
