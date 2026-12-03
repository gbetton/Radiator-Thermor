package com.gbetton.radiator.feature.radiators.notification

import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeatingStatusTest {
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
    fun `lists the rooms of the radiators that are on`() {
        val status =
            listOf(
                radiator("Salon", OperatingState.ON),
                radiator("Entrée", OperatingState.OFFLINE),
                radiator("Bureau", OperatingState.OFF),
                radiator("Chambre", OperatingState.ON),
            ).heatingStatus()

        assertEquals(HeatingStatus(listOf("Chambre", "Salon")), status)
    }

    @Test
    fun `rooms follow the order chosen by the user`() {
        val status =
            listOf(radiator("Chambre", OperatingState.ON), radiator("Salon", OperatingState.ON))
                .heatingStatus(savedOrder = listOf("Salon", "Chambre"))

        assertEquals(HeatingStatus(listOf("Salon", "Chambre")), status)
    }

    @Test
    fun `there is no status when no radiator is on`() {
        val radiators =
            listOf(
                radiator("Salon", OperatingState.OFF),
                radiator("Entrée", OperatingState.OFFLINE),
                radiator("Cave", OperatingState.UNKNOWN),
            )

        assertNull(radiators.heatingStatus())
        assertNull(emptyList<Radiator>().heatingStatus())
    }
}
