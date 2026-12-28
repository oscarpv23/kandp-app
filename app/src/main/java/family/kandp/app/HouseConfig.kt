package family.kandp.app

/** The house's addresses and devices. Same names as the wall dashboard. */
object HouseConfig {
    /** Home Assistant on the house network, and on Tailscale (its own add-on, so Tower isn't needed). */
    const val HA_HOME = "http://10.0.1.3:8123"
    const val HA_TAILSCALE = "http://100.105.100.9:8123"

    /** How the app recognises the house Wi-Fi (no location permission needed). */
    const val HOME_GATEWAY = "10.0.1.1"
    val HOME_DNS = listOf("10.0.1.2", "10.0.1.3")

    /** Home Assistant checks this page for the app's return address (kandp://auth). File: docs/ha/kandp-auth.html */
    const val CLIENT_ID = "http://10.0.1.3:8123/local/kandp-auth.html"
    const val REDIRECT_URI = "kandp://auth"

    val lightGroups = listOf(
        LightGroup("Indoor", listOf(
            LightDef("light.office_led_strip", "Office"),
            LightDef("light.master_bedroom", "Master Bedroom"),
        )),
        LightGroup("Outdoor", listOf(
            LightDef("light.outdoor_lights", "All Outdoor", isGroup = true),
            LightDef("light.porch_led_strip", "Porch Strip"),
            LightDef("light.h7076_2", "Porch Wall Left"),
            LightDef("light.h7076", "Porch Wall Right"),
            LightDef("light.outdoor_string_lights", "String Lights"),
            LightDef("light.h7071", "Holiday Projector"),
        )),
    )
    val allLightIds = lightGroups.flatMap { g -> g.lights.map { it.id } }

    /** Groups repeat lights that have their own tile, so "N on" leaves them out. */
    val countedLightIds = lightGroups.flatMap { g -> g.lights.filterNot { it.isGroup }.map { it.id } }.toSet()

    /** The "Home care" list (Local to-do) in Home Assistant. */
    const val CARE_LIST = "todo.home_care"

    const val DOOR_CAMERA = "camera.front_door_fluent"
    val porchLights = listOf("light.h7076_2", "light.h7076")
}

data class LightDef(val id: String, val name: String, val isGroup: Boolean = false)
data class LightGroup(val name: String, val lights: List<LightDef>)
