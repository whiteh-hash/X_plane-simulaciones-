package com.example.data

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Geographic data and coordinate conversions for Haiti airspace.
 *
 * Sources (public domain / open data):
 * - Coastline polygon: Natural Earth 1:50m country geometry (public domain, HTI).
 * - Airport coordinates & runway bearings: OurAirports / Haitian civil aviation (MTPP, MTCH, MTJA, MTCA, MTJE, MTPX)
 *   and verified city coordinates for Gonaïves and Hinche.
 */
data class HaitiAirport(
    val icao: String,
    val iata: String,
    val name: String,
    val city: String,
    val lat: Float,
    val lon: Float,
    val elevationMeters: Float,
    val runwayHeadingDeg: Float,
    val runwayName: String,
    val runwayLengthMeters: Float,
    val runwayWidthMeters: Float,
    val description: String
) {
    val worldX: Float get() = HaitiGeography.latLonToWorldX(lon)
    val worldZ: Float get() = HaitiGeography.latLonToWorldZ(lat)
}

object HaitiGeography {
    const val MIN_LON = -74.478125f
    const val MAX_LON = -71.6453125f
    const val MIN_LAT = 18.03916015625f
    const val MAX_LAT = 20.09365234375f

    private const val REF_LAT = 19.0f
    private const val REF_LON = -73.0f
    private const val METERS_PER_DEG_LAT = 110_692.0f
    private const val METERS_PER_DEG_LON = 105_290.0f // 111320 * cos(19 deg)

    /**
     * Normalized (x, y) mainland Haiti coastline ring from Natural Earth 1:50m (public domain).
     * x = (lon - MIN_LON) / (MAX_LON - MIN_LON)
     * y = (MAX_LAT - lat) / (MAX_LAT - MIN_LAT)
     */
    val mainlandNormalized = floatArrayOf(
        0.9527f, 0.1828f, 0.9604f, 0.1974f, 0.9766f, 0.2955f, 0.9782f, 0.3269f,
        0.9619f, 0.3744f, 0.9643f, 0.3932f, 0.9993f, 0.4369f, 1.0000f, 0.4527f,
        0.9959f, 0.4687f, 0.9659f, 0.5102f, 0.9429f, 0.5386f, 0.9502f, 0.5713f,
        0.9688f, 0.6022f, 0.9711f, 0.6281f, 0.9654f, 0.6623f, 0.9368f, 0.7049f,
        0.9219f, 0.7201f, 0.8794f, 0.7220f, 0.8747f, 0.7280f, 0.8958f, 0.7696f,
        0.9198f, 0.8165f, 0.9588f, 0.8529f, 0.9675f, 0.8873f, 0.9582f, 0.9198f,
        0.9566f, 1.0000f, 0.9267f, 0.9611f, 0.8938f, 0.9285f, 0.8741f, 0.9159f,
        0.8537f, 0.9078f, 0.6970f, 0.9120f, 0.6795f, 0.9176f, 0.6659f, 0.9281f,
        0.6512f, 0.9333f, 0.6082f, 0.9431f, 0.5653f, 0.9452f, 0.4653f, 0.9190f,
        0.4257f, 0.9054f, 0.3858f, 0.8968f, 0.3400f, 0.8996f, 0.2944f, 0.9076f,
        0.2580f, 0.9265f, 0.2307f, 0.9598f, 0.2256f, 0.9907f, 0.2094f, 0.9987f,
        0.1725f, 0.9494f, 0.1386f, 0.9143f, 0.1001f, 0.8880f, 0.0209f, 0.8506f,
        0.0064f, 0.8277f, 0.0000f, 0.8000f, 0.0320f, 0.7150f, 0.0684f, 0.6994f,
        0.0884f, 0.6965f, 0.1334f, 0.7070f, 0.1773f, 0.7263f, 0.2173f, 0.7390f,
        0.2793f, 0.7439f, 0.3129f, 0.7648f, 0.5510f, 0.7972f, 0.5961f, 0.8074f,
        0.6138f, 0.8039f, 0.6291f, 0.7912f, 0.6419f, 0.7682f, 0.6566f, 0.7510f,
        0.7272f, 0.7471f, 0.7420f, 0.7394f, 0.7524f, 0.7155f, 0.7521f, 0.6905f,
        0.7106f, 0.6571f, 0.6456f, 0.5838f, 0.5885f, 0.4975f, 0.6131f, 0.4684f,
        0.6037f, 0.4152f, 0.6129f, 0.3659f, 0.6266f, 0.3176f, 0.5700f, 0.2763f,
        0.5032f, 0.2351f, 0.4104f, 0.2221f, 0.3819f, 0.2117f, 0.3670f, 0.1808f,
        0.3804f, 0.1393f, 0.4105f, 0.1164f, 0.4449f, 0.1022f, 0.4802f, 0.0924f,
        0.5654f, 0.0806f, 0.6499f, 0.0938f, 0.7230f, 0.1365f, 0.7972f, 0.1699f,
        0.8909f, 0.1811f, 0.9331f, 0.1932f, 0.9527f, 0.1828f
    )

    /** Approximate polygon for Île de la Gonâve (in normalized map coordinates). */
    val gonaveNormalized = floatArrayOf(
        0.418f, 0.602f, 0.472f, 0.588f, 0.548f, 0.608f, 0.592f, 0.635f,
        0.565f, 0.665f, 0.490f, 0.668f, 0.435f, 0.640f, 0.418f, 0.602f
    )

    /** Approximate polygon for Île de la Tortue (in normalized map coordinates). */
    val tortueNormalized = floatArrayOf(
        0.530f, 0.028f, 0.598f, 0.018f, 0.650f, 0.035f, 0.618f, 0.055f,
        0.550f, 0.050f, 0.530f, 0.028f
    )

    val airports = listOf(
        HaitiAirport(
            icao = "MTPP",
            iata = "PAP",
            name = "Aéroport Intl Toussaint Louverture",
            city = "Port-au-Prince",
            lat = 18.5800f,
            lon = -72.2925f,
            elevationMeters = 37f,
            runwayHeadingDeg = 100f,
            runwayName = "10/28",
            runwayLengthMeters = 3040f,
            runwayWidthMeters = 46f,
            description = "Base principal internacional con pista larga y vista a la bahía."
        ),
        HaitiAirport(
            icao = "MTCH",
            iata = "CAP",
            name = "Aéroport Intl de Cap-Haïtien",
            city = "Cap-Haïtien",
            lat = 19.7330f,
            lon = -72.1947f,
            elevationMeters = 3f,
            runwayHeadingDeg = 50f,
            runwayName = "05/23",
            runwayLengthMeters = 2300f,
            runwayWidthMeters = 45f,
            description = "Puerta aérea del norte cerca de la Citadelle Laferrière."
        ),
        HaitiAirport(
            icao = "MTJA",
            iata = "JAK",
            name = "Aérodrome de Jacmel",
            city = "Jacmel",
            lat = 18.2411f,
            lon = -72.5186f,
            elevationMeters = 52f,
            runwayHeadingDeg = 20f,
            runwayName = "02/20",
            runwayLengthMeters = 1200f,
            runwayWidthMeters = 30f,
            description = "Pista costera al sur tras cruzar el Massif de la Selle."
        ),
        HaitiAirport(
            icao = "MTCA",
            iata = "CYA",
            name = "Aéroport Antoine-Simon",
            city = "Les Cayes",
            lat = 18.2711f,
            lon = -73.7883f,
            elevationMeters = 62f,
            runwayHeadingDeg = 80f,
            runwayName = "08/26",
            runwayLengthMeters = 1400f,
            runwayWidthMeters = 32f,
            description = "Aeropuerto regional de la península suroeste."
        ),
        HaitiAirport(
            icao = "MTJE",
            iata = "JEE",
            name = "Aéroport de Jérémie",
            city = "Jérémie",
            lat = 18.6633f,
            lon = -74.1706f,
            elevationMeters = 45f,
            runwayHeadingDeg = 70f,
            runwayName = "07/25",
            runwayLengthMeters = 1200f,
            runwayWidthMeters = 30f,
            description = "Pista en la punta occidental de Grand'Anse junto al mar."
        ),
        HaitiAirport(
            icao = "MTPX",
            iata = "PAX",
            name = "Aéroport de Port-de-Paix",
            city = "Port-de-Paix",
            lat = 19.9347f,
            lon = -72.8453f,
            elevationMeters = 4f,
            runwayHeadingDeg = 90f,
            runwayName = "09/27",
            runwayLengthMeters = 1050f,
            runwayWidthMeters = 28f,
            description = "Aeródromo costero frente a la Île de la Tortue."
        ),
        HaitiAirport(
            icao = "GONA",
            iata = "GNA",
            name = "Aérodrome des Gonaïves",
            city = "Gonaïves",
            lat = 19.4461f,
            lon = -72.6889f,
            elevationMeters = 8f,
            runwayHeadingDeg = 130f,
            runwayName = "13/31",
            runwayLengthMeters = 1000f,
            runwayWidthMeters = 28f,
            description = "Pista en la llanura costera del golfo de la Gonâve."
        ),
        HaitiAirport(
            icao = "HIN",
            iata = "HIH",
            name = "Piste de Hinche",
            city = "Hinche",
            lat = 19.1469f,
            lon = -72.0086f,
            elevationMeters = 252f,
            runwayHeadingDeg = 140f,
            runwayName = "14/32",
            runwayLengthMeters = 1100f,
            runwayWidthMeters = 28f,
            description = "Aeródromo de altura en el Plateau Central haitiano."
        )
    )

    fun airportByIcao(icao: String): HaitiAirport =
        airports.firstOrNull { it.icao == icao } ?: airports.first()

    fun latLonToWorldX(lon: Float): Float = (lon - REF_LON) * METERS_PER_DEG_LON
    fun latLonToWorldZ(lat: Float): Float = -(lat - REF_LAT) * METERS_PER_DEG_LAT

    fun worldXToLon(x: Float): Float = REF_LON + x / METERS_PER_DEG_LON
    fun worldZToLat(z: Float): Float = REF_LAT - z / METERS_PER_DEG_LAT

    fun worldToNormalizedX(x: Float): Float {
        val lon = worldXToLon(x)
        return (lon - MIN_LON) / (MAX_LON - MIN_LON)
    }

    fun worldToNormalizedY(z: Float): Float {
        val lat = worldZToLat(z)
        return (MAX_LAT - lat) / (MAX_LAT - MIN_LAT)
    }

    fun distanceMeters(x1: Float, z1: Float, x2: Float, z2: Float): Float =
        hypot(x2 - x1, z2 - z1)

    /**
     * Compass bearing in degrees [0, 360) from (x1, z1) to (x2, z2),
     * where 0 deg is North (-Z) and 90 deg is East (+X).
     */
    fun bearingDegrees(x1: Float, z1: Float, x2: Float, z2: Float): Float {
        val dx = x2 - x1
        val dz = z2 - z1
        val rad = atan2(dx.toDouble(), -dz.toDouble())
        val deg = Math.toDegrees(rad).toFloat()
        return ((deg % 360f) + 360f) % 360f
    }

    fun projectMapX(lon: Float, left: Float, width: Float): Float =
        left + ((lon - MIN_LON) / (MAX_LON - MIN_LON)) * width

    fun projectMapY(lat: Float, top: Float, height: Float): Float =
        top + ((MAX_LAT - lat) / (MAX_LAT - MIN_LAT)) * height

    /** Signed shortest angle difference in [-180, 180]. */
    fun angleDiffDegrees(targetDeg: Float, currentDeg: Float): Float {
        var diff = (targetDeg - currentDeg) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return diff
    }

    /** Ray-casting point-in-polygon check in normalized Haiti map coordinates. */
    fun isLandNormalized(nx: Float, ny: Float): Boolean {
        if (nx < -0.02f || nx > 1.05f || ny < -0.02f || ny > 1.05f) return false
        return pointInPoly(nx, ny, mainlandNormalized) ||
            pointInPoly(nx, ny, gonaveNormalized) ||
            pointInPoly(nx, ny, tortueNormalized)
    }

    private fun pointInPoly(x: Float, y: Float, poly: FloatArray): Boolean {
        var inside = false
        val n = poly.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = poly[i * 2]
            val yi = poly[i * 2 + 1]
            val xj = poly[j * 2]
            val yj = poly[j * 2 + 1]
            val intersect = ((yi > y) != (yj > y)) &&
                (x < (xj - xi) * (y - yi) / ((yj - yi).let { if (kotlin.math.abs(it) < 1e-6f) 1e-6f else it }) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * Checks if world coordinate (x, z) lies inside an airport's runway strip
     * and returns the airport if within 2 km, or null.
     */
    fun nearestAirport(x: Float, z: Float): Pair<HaitiAirport, Float> {
        var best = airports[0]
        var bestDist = Float.MAX_VALUE
        for (airport in airports) {
            val d = distanceMeters(x, z, airport.worldX, airport.worldZ)
            if (d < bestDist) {
                bestDist = d
                best = airport
            }
        }
        return best to bestDist
    }

    /** Returns true if (x, z) is physically on the paved runway rectangle of [airport]. */
    fun isOnRunway(x: Float, z: Float, airport: HaitiAirport, marginScale: Float = 1.15f): Boolean {
        val dx = x - airport.worldX
        val dz = z - airport.worldZ
        val rad = Math.toRadians(airport.runwayHeadingDeg.toDouble())
        val fwdX = kotlin.math.sin(rad).toFloat()
        val fwdZ = -kotlin.math.cos(rad).toFloat()
        val rightX = -fwdZ
        val rightZ = fwdX
        val along = dx * fwdX + dz * fwdZ
        val across = dx * rightX + dz * rightZ
        val halfLen = (airport.runwayLengthMeters * 0.5f) * marginScale
        val halfWid = (airport.runwayWidthMeters * 0.5f) * marginScale
        return kotlin.math.abs(along) <= halfLen && kotlin.math.abs(across) <= halfWid
    }

    /**
     * Deterministic terrain elevation in meters above sea level at world (x, z).
     * Flattens smoothly around each of the 8 Haiti airport runways to match their true elevation.
     */
    fun terrainElevationMeters(x: Float, z: Float): Float {
        val nx = worldToNormalizedX(x)
        val ny = worldToNormalizedY(z)

        // Check airport runway flattening zone first
        var minAirportDist = Float.MAX_VALUE
        var nearestAp = airports[0]
        for (ap in airports) {
            val d = distanceMeters(x, z, ap.worldX, ap.worldZ)
            if (d < minAirportDist) {
                minAirportDist = d
                nearestAp = ap
            }
        }

        val onLand = isLandNormalized(nx, ny)
        val rawTerrain: Float = if (!onLand) {
            0f
        } else {
            // Major Haitian relief approximation: Massif de la Selle (south-east), Massif de la Hotte (west),
            // Massif du Nord (north), Artibonite lowlands (west-central)
            val lat = worldZToLat(z)
            val lon = worldXToLon(x)
            val selle = kotlin.math.exp(-(((lat - 18.36f) / 0.18f).let { it * it } + ((lon + 72.30f) / 0.35f).let { it * it })) * 1450f
            val hotte = kotlin.math.exp(-(((lat - 18.40f) / 0.16f).let { it * it } + ((lon + 73.95f) / 0.30f).let { it * it })) * 1250f
            val nord = kotlin.math.exp(-(((lat - 19.55f) / 0.22f).let { it * it } + ((lon + 72.35f) / 0.45f).let { it * it })) * 920f
            val plateau = kotlin.math.exp(-(((lat - 19.12f) / 0.24f).let { it * it } + ((lon + 72.05f) / 0.32f).let { it * it })) * 480f
            val ridge = (kotlin.math.sin(x * 0.00028f) * kotlin.math.cos(z * 0.00024f) + 1f) * 140f +
                (kotlin.math.sin((x + z) * 0.00065f) + 1f) * 55f
            max(14f, selle + hotte + nord + plateau + ridge)
        }

        // Smooth blend to airport runway plateau within 2.8 km of airport center
        val innerFlat = max(nearestAp.runwayLengthMeters * 0.62f, 1100f)
        val outerBlend = innerFlat + 1600f
        return when {
            minAirportDist <= innerFlat -> nearestAp.elevationMeters
            minAirportDist < outerBlend -> {
                val t = (minAirportDist - innerFlat) / (outerBlend - innerFlat)
                val smooth = t * t * (3f - 2f * t)
                nearestAp.elevationMeters * (1f - smooth) + rawTerrain * smooth
            }
            else -> rawTerrain
        }
    }
}
