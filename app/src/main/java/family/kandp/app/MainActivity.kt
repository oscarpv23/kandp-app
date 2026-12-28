package family.kandp.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import family.kandp.app.ha.Conn
import family.kandp.app.ha.HomeAssistant
import family.kandp.app.ui.AppShell
import family.kandp.app.ui.CareRoute
import family.kandp.app.ui.ComingSoon
import family.kandp.app.ui.DoorRoute
import family.kandp.app.ui.HomeRoute
import family.kandp.app.ui.KandpTheme
import family.kandp.app.ui.LightsRoute
import family.kandp.app.ui.SignInScreen
import family.kandp.app.ui.Tab
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val ha get() = (application as KandpApplication).ha
    private val openTab = MutableStateFlow<Tab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (savedInstanceState == null) handle(intent)
        setContent { KandpTheme { KandpApp(ha, ::signIn, openTab) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() { super.onStart(); ha.start() }
    override fun onStop() { ha.stop(); super.onStop() }

    private fun signIn() {
        lifecycleScope.launch {
            ha.beginSignIn()?.let { CustomTabsIntent.Builder().build().launchUrl(this@MainActivity, it) }
        }
    }

    private fun handle(intent: Intent?) {
        val i = intent ?: return
        i.getStringExtra(EXTRA_TAB)?.let { name -> openTab.value = Tab.entries.firstOrNull { it.name == name } }
        val data = i.data ?: return
        if (data.scheme == "kandp" && data.host == "auth") {
            lifecycleScope.launch { ha.finishSignIn(data) }
            i.data = null
        }
    }

    companion object { const val EXTRA_TAB = "tab" }
}

@Composable
fun KandpApp(ha: HomeAssistant, onSignIn: () -> Unit, openTab: MutableStateFlow<Tab?>) {
    val signedIn by ha.signedIn.collectAsStateWithLifecycle()
    val conn by ha.conn.collectAsStateWithLifecycle()
    val notice by ha.notice.collectAsStateWithLifecycle()

    if (!signedIn) {
        val problem = conn as? Conn.Problem
        SignInScreen(
            onSignIn = onSignIn,
            notice = problem?.message ?: notice,
            busy = when (conn) {
                Conn.StartingTailscale -> "Turning on Tailscale…"
                Conn.Connecting -> "Connecting to the house…"
                else -> null
            },
            onOpenTailscale = if (problem?.offerTailscale == true) ha::openTailscale else null,
        )
        return
    }

    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val wantedTab by openTab.collectAsStateWithLifecycle()
    LaunchedEffect(wantedTab) { wantedTab?.let { tab = it; openTab.value = null } }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        notice?.let { snackbar.showSnackbar(it); ha.clearNotice() }
    }
    val status = when (val c = conn) {
        is Conn.Problem -> c.message
        Conn.Connecting -> "Connecting to the house…"
        Conn.StartingTailscale -> "Turning on Tailscale…"
        else -> null
    }
    val openTailscale = if ((conn as? Conn.Problem)?.offerTailscale == true) ha::openTailscale else null
    AppShell(tab, { tab = it }, status, snackbar, onOpenTailscale = openTailscale) {
        when (tab) {
            Tab.Home -> HomeRoute(ha) { tab = it }
            Tab.Lights -> LightsRoute(ha)
            Tab.Door -> DoorRoute(ha)
            Tab.Care -> CareRoute(ha, snackbar)
            Tab.Lab -> ComingSoon("Later version", "Homelab", listOf(
                "The household guide and runbook, built in and searchable",
                "Status: internet, Tower, backups",
                "Link to the full wiki",
            ))
        }
    }
}
