package app.reelbox

import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.kashif_e.backdrop.Backdrop
import com.kashif_e.backdrop.drawBackdrop
import com.kashif_e.backdrop.effects.blur
import com.kashif_e.backdrop.effects.lens
import com.kashif_e.backdrop.effects.vibrancy
import com.kashif_e.backdrop.highlight.Highlight
import com.kashif_e.backdrop.shadow.Shadow
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/* Which parts of the app are liquid glass. One menu in Settings drives every design. */
class GlassCfg(val nav: Boolean = false, val seek: Boolean = false, val actions: Boolean = false, val volume: Boolean = false, val preview: Boolean = true)

val LocalGlass = compositionLocalOf { GlassCfg() }

fun glassCfg(store: Store): GlassCfg {
    val master = Build.VERSION.SDK_INT >= 31 && store.get("glass", "false") == "true"
    fun on(key: String) = master && store.get(key, "true") == "true"
    return GlassCfg(on("glassNav"), on("glassSeek"), on("glassActions"), on("glassVol"), store.get("seekPreview", "true") == "true")
}

/* Blur, refraction and a rim light over whatever the backdrop captured */
fun Modifier.liquid(backdrop: Backdrop, shape: Shape, strong: Boolean = false, fill: Float = .10f): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
        vibrancy()
        blur((if (strong) 8 else 3).dp.toPx())
        lens((if (strong) 20 else 12).dp.toPx(), (if (strong) 36 else 22).dp.toPx())
    },
    highlight = { Highlight.Ambient },
    shadow = { Shadow(radius = 10.dp, color = Color.Black.copy(alpha = .18f)) },
    onDrawSurface = { drawRect(Color.White.copy(alpha = fill)) },
)

/* A floating glass tab bar that replaces the design's own bar */
@Composable
fun GlassNav(d: Design, tab: Int, onTab: (Int) -> Unit, backdrop: Backdrop, modifier: Modifier = Modifier) {
    val g = d.glyphs()
    val ink = if (tab == 0) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        modifier.navigationBarsPadding().padding(bottom = 12.dp)
            .liquid(backdrop, RoundedCornerShape(36.dp), strong = true, fill = .08f)
            .padding(6.dp),
        Arrangement.spacedBy(4.dp),
    ) {
        TABS.forEachIndexed { i, (label, _) ->
            val on = tab == i
            Column(
                Modifier.clip(RoundedCornerShape(28.dp)).background(if (on) ink.copy(alpha = .2f) else Color.Transparent)
                    .clickable { onTab(i) }.padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GlyphIcon(g.nav(i, on), label, tint = ink)
                Text(label, color = ink, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/* Replaces the system volume bar while the app is open */
@Composable
fun VolumePanel(activity: MainActivity, backdrop: Backdrop) {
    val tick = activity.volTick
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(tick) { if (tick > 0) { show = true; delay(1800); show = false } }
    val am = remember { activity.getSystemService(AudioManager::class.java) }
    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val level = activity.volume.coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize(), Alignment.CenterEnd) {
        AnimatedVisibility(show, enter = fadeIn() + slideInHorizontally { it }, exit = fadeOut() + slideOutHorizontally { it }) {
            Box(
                Modifier.padding(end = 14.dp).size(60.dp, 240.dp).liquid(backdrop, RoundedCornerShape(30.dp), strong = true, fill = .06f)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(onVerticalDrag = { change, _ ->
                            val f = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, (f * max).roundToInt(), 0)
                            activity.volume = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                            activity.volTick++
                            change.consume()
                        })
                    },
            ) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(maxOf(level, .14f)).padding(5.dp)
                    .clip(RoundedCornerShape(26.dp)).background(Color.White.copy(alpha = .9f)))
                Icon(
                    when { level <= 0f -> Icons.AutoMirrored.Filled.VolumeOff; level < .5f -> Icons.AutoMirrored.Filled.VolumeDown; else -> Icons.AutoMirrored.Filled.VolumeUp },
                    "Volume", Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), tint = Color.Black.copy(alpha = .75f))
            }
        }
    }
}
