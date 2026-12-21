package app.reelbox

import android.media.AudioManager
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.kashif_e.backdrop.shadow.InnerShadow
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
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
import androidx.compose.ui.graphics.lerp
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

/* Look and motion settings that every design shares. One menu in Settings drives them. */
class GlassCfg(
    val nav: Boolean = false, val seek: Boolean = false, val actions: Boolean = false, val volume: Boolean = false, val preview: Boolean = true,
    val clarity: Float = .4f, val bounce: Boolean = true, val motionBlur: Boolean = false, val blurAmount: Float = .5f,
    val top: Boolean = false, val sheets: Boolean = false, val haptics: Boolean = true,
)

val LocalGlass = compositionLocalOf { GlassCfg() }

fun glassCfg(store: Store): GlassCfg {
    val master = Build.VERSION.SDK_INT >= 31 && store.get("glass", "false") == "true"
    fun on(key: String) = master && store.get(key, "true") == "true"
    fun pct(key: String, d: Int) = (store.get(key, d.toString()).toIntOrNull() ?: d).coerceIn(0, 100) / 100f
    return GlassCfg(
        on("glassNav"), on("glassSeek"), on("glassActions"), on("glassVol"), store.get("seekPreview", "true") == "true",
        pct("glassClarity", 40), store.get("bounce", "true") == "true",
        Build.VERSION.SDK_INT >= 31 && store.get("motionBlur", "true") == "true", pct("motionBlurAmount", 50),
        on("glassTop"), on("glassSheets"), store.get("haptics", "true") == "true",
    )
}

/* Frosted glass: blur, refraction, a gradient sheen, a rim light and an inner shadow, tinted by the current theme */
@Composable
fun Modifier.liquid(backdrop: Backdrop, shape: Shape, strong: Boolean = false, fill: Float = .10f): Modifier {
    val scheme = MaterialTheme.colorScheme
    val frost = 1f - LocalGlass.current.clarity
    val tint = lerp(Color.White, scheme.primary, .18f)
    val top = fill * (.9f + 1.6f * frost)
    val bottom = fill * (.3f + .5f * frost)
    val blurDp = (if (strong) 5f else 2f) + (if (strong) 9f else 5f) * frost
    val shade = scheme.scrim
    val safe: Shape = if (shape is CornerBasedShape) shape else RoundedCornerShape(2.dp)
    return drawBackdrop(
        backdrop = backdrop,
        shape = { safe },
        effects = {
            vibrancy()
            blur(blurDp.dp.toPx())
            lens((if (strong) 24 else 16).dp.toPx(), (if (strong) 46 else 30).dp.toPx())
        },
        highlight = { Highlight.Default },
        shadow = { Shadow(radius = 12.dp, color = shade.copy(alpha = .2f)) },
        innerShadow = { InnerShadow(radius = 6.dp, alpha = .28f) },
        onDrawSurface = { drawRect(Brush.verticalGradient(listOf(tint.copy(alpha = top), tint.copy(alpha = bottom)))) },
    )
}

/* The glass tab bar keeps each design's own bar: flush icon bar (Instagram), text tabs with a plus (TikTok), soft bar (Material), floating pill or round dock */
@Composable
fun GlassNav(d: Design, tab: Int, onTab: (Int) -> Unit, backdrop: Backdrop, modifier: Modifier = Modifier) {
    val g = d.glyphs()
    val scheme = MaterialTheme.colorScheme
    val ink = if (tab == 0) Color.White else scheme.onSurface
    val dock = d.nav == Nav.Dock
    val tiktok = d.nav == Nav.TikTok
    val iconBar = d.nav == Nav.IconBar
    val flush = d.nav == Nav.Bar || iconBar || tiktok
    if (flush) {
        val shape: Shape = if (d.nav == Nav.Bar) RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 2.dp, bottomStart = 2.dp) else RoundedCornerShape(2.dp)
        Column(modifier.fillMaxWidth().liquid(backdrop, shape, strong = true, fill = .07f).navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(.5.dp).background(ink.copy(alpha = .2f)))
            Row(Modifier.fillMaxWidth().height(54.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0..2) {
                    val on = tab == i
                    val bump by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = .5f, stiffness = 500f), label = "navBump")
                    Box(Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onTab(i) }, Alignment.Center) {
                        when {
                            tiktok && i == 1 -> PlusButton { onTab(1) }
                            tiktok -> Text(TABS[i].first, color = ink.copy(alpha = if (on) 1f else .6f), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                            else -> Column(Modifier.graphicsLayer { scaleX = bump; scaleY = bump }, horizontalAlignment = Alignment.CenterHorizontally) {
                                val chip = if (d.nav == Nav.Bar && on) Modifier.background(scheme.primary.copy(alpha = .22f), RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 4.dp) else Modifier
                                Box(chip) { GlyphIcon(g.nav(i, on), TABS[i].first, Modifier.size(if (iconBar) 28.dp else 24.dp), ink.copy(alpha = if (on || iconBar) 1f else .7f)) }
                                if (d.nav == Nav.Bar) Text(TABS[i].first, color = ink, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
        return
    }
    val wide = false
    val shape: Shape = if (dock) CircleShape else RoundedCornerShape(26.dp)
    val pill: Shape = if (dock) CircleShape else RoundedCornerShape(24.dp)
    val labels = !dock
    Row(
        modifier.navigationBarsPadding().padding(bottom = 12.dp).then(if (wide) Modifier.padding(horizontal = 14.dp).fillMaxWidth() else Modifier)
            .liquid(backdrop, shape, strong = true, fill = .08f).padding(6.dp),
        Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        for (i in 0..2) {
            val on = tab == i
            val bump by animateFloatAsState(if (on) 1.1f else 1f, spring(dampingRatio = .5f, stiffness = 500f), label = "navBump")
            val cell = Modifier.graphicsLayer { scaleX = bump; scaleY = bump }.clip(pill)
                .background(if (on) scheme.primary.copy(alpha = .24f) else Color.Transparent).clickable { onTab(i) }
            Column(cell.padding(horizontal = if (dock) 12.dp else 18.dp, vertical = if (dock) 12.dp else 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                GlyphIcon(g.nav(i, on), TABS[i].first, Modifier.size(if (dock) 26.dp else 24.dp), ink)
                if (labels) Text(TABS[i].first, color = ink, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/* Replaces the system volume bar while the app is open */
@Composable
fun VolumePanel(activity: MainActivity, backdrop: Backdrop) {
    val scheme = MaterialTheme.colorScheme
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
                    .clip(MaterialTheme.shapes.large).background(scheme.primary.copy(alpha = .92f)))
                Icon(
                    when { level <= 0f -> Icons.AutoMirrored.Filled.VolumeOff; level < .5f -> Icons.AutoMirrored.Filled.VolumeDown; else -> Icons.AutoMirrored.Filled.VolumeUp },
                    "Volume", Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), tint = scheme.onPrimary)
            }
        }
    }
}

/* Bottom sheets: with glass on, the window behind them is blurred */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(onDismissRequest: () -> Unit, sheetState: SheetState = rememberModalBottomSheetState(), content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest, sheetState = sheetState) {
        WindowBlur()
        content()
    }
}

@Composable
fun WindowBlur(radius: Int = 40) {
    val on = LocalGlass.current.sheets
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        if (on && window != null && Build.VERSION.SDK_INT >= 31) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.also { it.blurBehindRadius = radius }
        }
    }
}

/* A light tick, or a firm one, when haptics are on */
@Composable
fun rememberHaptics(): (Boolean) -> Unit {
    val haptic = LocalHapticFeedback.current
    val on = LocalGlass.current.haptics
    return remember(haptic, on) { { strong: Boolean -> if (on) haptic.performHapticFeedback(if (strong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove) } }
}
