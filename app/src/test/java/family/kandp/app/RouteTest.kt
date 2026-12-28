package family.kandp.app

import family.kandp.app.ha.NetState
import family.kandp.app.ha.Route
import family.kandp.app.ha.Tailscale
import family.kandp.app.ha.chooseRoute
import family.kandp.app.ha.isHomeWifi
import family.kandp.app.ha.isTailscaleAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RouteTest {
    private fun net(home: Boolean = false, ts: Boolean = false, other: Boolean = false, online: Boolean = true) =
        chooseRoute(NetState(online, home, ts, other))

    @Test fun atHomeLeavesTailscaleAlone() = assertEquals(Route.HOME, net(home = true))
    @Test fun atHomeWithTailscaleOn() = assertEquals(Route.EITHER, net(home = true, ts = true))
    @Test fun awayStartsTailscale() = assertEquals(Route.START_TAILSCALE, net())
    @Test fun awayWithTailscaleNeverUsesHomeAddress() = assertEquals(Route.TAILSCALE, net(ts = true))
    @Test fun anotherVpnIsNotKickedOff() = assertEquals(Route.OTHER_VPN, net(other = true))
    @Test fun offline() = assertEquals(Route.OFFLINE, net(online = false))

    @Test fun recognisesHomeWifi() {
        assertTrue(isHomeWifi(listOf("10.0.1.1"), listOf("10.0.1.2", "10.0.1.3", "1.1.1.1")))
        assertFalse(isHomeWifi(listOf("10.0.1.1"), listOf("8.8.8.8")))
        assertFalse(isHomeWifi(listOf("192.168.1.1"), listOf("10.0.1.2")))
    }

    @Test fun recognisesTailscaleAddresses() {
        assertTrue(isTailscaleAddress("100.91.102.3"))
        assertFalse(isTailscaleAddress("100.200.0.1"))
        assertFalse(isTailscaleAddress("10.0.1.3"))
        assertFalse(isTailscaleAddress("fd7a:115c:a1e0::1"))
    }

    // Turning off: only what K&P turned on.
    private val app get() = RuntimeEnvironment.getApplication()
    private fun sent() = shadowOf(app).broadcastIntents.map { it.action }.filter { it?.startsWith("com.tailscale") == true }

    @Test fun leavesTheUsersOwnTailscaleOn() {
        Tailscale(app).disconnectIfOurs()
        assertEquals(emptyList<String>(), sent())
    }

    @Test fun turnsOffWhatItTurnedOnOnce() {
        val t = Tailscale(app)
        t.connect()
        t.disconnectIfOurs(); t.disconnectIfOurs()
        assertEquals(1, sent().count { it == "com.tailscale.ipn.DISCONNECT_VPN" })
    }

    @Test fun userTakingOverKeepsItOn() {
        val t = Tailscale(app)
        t.connect(); t.open(); t.disconnectIfOurs()
        assertFalse("com.tailscale.ipn.DISCONNECT_VPN" in sent())
    }
}
