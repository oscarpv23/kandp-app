package family.kandp.app.ha

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import kotlin.math.roundToInt

data class Light(
    val id: String,
    val on: Boolean,
    val available: Boolean,
    val brightnessPct: Int?,
    val canDim: Boolean,
    val canColor: Boolean,
)

private val colorModes = setOf("hs", "xy", "rgb", "rgbw", "rgbww")
private val dimModes = colorModes + setOf("brightness", "color_temp", "white")

/** Turns one Home Assistant state object into a Light. */
fun parseLight(state: JsonObject): Light? {
    val id = state["entity_id"]?.jsonPrimitive?.contentOrNull ?: return null
    val s = state["state"]?.jsonPrimitive?.contentOrNull ?: "unavailable"
    val attrs = state["attributes"]?.jsonObject
    val modes = attrs?.get("supported_color_modes")
        ?.let { runCatching { it.jsonArray.mapNotNull { m -> m.jsonPrimitive.contentOrNull } }.getOrNull() }
        .orEmpty()
    val raw = attrs?.get("brightness")?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }
    return Light(
        id = id,
        on = s == "on",
        available = s != "unavailable" && s != "unknown",
        brightnessPct = raw?.let { (it * 100 / 255.0).roundToInt().coerceIn(1, 100) },
        canDim = modes.any { it in dimModes },
        canColor = modes.any { it in colorModes },
    )
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

fun authorizeUrl(base: String, clientId: String, redirectUri: String, state: String) =
    "$base/auth/authorize?response_type=code&client_id=${enc(clientId)}&redirect_uri=${enc(redirectUri)}&state=${enc(state)}"

/** http://host -> ws://host/api/websocket, https -> wss. */
fun websocketUrl(base: String) = base.replaceFirst("http", "ws") + "/api/websocket"
