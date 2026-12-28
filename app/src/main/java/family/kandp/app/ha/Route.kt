package family.kandp.app.ha

import family.kandp.app.HouseConfig

/** What the phone's network looks like right now. */
data class NetState(
    val online: Boolean,
    val homeWifi: Boolean,
    val tailscale: Boolean,
    val otherVpn: Boolean,
)

enum class Route { OFFLINE, HOME, TAILSCALE, EITHER, START_TAILSCALE, OTHER_VPN }

/**
 * Which way to reach the house. The home address is plain HTTP, so it is only ever used on the
 * home Wi-Fi: on any other network a stranger's device could sit at the same address.
 */
fun chooseRoute(n: NetState): Route = when {
    n.tailscale && n.homeWifi -> Route.EITHER
    n.tailscale -> Route.TAILSCALE
    n.homeWifi -> Route.HOME
    !n.online -> Route.OFFLINE
    n.otherVpn -> Route.OTHER_VPN // Android runs one VPN at a time; don't kick someone else's off
    else -> Route.START_TAILSCALE
}

/** The house Wi-Fi hands out our own router and AdGuard servers. */
fun isHomeWifi(gateways: List<String>, dns: List<String>): Boolean =
    HouseConfig.HOME_GATEWAY in gateways && HouseConfig.HOME_DNS.any { it in dns }

/** Tailscale gives phones an address in 100.64.0.0/10. */
fun isTailscaleAddress(ip: String): Boolean {
    val p = ip.split(".").map { it.toIntOrNull() ?: return false }
    return p.size == 4 && p[0] == 100 && p[1] in 64..127
}
