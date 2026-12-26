package family.kandp.app

/** The house's addresses and devices. Same names as the wall dashboard. */
object HouseConfig {
    /** Tried in order; the first that answers is used. Home first, then Tailscale (added in Part C). */
    val haUrls = listOf(
        "http://10.0.1.3:8123",
    )

    /** Home Assistant checks this page for the app's return address (kandp://auth). File: docs/ha/kandp-auth.html */
    const val CLIENT_ID = "http://10.0.1.3:8123/local/kandp-auth.html"
    const val REDIRECT_URI = "kandp://auth"

    val lightGroups = listOf(
        LightGroup("Indoor", listOf(
            LightDef("light.office_led_strip", "Office"),
            LightDef("light.master_bedroom", "Master Bedroom"),
        )),
        LightGroup("Outdoor", listOf(
            LightDef("light.outdoor_lights", "All Outdoor"),
            LightDef("light.porch_led_strip", "Porch Strip"),
            LightDef("light.h7076_2", "Porch Wall Left"),
            LightDef("light.h7076", "Porch Wall Right"),
            LightDef("light.outdoor_string_lights", "String Lights"),
            LightDef("light.h7071", "Holiday Projector"),
        )),
    )
    val allLightIds = lightGroups.flatMap { g -> g.lights.map { it.id } }

    const val DOOR_CAMERA = "camera.front_door_fluent"
    val porchLights = listOf("light.h7076_2", "light.h7076")
}

data class LightDef(val id: String, val name: String)
data class LightGroup(val name: String, val lights: List<LightDef>)
