package family.kandp.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import family.kandp.app.HouseConfig
import family.kandp.app.care.careSummary
import family.kandp.app.ha.Conn
import family.kandp.app.ha.HomeAssistant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun HomeRoute(ha: HomeAssistant, onOpen: (Tab) -> Unit) {
    val lights by ha.lights.collectAsStateWithLifecycle()
    val conn by ha.conn.collectAsStateWithLifecycle()
    val care by ha.care.collectAsStateWithLifecycle()
    HomeContent(
        now = LocalDateTime.now(),
        lightsOn = lights.values.count { it.on && it.id in HouseConfig.countedLightIds },
        connected = conn == Conn.Connected,
        care = careSummary(care, LocalDate.now()),
        onOpen = onOpen,
    )
}

@Composable
fun HomeContent(now: LocalDateTime, lightsOn: Int, connected: Boolean, care: String, onOpen: (Tab) -> Unit) {
    val greeting = when (now.hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    Page(now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), greeting) {
        RowLink(KIcons.video, "Front door", "Live view and porch lights") { onOpen(Tab.Door) }
        RowLink(
            KIcons.bulb, "Lights",
            when {
                !connected -> "Connecting…"
                lightsOn == 0 -> "Everything is off"
                else -> "$lightsOn on right now"
            },
        ) { onOpen(Tab.Lights) }
        RowLink(KIcons.care, "Home care", care) { onOpen(Tab.Care) }
        RowLink(KIcons.lab, "Homelab", if (connected) "Home Assistant connected" else "Not connected yet", dot = if (connected) K.green else K.muted) { onOpen(Tab.Lab) }
    }
}
