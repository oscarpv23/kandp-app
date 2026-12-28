package family.kandp.app.ha

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Picks where to reach Home Assistant. Both addresses are tried at once.
 * Tailscale wins if it answers promptly (it is encrypted, home or away); otherwise the home
 * address if that answers; otherwise Tailscale gets the rest of its time, as the first
 * contact over mobile data can be slow.
 */
suspend fun chooseBase(
    home: String,
    tailscale: String,
    graceMs: Long = 700,
    reachable: suspend (String) -> Boolean,
): String? = coroutineScope {
    val ts = async { reachable(tailscale) }
    val lan = async { reachable(home) }
    val pick = when {
        withTimeoutOrNull(graceMs) { ts.await() } == true -> tailscale
        lan.await() -> home
        ts.await() -> tailscale
        else -> null
    }
    ts.cancel()
    lan.cancel()
    pick
}
