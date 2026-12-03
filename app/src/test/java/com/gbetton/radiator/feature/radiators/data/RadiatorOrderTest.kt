package com.gbetton.radiator.feature.radiators.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RadiatorOrderTest {
    private fun radiator(
        room: String,
        state: OperatingState,
    ) = Radiator(
        id = room,
        name = "Radiateur",
        measuredTemperature = null,
        operatingState = state,
        setpoint = null,
        room = room,
    )

    @Test
    fun `radiators are listed on first, then off, then unknown, then offline, by room within each group`() {
        val ordered =
            listOf(
                radiator("Entrée", OperatingState.OFFLINE),
                radiator("Salon", OperatingState.OFF),
                radiator("Chambre", OperatingState.ON),
                radiator("Bureau", OperatingState.OFF),
                radiator("Cave", OperatingState.UNKNOWN),
                radiator("Cuisine", OperatingState.ON),
            ).inDisplayOrder()

        assertEquals(listOf("Chambre", "Cuisine", "Bureau", "Salon", "Cave", "Entrée"), ordered.map { it.title })
    }

    @Test
    fun `the saved order applies within each group, and radiators missing from it come last by room`() {
        val ordered =
            listOf(
                radiator("Bureau", OperatingState.OFF),
                radiator("Chambre", OperatingState.ON),
                radiator("Salon", OperatingState.OFF),
                radiator("Cuisine", OperatingState.ON),
                radiator("Atelier", OperatingState.OFF),
            ).inDisplayOrder(savedOrder = listOf("Salon", "Cuisine", "Chambre"))

        assertEquals(listOf("Cuisine", "Chambre", "Salon", "Atelier", "Bureau"), ordered.map { it.title })
    }

    @Test
    fun `a saved order never mixes the groups`() {
        val ordered =
            listOf(
                radiator("Salon", OperatingState.OFF),
                radiator("Chambre", OperatingState.ON),
            ).inDisplayOrder(savedOrder = listOf("Salon", "Chambre"))

        assertEquals(listOf("Chambre", "Salon"), ordered.map { it.title })
    }

    @Test
    fun `a radiator moves to the place of another one of its group`() {
        val radiators =
            listOf(
                radiator("Bureau", OperatingState.OFF),
                radiator("Salon", OperatingState.OFF),
                radiator("Cave", OperatingState.OFF),
            )

        assertEquals(listOf("Cave", "Bureau", "Salon"), radiators.withMove("Cave", "Bureau")?.map { it.title })
        assertEquals(listOf("Salon", "Cave", "Bureau"), radiators.withMove("Bureau", "Cave")?.map { it.title })
    }

    @Test
    fun `a radiator does not move into another group or to a missing radiator`() {
        val radiators = listOf(radiator("Chambre", OperatingState.ON), radiator("Salon", OperatingState.OFF))

        assertNull(radiators.withMove("Salon", "Chambre"))
        assertNull(radiators.withMove("Salon", "Grenier"))
        assertNull(radiators.withMove("Grenier", "Salon"))
    }
}
