package family.kandp.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import family.kandp.app.HouseConfig
import family.kandp.app.ha.HomeAssistant
import family.kandp.app.ha.Light

/** What one tile shows. Built from the house config plus HA's live state. */
data class LightUi(
    val id: String,
    val name: String,
    val on: Boolean,
    val available: Boolean,
    val pct: Int?,
    val canDim: Boolean,
    val canColor: Boolean,
)

fun lightUiGroups(states: Map<String, Light>): List<Pair<String, List<LightUi>>> =
    HouseConfig.lightGroups.map { g ->
        g.name to g.lights.map { d ->
            val s = states[d.id]
            LightUi(d.id, d.name, s?.on == true, s?.available == true, s?.brightnessPct, s?.canDim == true, s?.canColor == true)
        }
    }

val swatches = listOf(
    "Warm white" to Color(0xFFFFD59A),
    "Daylight" to Color(0xFFF2F4FF),
    "Blue" to Color(0xFF6E8CFF),
    "Purple" to Color(0xFFB07CF0),
    "Red" to Color(0xFFF07A6A),
)

@Composable
fun LightsRoute(ha: HomeAssistant) {
    val states by ha.lights.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val groups = lightUiGroups(states)
    val all = groups.flatMap { it.second }
    val selected = all.firstOrNull { it.id == selectedId } ?: all.firstOrNull { it.on && it.canDim }
    LightsContent(
        groups = groups,
        selected = selected,
        loading = states.isEmpty(),
        onToggle = ha::toggle,
        onSelect = { selectedId = it },
        onBrightness = ha::setBrightness,
        onColor = { id, c -> ha.setColor(id, (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()) },
        onAllOff = ha::allOff,
    )
}

@Composable
fun LightsContent(
    groups: List<Pair<String, List<LightUi>>>,
    selected: LightUi?,
    loading: Boolean,
    onToggle: (String) -> Unit,
    onSelect: (String) -> Unit,
    onBrightness: (String, Int) -> Unit,
    onColor: (String, Color) -> Unit,
    onAllOff: () -> Unit,
) {
    val onCount = groups.sumOf { g -> g.second.count { it.on && it.id in HouseConfig.countedLightIds } }
    Page(
        kicker = when {
            loading -> "Loading…"
            onCount == 0 -> "Everything is off"
            else -> "$onCount on right now"
        },
        title = "Lights",
        action = {
            OutlinedButton(
                onClick = onAllOff,
                modifier = Modifier.height(44.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = K.surface2, contentColor = K.text),
                border = androidx.compose.foundation.BorderStroke(1.dp, K.lineStrong),
            ) {
                Icon(KIcons.power, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("All off", fontWeight = FontWeight.SemiBold)
            }
        },
    ) {
        if (selected != null && selected.on && (selected.canDim || selected.canColor)) {
            AdjustCard(selected, onBrightness, onColor)
        }
        Text("Tap to switch · hold to adjust", color = K.muted, fontSize = 12.sp)
        groups.forEach { (name, lights) ->
            Text(name, color = K.text2, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            lights.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { LightTile(it, loading, Modifier.weight(1f), onToggle, onSelect) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AdjustCard(light: LightUi, onBrightness: (String, Int) -> Unit, onColor: (String, Color) -> Unit) {
    var pct by remember(light.id, light.pct) { mutableFloatStateOf((light.pct ?: 100).toFloat()) }
    KCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Adjusting", color = K.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(light.name, color = K.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            if (light.canDim) Text("${pct.toInt()}%", color = K.amber, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        if (light.canDim) {
            Slider(
                value = pct,
                onValueChange = { pct = it },
                onValueChangeFinished = { onBrightness(light.id, pct.toInt()) },
                valueRange = 1f..100f,
                colors = SliderDefaults.colors(thumbColor = K.amber, activeTrackColor = K.amber, inactiveTrackColor = K.lineStrong),
                modifier = Modifier.semantics { contentDescription = "Brightness of ${light.name}" },
            )
        }
        if (light.canColor) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Colour", color = K.muted, fontSize = 12.sp, modifier = Modifier.width(48.dp))
                swatches.forEach { (label, c) ->
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(c).border(1.dp, K.lineStrong, CircleShape)
                            .clickable(onClickLabel = label, role = Role.Button) { onColor(light.id, c) }
                            .semantics { contentDescription = label },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LightTile(l: LightUi, loading: Boolean, modifier: Modifier, onToggle: (String) -> Unit, onSelect: (String) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val on = l.on
    Column(
        modifier
            .heightIn(min = 104.dp)
            .clip(shape)
            .background(if (on) K.amberBg else K.surface)
            .border(1.dp, if (on) K.amberLine else K.line, shape)
            .combinedClickable(
                enabled = l.available,
                role = Role.Switch,
                onClickLabel = if (on) "Turn off" else "Turn on",
                onLongClickLabel = "Adjust",
                onClick = { onToggle(l.id) },
                onLongClick = { onSelect(l.id) },
            )
            .semantics(mergeDescendants = true) {
                stateDescription = when { loading -> "Loading"; !l.available -> "Unavailable"; on -> "On"; else -> "Off" }
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(KIcons.bulb, null, tint = if (on) K.amber else K.muted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.weight(1f))
            Pill(on)
        }
        Spacer(Modifier.height(2.dp))
        Text(l.name, color = K.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            when {
                loading -> "…"
                !l.available -> "Unavailable"
                on -> l.pct?.let { "$it%" } ?: "On"
                else -> "Off"
            },
            color = if (on) K.amberText else K.muted, fontSize = 12.sp,
        )
    }
}

@Composable
private fun Pill(on: Boolean) {
    Box(
        Modifier.width(36.dp).height(20.dp).clip(RoundedCornerShape(10.dp))
            .background(if (on) K.amber else K.lineStrong).padding(2.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(if (on) K.amberBg else K.muted))
    }
}
