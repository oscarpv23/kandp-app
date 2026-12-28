package family.kandp.app.ha

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Asks the Tailscale app to connect while K&P is open away from home, and to disconnect
 * afterwards. Only turns off what K&P turned on.
 */
class Tailscale(private val context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION") // allNetworks: the simplest way to see the Wi-Fi underneath a VPN
    fun netState(): NetState {
        val nets = cm.allNetworks.mapNotNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@mapNotNull null
            Triple(n, caps, cm.getLinkProperties(n) ?: return@mapNotNull null)
        }
        val vpns = nets.filter { it.second.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
        val tailscale = vpns.any { v ->
            v.third.linkAddresses.any { isTailscaleAddress(it.address.hostAddress.orEmpty()) }
        }
        // Without a VPN only the network actually in use counts; with one, look underneath it.
        val candidates = if (vpns.isEmpty()) nets.filter { it.first == cm.activeNetwork } else nets - vpns.toSet()
        val home = candidates.any { (_, caps, link) ->
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && isHomeWifi(gateways(link), dns(link))
        }
        return NetState(
            online = cm.activeNetwork != null,
            homeWifi = home,
            tailscale = tailscale,
            otherVpn = vpns.isNotEmpty() && !tailscale,
        )
    }

    private fun gateways(l: LinkProperties) = l.routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway?.hostAddress }
    private fun dns(l: LinkProperties) = l.dnsServers.mapNotNull { it.hostAddress }

    val installed: Boolean get() = context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    /** Call only while K&P is on screen. If Tailscale is signed out, it opens itself instead. */
    fun connect() {
        prefs.edit().putBoolean(OURS, true).apply()
        val viaScreen = Intent(CONNECT).setClassName(PACKAGE, "$PACKAGE.AutomationActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        // Older Tailscale versions only have the broadcast.
        try { context.startActivity(viaScreen) } catch (e: Exception) { broadcast(CONNECT) }
    }

    /** It never came up; if the user turns it on by hand now, it is theirs. */
    fun gaveUp() = prefs.edit().putBoolean(OURS, false).apply()

    /** The user takes over: K&P won't turn it off afterwards. */
    fun open() {
        prefs.edit().putBoolean(OURS, false).apply()
        context.packageManager.getLaunchIntentForPackage(PACKAGE)
            ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** K&P left the screen. Waits a little, as people hop between apps. */
    fun disconnectLater(minutes: Long) {
        if (!prefs.getBoolean(OURS, false)) return
        val work = OneTimeWorkRequestBuilder<DisconnectWorker>().setInitialDelay(minutes, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, work)
    }

    fun keepConnected() {
        if (prefs.getBoolean(OURS, false)) WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    internal fun disconnectIfOurs() {
        if (!prefs.getBoolean(OURS, false)) return
        broadcast(DISCONNECT)
        prefs.edit().putBoolean(OURS, false).apply()
    }

    private fun broadcast(action: String) = context.sendBroadcast(
        Intent(action).setClassName(PACKAGE, "$PACKAGE.IPNReceiver").addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
    )

    companion object {
        private const val PACKAGE = "com.tailscale.ipn"
        private const val CONNECT = "com.tailscale.ipn.CONNECT_VPN"
        private const val DISCONNECT = "com.tailscale.ipn.DISCONNECT_VPN"
        private const val OURS = "tailscale_started_by_us"
        private const val WORK = "tailscale-off"

        /** True while K&P is on screen. */
        @Volatile var inUse = false
    }
}

class DisconnectWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (!Tailscale.inUse) Tailscale(applicationContext).disconnectIfOurs()
        return Result.success()
    }
}
