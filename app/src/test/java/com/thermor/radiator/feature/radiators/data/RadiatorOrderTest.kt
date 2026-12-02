package com.thermor.radiator.feature.radiators.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RadiatorOrderTest {
    @Test
    fun `radiators are listed on first, then off, then unknown, then offline, by room within each group`() {
        fun radiator(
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
}
