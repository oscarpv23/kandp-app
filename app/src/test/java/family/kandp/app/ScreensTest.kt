package family.kandp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import family.kandp.app.care.CareTask
import family.kandp.app.care.Repeat
import family.kandp.app.care.RepeatUnit
import family.kandp.app.care.starterTasks
import family.kandp.app.ha.Light
import family.kandp.app.ui.AppShell
import family.kandp.app.ui.CareContent
import family.kandp.app.ui.DoorContent
import family.kandp.app.ui.EditorContent
import family.kandp.app.ui.HomeContent
import family.kandp.app.ui.K
import family.kandp.app.ui.KandpTheme
import family.kandp.app.ui.LightsContent
import family.kandp.app.ui.SignInScreen
import family.kandp.app.ui.Still
import family.kandp.app.ui.Tab
import family.kandp.app.ui.lightUiGroups
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime

/** Draws each screen with made-up data and saves a picture, so the look can be checked without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-night-xxhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val sample = mapOf(
        "light.office_led_strip" to Light("light.office_led_strip", true, true, 80, true, true),
        "light.master_bedroom" to Light("light.master_bedroom", false, true, null, true, false),
        "light.outdoor_lights" to Light("light.outdoor_lights", true, true, 100, true, false),
        "light.porch_led_strip" to Light("light.porch_led_strip", true, true, 100, true, true),
        "light.h7076_2" to Light("light.h7076_2", true, true, 60, true, true),
        "light.h7076" to Light("light.h7076", false, true, null, true, true),
        "light.outdoor_string_lights" to Light("light.outdoor_string_lights", false, true, null, false, false),
        "light.h7071" to Light("light.h7071", false, false, null, false, false),
    )

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.setContent { KandpTheme { content() } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun signIn() = shot("1-sign-in") { SignInScreen(onSignIn = {}, notice = null) }

    @Test fun signInBusy() = shot("6-sign-in-busy") { SignInScreen(onSignIn = {}, notice = null, busy = "Turning on Tailscale…") }

    @Test fun home() = shot("2-home") {
        AppShell(Tab.Home, {}, null) { HomeContent(LocalDateTime.of(2026, 12, 26, 18, 30), 4, true, "1 overdue · 2 due this week") {} }
    }

    @Test fun lights() = shot("3-lights") {
        val groups = lightUiGroups(sample)
        AppShell(Tab.Lights, {}, null) {
            LightsContent(groups, groups.first().second.first(), false, {}, {}, { _, _ -> }, { _, _ -> }, {})
        }
    }

    @Test fun lightsReconnecting() = shot("4-lights-reconnecting") {
        AppShell(Tab.Lights, {}, "Tailscale is off. Open it and connect.", onOpenTailscale = {}) {
            LightsContent(lightUiGroups(emptyMap()), null, true, {}, {}, { _, _ -> }, { _, _ -> }, {})
        }
    }

    @Test fun door() = shot("5-door") {
        AppShell(Tab.Door, {}, null) {
            DoorContent(
                video = { Box(Modifier.fillMaxSize().background(K.surface2)) { Still(null) } },
                live = true, porchOn = true, message = null, onSnapshot = {}, onPorch = {},
            )
        }
    }

    private val today = LocalDate.of(2027, 10, 1)
    private val jobs = starterTasks(today).mapIndexed { n, t -> t.copy(uid = "$n") } +
        CareTask("x", "Replace furnace filter", today.minusDays(3), Repeat(3, RepeatUnit.MONTH))

    @Composable private fun care(tasks: List<CareTask>, permission: Boolean) = AppShell(Tab.Care, {}, null) {
        CareContent(tasks, today, true, false, permission, "Reminder at 8:00 AM", {}, {}, {}, {}, {}, {})
    }

    @Test fun careList() = shot("7-care") { care(jobs, false) }
    @Test fun careEmpty() = shot("8-care-empty") { care(emptyList(), true) }
    @Test fun careEditor() = shot("9-care-editor") {
        Box(Modifier.background(K.bg)) {
            EditorContent(jobs.first { it.title == "Winterize hose bibs" }.copy(lastDone = LocalDate.of(2026, 10, 20)),
                today, true, null, {}, {}, {}, {})
        }
    }
}
