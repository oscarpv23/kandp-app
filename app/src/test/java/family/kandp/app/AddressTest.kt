package family.kandp.app

import family.kandp.app.ha.chooseBase
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AddressTest {
    /** Each address answers after a delay, or (null) fails after 1.5 s. */
    private fun pick(home: Long?, ts: Long?) = runBlocking {
        chooseBase("home", "ts", graceMs = 200) { url ->
            val wait = if (url == "home") home else ts
            delay(wait ?: 1500)
            wait != null
        }
    }

    @Test fun bothAnswerPrefersTailscale() = assertEquals("ts", pick(home = 5, ts = 50))
    @Test fun tailscaleOffAtHome() = assertEquals("home", pick(home = 5, ts = null))
    @Test fun awayWithSlowFirstContact() = assertEquals("ts", pick(home = null, ts = 900))
    @Test fun nothingAnswers() = assertEquals(null, pick(home = null, ts = null))
}
