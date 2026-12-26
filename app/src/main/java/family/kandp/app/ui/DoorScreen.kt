package family.kandp.app.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import family.kandp.app.HouseConfig
import family.kandp.app.ha.Conn
import family.kandp.app.ha.HomeAssistant
import kotlinx.coroutines.launch

@Composable
fun DoorRoute(ha: HomeAssistant) {
    val conn by ha.conn.collectAsStateWithLifecycle()
    val lights by ha.lights.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    var stream by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val connected = conn == Conn.Connected

    LaunchedEffect(connected) {
        if (!connected) return@LaunchedEffect
        snapshot = runCatching { ha.snapshot() }.getOrNull()
        stream = runCatching { ha.streamUrl() }.onFailure { message = "Live view isn't available: ${it.message}" }.getOrNull()
    }

    val porchOn = HouseConfig.porchLights.any { lights[it]?.on == true }
    DoorContent(
        video = {
            val url = stream
            if (url != null) LivePlayer(url, Modifier.fillMaxSize()) else Still(snapshot)
        },
        live = stream != null,
        porchOn = porchOn,
        message = message,
        onSnapshot = { scope.launch { snapshot = runCatching { ha.snapshot() }.getOrNull(); stream = null; message = "Showing a still. Leave and come back for live view." } },
        onPorch = { ha.setLights(HouseConfig.porchLights, !porchOn) },
    )
}

@Composable
fun DoorContent(
    video: @Composable () -> Unit,
    live: Boolean,
    porchOn: Boolean,
    message: String?,
    onSnapshot: () -> Unit,
    onPorch: () -> Unit,
) {
    Page("Reolink · front door", "Doorbell") {
        val shape = RoundedCornerShape(20.dp)
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(shape).background(K.surface2).border(1.dp, K.line, shape)) {
            video()
            if (live) {
                Row(
                    Modifier.padding(12.dp).clip(RoundedCornerShape(99.dp)).background(K.bg.copy(alpha = 0.72f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Dot(K.coral, 7)
                    Text("Live", color = K.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (message != null) Text(message, color = K.muted, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DoorButton(KIcons.camera, "Still photo", false, Modifier.weight(1f), onSnapshot)
            DoorButton(KIcons.bulb, if (porchOn) "Porch lights on" else "Porch lights", porchOn, Modifier.weight(1f), onPorch)
        }
        KCard {
            Text("Ring history", color = K.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Rings and visitors will show here in a later version.", color = K.muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DoorButton(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.height(72.dp).clip(shape).background(if (on) K.amberBg else K.surface)
            .border(1.dp, if (on) K.amberLine else K.line, shape)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (on) K.amber else K.text, modifier = Modifier.size(22.dp))
        Text(label, color = K.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun Still(image: ImageBitmap?) {
    if (image != null) {
        Image(image, contentDescription = "Front door camera", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Connecting to the camera…", color = K.muted, fontSize = 13.sp)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun LivePlayer(url: String, modifier: Modifier) {
    val context = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            setMediaItem(MediaItem.fromUri(url))
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = {
            PlayerView(it).apply {
                this.player = player
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                contentDescription = "Front door live view"
            }
        },
        modifier = modifier,
    )
}
