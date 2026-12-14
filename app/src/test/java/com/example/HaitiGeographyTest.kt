package com.example

import com.example.data.HaitiGeography
import com.example.data.MissionCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HaitiGeographyTest {

    @Test
    fun `all eight Haitian cities and airports are registered`() {
        val codes = HaitiGeography.airports.map { it.icao }.toSet()
        assertTrue(codes.containsAll(listOf("MTPP", "MTCH", "MTJA", "MTCA", "MTJE", "MTPX", "GONA", "HIN")))
        assertEquals(8, HaitiGeography.airports.size)
    }

    @Test
    fun `port au prince to cap haitien distance and bearing match geography`() {
        val pap = HaitiGeography.airportByIcao("MTPP")
        val cap = HaitiGeography.airportByIcao("MTCH")
        val distKm = HaitiGeography.distanceMeters(pap.worldX, pap.worldZ, cap.worldX, cap.worldZ) / 1000f
        val bearing = HaitiGeography.bearingDegrees(pap.worldX, pap.worldZ, cap.worldX, cap.worldZ)

        assertTrue("Expected ~128 km between PAP and CAP, got $distKm", distKm in 120f..138f)
        assertTrue("Expected NNE bearing (~5 deg), got $bearing", bearing < 15f || bearing > 350f)
    }

    @Test
    fun `terrain elevation flattens at airport elevation and returns zero at sea`() {
        val mtpp = HaitiGeography.airportByIcao("MTPP")
        val elevAtRunway = HaitiGeography.terrainElevationMeters(mtpp.worldX, mtpp.worldZ)
        assertEquals(mtpp.elevationMeters, elevAtRunway, 0.5f)

        // Far out in Caribbean Sea south-west of Haiti
        val seaX = HaitiGeography.latLonToWorldX(-74.8f)
        val seaZ = HaitiGeography.latLonToWorldZ(17.8f)
        assertEquals(0f, HaitiGeography.terrainElevationMeters(seaX, seaZ), 0.1f)
    }

    @Test
    fun `runway containment check distinguishes tarmac from off-runway`() {
        val mtpp = HaitiGeography.airportByIcao("MTPP")
        assertTrue(HaitiGeography.isOnRunway(mtpp.worldX, mtpp.worldZ, mtpp))
        assertFalse(HaitiGeography.isOnRunway(mtpp.worldX + 2000f, mtpp.worldZ + 2000f, mtpp))
    }

    @Test
    fun `all missions reference valid departure and arrival airports`() {
        val validIcaos = HaitiGeography.airports.map { it.icao }.toSet()
        for (mission in MissionCatalog.all) {
            assertTrue(mission.departureIcao in validIcaos)
            assertTrue(mission.arrivalIcao in validIcaos)
            assertTrue(mission.allowedAircraftIds.isNotEmpty())
        }
    }
}
