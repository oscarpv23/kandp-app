package family.kandp.app

import family.kandp.app.ha.authorizeUrl
import family.kandp.app.ha.parseLight
import family.kandp.app.ha.websocketUrl
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParseTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun colourLightThatIsOn() {
        val l = parseLight(obj("""{"entity_id":"light.office_led_strip","state":"on",
            "attributes":{"brightness":204,"supported_color_modes":["hs","color_temp"]}}"""))!!
        assertTrue(l.on); assertTrue(l.available); assertTrue(l.canColor); assertTrue(l.canDim)
        assertEquals(80, l.brightnessPct)
    }

    @Test fun plainSwitchLightThatIsOff() {
        val l = parseLight(obj("""{"entity_id":"light.x","state":"off","attributes":{"supported_color_modes":["onoff"]}}"""))!!
        assertFalse(l.on); assertFalse(l.canDim); assertFalse(l.canColor); assertEquals(null, l.brightnessPct)
    }

    @Test fun unavailableLight() {
        val l = parseLight(obj("""{"entity_id":"light.x","state":"unavailable","attributes":{}}"""))!!
        assertFalse(l.available)
    }

    @Test fun loginAddress() {
        assertEquals(
            "http://10.0.1.3:8123/auth/authorize?response_type=code&client_id=http%3A%2F%2F10.0.1.3%3A8123%2Flocal%2Fkandp-auth.html&redirect_uri=kandp%3A%2F%2Fauth&state=abc",
            authorizeUrl("http://10.0.1.3:8123", HouseConfig.CLIENT_ID, HouseConfig.REDIRECT_URI, "abc"),
        )
    }

    @Test fun websocketAddress() {
        assertEquals("ws://10.0.1.3:8123/api/websocket", websocketUrl("http://10.0.1.3:8123"))
        assertEquals("wss://ha.example/api/websocket", websocketUrl("https://ha.example"))
    }

    @Test fun everyLightHasAUniqueId() {
        assertEquals(HouseConfig.allLightIds.size, HouseConfig.allLightIds.toSet().size)
    }
}
