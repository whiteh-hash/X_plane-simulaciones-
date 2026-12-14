package com.example.data

enum class MissionType(val labelEs: String) {
    TRAINING_TAKEOFF("ENTRENAMIENTO DE DESPEGUE"),
    TRAINING_LANDING("ENTRENAMIENTO DE ATERRIZAJE"),
    PASSENGER("TRANSPORTE DE PASAJEROS"),
    CARGO("TRANSPORTE DE CARGA"),
    WAYPOINT_NAV("NAVEGACIÓN POR PUNTOS"),
    SHORT_HOP("VUELO CORTO"),
    REGIONAL("VUELO REGIONAL")
}

data class Waypoint(
    val code: String,
    val name: String,
    val worldX: Float,
    val worldZ: Float,
    val targetAltitudeFeet: Float,
    val captureRadiusMeters: Float = 2800f
)

data class HaitiMission(
    val id: String,
    val title: String,
    val subtitle: String,
    val type: MissionType,
    val departureIcao: String,
    val arrivalIcao: String,
    val allowedAircraftIds: List<Int>,
    val waypoints: List<Waypoint>,
    val minCruiseAltitudeFeet: Float,
    val xpReward: Int,
    val objectiveSummary: String,
    val failureSummary: String
) {
    val departure: HaitiAirport get() = HaitiGeography.airportByIcao(departureIcao)
    val arrival: HaitiAirport get() = HaitiGeography.airportByIcao(arrivalIcao)

    val directDistanceMeters: Float
        get() = HaitiGeography.distanceMeters(
            departure.worldX, departure.worldZ,
            arrival.worldX, arrival.worldZ
        )
}

object MissionCatalog {
    val all: List<HaitiMission> by lazy {
        val pap = HaitiGeography.airportByIcao("MTPP")
        val cap = HaitiGeography.airportByIcao("MTCH")
        val jak = HaitiGeography.airportByIcao("MTJA")
        val cya = HaitiGeography.airportByIcao("MTCA")
        val jee = HaitiGeography.airportByIcao("MTJE")
        val pax = HaitiGeography.airportByIcao("MTPX")
        val gna = HaitiGeography.airportByIcao("GONA")
        val hin = HaitiGeography.airportByIcao("HIN")

        listOf(
            HaitiMission(
                id = "train_takeoff_mtpp",
                title = "DESPEGUE EN PORT-AU-PRINCE",
                subtitle = "Circuito inicial sobre la bahía de Port-au-Prince",
                type = MissionType.TRAINING_TAKEOFF,
                departureIcao = "MTPP",
                arrivalIcao = "MTPP",
                allowedAircraftIds = listOf(0, 1, 2, 3),
                waypoints = listOf(
                    Waypoint("WP-BAY", "Bahía de Port-au-Prince", pap.worldX - 5500f, pap.worldZ - 3500f, 1800f, 2500f),
                    Waypoint("WP-FIN", "Aproximación MTPP", pap.worldX - 6500f, pap.worldZ + 1200f, 900f, 2500f)
                ),
                minCruiseAltitudeFeet = 1200f,
                xpReward = 220,
                objectiveSummary = "Despega de MTPP, cruza ambos puntos sobre la bahía a ≥1,200 ft y aterriza de regreso en la pista.",
                failureSummary = "Impacto fuera de pista, tasa de descenso >600 fpm o aterrizaje sin tren."
            ),
            HaitiMission(
                id = "south_coast_jacmel",
                title = "SALTO SUR A JACMEL",
                subtitle = "Vuelo corto cruzando el Massif de la Selle",
                type = MissionType.SHORT_HOP,
                departureIcao = "MTPP",
                arrivalIcao = "MTJA",
                allowedAircraftIds = listOf(0, 1, 2),
                waypoints = listOf(
                    Waypoint("WP-SEL", "Paso Massif de la Selle", (pap.worldX + jak.worldX) * 0.5f, (pap.worldZ + jak.worldZ) * 0.5f, 4500f, 3500f)
                ),
                minCruiseAltitudeFeet = 3500f,
                xpReward = 320,
                objectiveSummary = "Despega de MTPP, supera la cordillera (>3,500 ft) pasando por el punto WP-SEL y aterriza en Jacmel (MTJA).",
                failureSummary = "Colisión con terreno montañoso, aterrizaje excesivamente rápido o fuera de pista."
            ),
            HaitiMission(
                id = "north_express_cap",
                title = "EXPRESO DEL NORTE",
                subtitle = "Transporte de pasajeros a Cap-Haïtien vía Hinche",
                type = MissionType.PASSENGER,
                departureIcao = "MTPP",
                arrivalIcao = "MTCH",
                allowedAircraftIds = listOf(1, 2, 3),
                waypoints = listOf(
                    Waypoint("HIN", "VOR Hinche", hin.worldX, hin.worldZ, 6500f, 4500f)
                ),
                minCruiseAltitudeFeet = 4500f,
                xpReward = 480,
                objectiveSummary = "Transporta pasajeros desde MTPP pasando por el sector de Hinche y aterriza en Cap-Haïtien (MTCH).",
                failureSummary = "Aterrizaje duro (>600 fpm), sin tren de aterrizaje o agotamiento de combustible."
            ),
            HaitiMission(
                id = "cargo_les_cayes",
                title = "CARGA PENÍNSULA SUR",
                subtitle = "Suministros hacia Antoine-Simon, Les Cayes",
                type = MissionType.CARGO,
                departureIcao = "MTPP",
                arrivalIcao = "MTCA",
                allowedAircraftIds = listOf(0, 1, 2, 3),
                waypoints = listOf(
                    Waypoint("JAK", "Radial Jacmel", jak.worldX, jak.worldZ, 5000f, 5000f)
                ),
                minCruiseAltitudeFeet = 3000f,
                xpReward = 520,
                objectiveSummary = "Vuela con carga desde MTPP bordeando la costa sur por Jacmel hasta aterrizar en Les Cayes (MTCA).",
                failureSummary = "Impacto en mar o tierra o aterrizaje fuera de la pista de MTCA."
            ),
            HaitiMission(
                id = "landing_training_jeremie",
                title = "APROXIMACIÓN GRAND'ANSE",
                subtitle = "Entrenamiento de aterrizaje costero en Jérémie",
                type = MissionType.TRAINING_LANDING,
                departureIcao = "MTCA",
                arrivalIcao = "MTJE",
                allowedAircraftIds = listOf(0, 1, 2),
                waypoints = emptyList(),
                minCruiseAltitudeFeet = 2200f,
                xpReward = 350,
                objectiveSummary = "Despega de Les Cayes (MTCA), cruza la península occidental y realiza un aterrizaje suave en Jérémie (MTJE).",
                failureSummary = "Exceso de velocidad al tocar pista o impacto fuera del umbral."
            ),
            HaitiMission(
                id = "nav_northwest_tortue",
                title = "NAVEGACIÓN NOROESTE",
                subtitle = "Ruta por puntos: Gonaïves → Port-de-Paix → Cap-Haïtien",
                type = MissionType.WAYPOINT_NAV,
                departureIcao = "GONA",
                arrivalIcao = "MTCH",
                allowedAircraftIds = listOf(0, 1, 2),
                waypoints = listOf(
                    Waypoint("MTPX", "Faro Port-de-Paix", pax.worldX, pax.worldZ, 3500f, 3800f)
                ),
                minCruiseAltitudeFeet = 2500f,
                xpReward = 440,
                objectiveSummary = "Navega desde Gonaïves sobrevolando Port-de-Paix frente a la Île de la Tortue y aterriza en MTCH.",
                failureSummary = "Omitir el punto de referencia MTPX o accidente al aterrizar."
            ),
            HaitiMission(
                id = "regional_artibonite",
                title = "ENLACE PLATEAU CENTRAL",
                subtitle = "Vuelo regional de altitud hacia Hinche y Gonaïves",
                type = MissionType.REGIONAL,
                departureIcao = "MTPP",
                arrivalIcao = "GONA",
                allowedAircraftIds = listOf(0, 1, 2),
                waypoints = listOf(
                    Waypoint("HIN", "Pista Hinche", hin.worldX, hin.worldZ, 4500f, 3800f)
                ),
                minCruiseAltitudeFeet = 3500f,
                xpReward = 410,
                objectiveSummary = "Despega de MTPP, sobrevuela el Plateau Central en Hinche y desciende a la pista costera de Gonaïves.",
                failureSummary = "Colisión con montañas o aterrizaje fuera de pista."
            )
        )
    }

    fun buildCustomRoute(departureIcao: String, arrivalIcao: String): HaitiMission {
        val dep = HaitiGeography.airportByIcao(departureIcao)
        val arr = HaitiGeography.airportByIcao(arrivalIcao)
        val isCircuit = dep.icao == arr.icao
        val waypoints = if (isCircuit) {
            listOf(
                Waypoint("WP-CIR", "Circuito ${dep.iata}", dep.worldX + 4500f, dep.worldZ - 4500f, 2000f, 2800f)
            )
        } else {
            emptyList()
        }
        return HaitiMission(
            id = "custom_${dep.icao}_${arr.icao}",
            title = "RUTA ${dep.iata} → ${arr.iata}",
            subtitle = "Vuelo libre desde ${dep.city} hasta ${arr.city}",
            type = if (isCircuit) MissionType.TRAINING_TAKEOFF else MissionType.REGIONAL,
            departureIcao = dep.icao,
            arrivalIcao = arr.icao,
            allowedAircraftIds = listOf(0, 1, 2, 3),
            waypoints = waypoints,
            minCruiseAltitudeFeet = if (isCircuit) 1000f else 2000f,
            xpReward = 300,
            objectiveSummary = if (isCircuit) {
                "Despega de ${dep.icao}, alcanza 1,000 ft pasando el punto de circuito y aterriza nuevamente en ${dep.city}."
            } else {
                "Despega de ${dep.city} (${dep.icao}) y aterriza de forma segura en la pista de ${arr.city} (${arr.icao})."
            },
            failureSummary = "Colisión, aterrizaje brusco (>600 fpm) o aterrizaje sin tren."
        )
    }
}
