package com.thermor.radiator.feature.radiators.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverkizDevicesTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun radiators(
        devicesJson: String,
        homeJson: String? = null,
    ) = json
        .decodeFromString<List<OverkizDevice>>(devicesJson)
        .toRadiators(homeJson?.let { json.decodeFromString<OverkizPlace>(it) })

    @Test
    fun `radiator takes the measured temperature of its sensor and keeps its setpoint`() {
        val radiators =
            radiators(
                """
                [
                  {"deviceURL":"io://1234-5678/111#1","label":"Salon","uiClass":"HeatingSystem",
                   "states":[{"name":"core:OnOffState","type":3,"value":"on"},
                             {"name":"core:TargetTemperatureState","type":2,"value":21.5}]},
                  {"deviceURL":"io://1234-5678/111#2","label":"Salon sensor","uiClass":"TemperatureSensor",
                   "states":[{"name":"core:TemperatureState","type":2,"value":19.25}]},
                  {"deviceURL":"internal://1234-5678/pod/0","label":"Box","uiClass":"Pod","states":[]}
                ]
                """,
            )

        assertEquals(
            listOf(
                Radiator(
                    id = "io://1234-5678/111#1",
                    name = "Salon",
                    measuredTemperature = 19.25,
                    operatingState = OperatingState.ON,
                    setpoint = 21.5,
                ),
            ),
            radiators,
        )
    }

    @Test
    fun `standby operating mode means off`() {
        val radiator =
            radiators(
                """
                [{"deviceURL":"io://g/1#1","label":"Chambre","uiClass":"HeatingSystem",
                  "states":[{"name":"core:OperatingModeState","value":"standby"},
                            {"name":"core:TargetTemperatureState","value":19}]}]
                """,
            ).single()

        assertEquals(OperatingState.OFF, radiator.operatingState)
        assertEquals(19.0, radiator.setpoint)
        assertNull(radiator.measuredTemperature)
    }

    @Test
    fun `heating level off means off and other levels mean on`() {
        val radiators =
            radiators(
                """
                [{"deviceURL":"io://g/1#1","label":"A","uiClass":"HeatingSystem",
                  "states":[{"name":"io:TargetHeatingLevelState","value":"off"}]},
                 {"deviceURL":"io://g/2#1","label":"B","uiClass":"HeatingSystem",
                  "states":[{"name":"io:TargetHeatingLevelState","value":"eco"}]}]
                """,
            )

        assertEquals(listOf(OperatingState.OFF, OperatingState.ON), radiators.map { it.operatingState })
    }

    @Test
    fun `radiator without any operating state is unknown`() {
        val radiator =
            radiators("""[{"deviceURL":"io://g/1#1","label":"A","uiClass":"HeatingSystem","states":[]}]""").single()

        assertEquals(OperatingState.UNKNOWN, radiator.operatingState)
    }

    @Test
    fun `own temperature wins over the sensor and comfort temperature is the fallback setpoint`() {
        val radiator =
            radiators(
                """
                [{"deviceURL":"io://g/1#1","label":"A","uiClass":"HeatingSystem",
                  "states":[{"name":"core:TemperatureState","value":20.5},
                            {"name":"core:ComfortRoomTemperatureState","value":22}]},
                 {"deviceURL":"io://g/1#2","uiClass":"TemperatureSensor",
                  "states":[{"name":"core:TemperatureState","value":18}]}]
                """,
            ).single()

        assertEquals(20.5, radiator.measuredTemperature)
        assertEquals(22.0, radiator.setpoint)
    }

    @Test
    fun `radiators are sorted by name and a missing label falls back to the device URL`() {
        val radiators =
            radiators(
                """
                [{"deviceURL":"io://g/2#1","label":"salon","uiClass":"HeatingSystem"},
                 {"deviceURL":"io://g/1#1","label":"Bureau","uiClass":"HeatingSystem"},
                 {"deviceURL":"io://g/3#1","label":" ","uiClass":"HeatingSystem"}]
                """,
            )

        assertEquals(listOf("Bureau", "io://g/3#1", "salon"), radiators.map { it.name })
    }

    @Test
    fun `radiators get the name of their room, including rooms grouped under a floor`() {
        val radiators =
            radiators(
                devicesJson =
                    """
                    [{"deviceURL":"io://g/1#1","label":"Radiateur 1","uiClass":"HeatingSystem","placeOID":"salon"},
                     {"deviceURL":"io://g/2#1","label":"Radiateur 2","uiClass":"HeatingSystem","placeOID":"chambre"},
                     {"deviceURL":"io://g/3#1","label":"Radiateur 3","uiClass":"HeatingSystem","placeOID":"home"}]
                    """,
                homeJson =
                    """
                    {"oid":"home","label":"Maison","subPlaces":[
                      {"oid":"salon","label":"Salon"},
                      {"oid":"etage","label":"Étage","subPlaces":[{"oid":"chambre","label":"Chambre"}]}]}
                    """,
            )

        assertEquals(listOf("Chambre", "Radiateur 3", "Salon"), radiators.map { it.title })
        assertEquals(listOf("Chambre", null, "Salon"), radiators.map { it.room })
        assertEquals(listOf("Radiateur 2", "Radiateur 3", "Radiateur 1"), radiators.map { it.name })
    }

    @Test
    fun `controls follow the commands the radiator accepts`() {
        val radiators =
            radiators(
                """
                [{"deviceURL":"io://g/1#1","label":"Thermor","uiClass":"HeatingSystem",
                  "states":[{"name":"core:MaximumTargetTemperatureState","value":28.0}],
                  "definition":{"commands":[{"commandName":"setOperatingMode","nparams":1},
                                            {"commandName":"setTargetTemperature","nparams":1},
                                            {"commandName":"off","nparams":0}]}},
                 {"deviceURL":"io://g/2#1","label":"Pilot wire","uiClass":"HeatingSystem",
                  "definition":{"commands":[{"commandName":"setHeatingLevel","nparams":1}]}}]
                """,
            )

        val (thermor, pilotWire) = radiators.sortedBy { it.id }
        assertEquals(true, thermor.canSwitchPower)
        assertEquals(7.0..28.0, thermor.setpointRange)
        assertEquals(false, pilotWire.canSwitchPower)
        assertNull(pilotWire.setpointRange)
    }

    @Test
    fun `an unreachable radiator is offline, not off, and its stale temperature is dropped`() {
        val radiators =
            radiators(
                """
                [{"deviceURL":"io://g/16456264#1","label":"Radiateur","uiClass":"HeatingSystem",
                  "states":[{"name":"core:StatusState","value":"unavailable"},
                            {"name":"core:OnOffState","value":"off"},
                            {"name":"core:OperatingModeState","value":"standby"}]},
                 {"deviceURL":"io://g/16456264#2","uiClass":"TemperatureSensor",
                  "states":[{"name":"core:StatusState","value":"unavailable"},
                            {"name":"core:TemperatureState","value":22.25}]},
                 {"deviceURL":"io://g/378565#1","label":"Radiateur","uiClass":"HeatingSystem","available":false,
                  "states":[{"name":"core:OnOffState","value":"on"}]},
                 {"deviceURL":"io://g/999#1","label":"Radiateur","uiClass":"HeatingSystem","available":true,
                  "states":[{"name":"core:StatusState","value":"available"},
                            {"name":"core:OnOffState","value":"off"}]}]
                """,
            ).sortedBy { it.id }

        assertEquals(
            listOf(OperatingState.OFFLINE, OperatingState.OFFLINE, OperatingState.OFF),
            radiators.map { it.operatingState },
        )
        assertNull(radiators.first().measuredTemperature)
    }

    @Test
    fun `the operating mode decides, not the on-off state that follows the heating element`() {
        // States of the Chambre radiator when it was on in the Cozytouch app but shown off (issue #37).
        val radiators =
            radiators(
                """
                [{"deviceURL":"io://g/1#1","label":"Chambre","uiClass":"HeatingSystem",
                  "states":[{"name":"core:OnOffState","value":"off"},
                            {"name":"core:OperatingModeState","value":"basic"},
                            {"name":"io:TargetHeatingLevelState","value":"comfort"}]},
                 {"deviceURL":"io://g/2#1","label":"Salon","uiClass":"HeatingSystem",
                  "states":[{"name":"core:OnOffState","value":"on"},
                            {"name":"core:OperatingModeState","value":"standby"}]},
                 {"deviceURL":"io://g/3#1","label":"Bureau","uiClass":"HeatingSystem",
                  "states":[{"name":"core:OnOffState","value":"off"},
                            {"name":"core:OperatingModeState","value":"internal"}]}]
                """,
            ).associate { it.name to it.operatingState }

        assertEquals(
            mapOf("Chambre" to OperatingState.ON, "Salon" to OperatingState.OFF, "Bureau" to OperatingState.ON),
            radiators,
        )
    }
}
