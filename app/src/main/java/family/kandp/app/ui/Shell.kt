package family.kandp.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", KIcons.home),
    Lights("Lights", KIcons.bulb),
    Door("Door", KIcons.video),
    Care("Care", KIcons.care),
    Lab("Lab", KIcons.lab),
}

/** Bottom tabs plus an optional status strip ("Reconnecting…"). */
@Composable
fun AppShell(
    tab: Tab,
    onTab: (Tab) -> Unit,
    status: String?,
    snackbar: SnackbarHostState = SnackbarHostState(),
    onOpenTailscale: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Scaffold(
        containerColor = K.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = K.nav, tonalElevation = 0.dp) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { onTab(t) },
                        icon = { Icon(t.icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
                        label = { Text(t.label, fontSize = 11.sp, fontWeight = if (t == tab) FontWeight.SemiBold else FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = K.text, selectedTextColor = K.text, indicatorColor = K.blueSoft,
                            unselectedIconColor = K.muted, unselectedTextColor = K.muted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (status != null) {
                Row(
                    Modifier.fillMaxWidth().background(K.surface2).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        status,
                        color = K.text2, fontSize = 13.sp,
                        textAlign = if (onOpenTailscale == null) TextAlign.Center else TextAlign.Start,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    )
                    if (onOpenTailscale != null) {
                        TextButton(onClick = onOpenTailscale) { Text("Open Tailscale", color = K.blue, fontSize = 13.sp) }
                    }
                }
            }
            Box(Modifier.weight(1f)) { content() }
        }
    }
}

/** Scrolling page with the standard header (small line above a big title). */
@Composable
fun Page(
    kicker: String,
    title: String,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PaddingValues(20.dp, 24.dp, 20.dp, 24.dp)),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(kicker, color = K.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(title, color = K.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            }
            action?.invoke()
        }
        content()
    }
}

@Composable
fun KCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(K.surface).border(1.dp, K.line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun SectionLabel(text: String, color: Color = K.text2) {
    Text(text.uppercase(), color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
}

@Composable
fun Dot(color: Color, size: Int = 10) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

@Composable
fun SignInScreen(
    onSignIn: () -> Unit,
    notice: String?,
    busy: String? = null,
    onOpenTailscale: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxSize().background(K.bg).padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(KIcons.home, contentDescription = null, tint = K.blue, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(20.dp))
        Text("K&P", color = K.text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("The house in one place: lights, the front door, home care and the homelab.", color = K.muted, fontSize = 15.sp)
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onSignIn,
            enabled = busy == null,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = K.blue, contentColor = K.bg, disabledContainerColor = K.surface2, disabledContentColor = K.text2),
            shape = RoundedCornerShape(16.dp),
        ) { Text(busy ?: "Sign in with Home Assistant", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(12.dp))
        Text(
            "Uses your own Home Assistant login. Away from home it turns on Tailscale while you use it.",
            color = K.muted, fontSize = 13.sp,
        )
        if (notice != null) {
            Spacer(Modifier.height(16.dp))
            Text(notice, color = K.coralText, fontSize = 14.sp)
            if (onOpenTailscale != null) {
                TextButton(onClick = onOpenTailscale) { Text("Open Tailscale", color = K.blue) }
            }
        }
    }
}

@Composable
fun ComingSoon(kicker: String, title: String, lines: List<String>) {
    Page(kicker, title) {
        KCard {
            Text("Coming in a later version", color = K.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            lines.forEach { Text("• $it", color = K.muted, fontSize = 14.sp) }
        }
    }
}

@Composable
fun RowLink(icon: ImageVector, title: String, subtitle: String, dot: Color? = null, onClick: () -> Unit) {
    KCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) { Dot(dot); Spacer(Modifier.width(12.dp)) }
            else { Icon(icon, null, tint = K.blue, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(12.dp)) }
            Column(Modifier.weight(1f)) {
                Text(title, color = K.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = K.muted, fontSize = 13.sp)
            }
            Icon(KIcons.chevron, null, tint = K.muted, modifier = Modifier.size(18.dp))
        }
    }
}
