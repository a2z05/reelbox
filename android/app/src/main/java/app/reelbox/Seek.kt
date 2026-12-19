package app.reelbox

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kashif_e.backdrop.Backdrop
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/*
 A thin seek bar that glides between updates, thickens while you drag and shows a frame preview above your finger.
 Three looks: plain line, dot-matrix (Nothing) and liquid glass (when a backdrop is given).
*/
@Composable
fun SeekBar(
    progress: Float, onSeek: (Float) -> Unit, thickness: Dp, modifier: Modifier = Modifier, glide: Boolean = true,
    color: Color = Color.White, dots: Boolean = false, accent: Color = Color.Red,
    glass: Backdrop? = null, durationMs: Long = 0, preview: (suspend (Float) -> ImageBitmap?)? = null,
) {
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val frameOf by rememberUpdatedState(preview)
    val density = LocalDensity.current
    val tick = rememberHaptics()
    var lastStep by remember { mutableIntStateOf(-1) }
    val smooth by animateFloatAsState(progress.coerceIn(0f, 1f), tween(if (glide) 240 else 0, easing = LinearEasing), label = "seek")
    val shown = if (dragging) drag else smooth
    val height by animateDpAsState(if (dragging) thickness * 2.5f else thickness, tween(if (glide) 140 else 0), label = "seekHeight")

    LaunchedEffect(dragging, drag) {
        val f = frameOf
        if (dragging && f != null) { delay(70); frame = f(drag) } else if (!dragging) frame = null
    }

    Box(modifier.fillMaxWidth().height(28.dp).onSizeChanged { width = it.width }
        .pointerInput(Unit) { detectTapGestures { o -> seek((o.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { o -> dragging = true; drag = (o.x / size.width).coerceIn(0f, 1f) },
                onDragEnd = { seek(drag); dragging = false },
                onDragCancel = { dragging = false },
                onHorizontalDrag = { change, _ ->
                    drag = (change.position.x / size.width).coerceIn(0f, 1f)
                    val step = (drag * 20).toInt()
                    if (step != lastStep) { lastStep = step; tick(false) }
                    change.consume()
                })
        }) {
        if (glass != null) {
            val track = maxOf(height, 8.dp)
            Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(track).liquid(glass, RoundedCornerShape(50), fill = .12f))
            Box(Modifier.align(Alignment.CenterStart).fillMaxWidth(shown.coerceIn(0f, 1f)).height(track - 4.dp).padding(horizontal = 2.dp)
                .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .9f)))
            if (dragging) Box(Modifier.align(Alignment.CenterStart).offset { IntOffset((shown * width - 14.dp.toPx()).roundToInt(), 0) }
                .size(28.dp).liquid(glass, CircleShape, strong = true, fill = .14f))
        } else Canvas(Modifier.fillMaxSize()) {
            val th = height.toPx()
            if (dots) {
                val step = 7.dp.toPx()
                val n = (size.width / step).toInt().coerceAtLeast(1)
                for (i in 0 until n) {
                    val x = (i + .5f) * step
                    drawCircle(color.copy(alpha = if (x <= size.width * shown) 1f else .3f), th * .55f, Offset(x, size.height / 2f))
                }
                drawCircle(accent, th * (if (dragging) 1.5f else .95f), Offset(size.width * shown, size.height / 2f))
            } else {
                val top = (size.height - th) / 2f
                val corner = CornerRadius(th / 2f)
                drawRoundRect(color.copy(alpha = .3f), Offset(0f, top), Size(size.width, th), corner)
                drawRoundRect(color, Offset(0f, top), Size(size.width * shown, th), corner)
                if (dragging) drawCircle(color, th * 1.4f, Offset(size.width * shown, size.height / 2f))
            }
        }

        if (dragging && (frame != null || frameOf != null)) {
            val bw = 92.dp
            val bh = 150.dp
            val bwPx = with(density) { bw.toPx() }
            val lift = with(density) { (bh + 44.dp).toPx() }
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier.offset { IntOffset((shown * width - bwPx / 2f).coerceIn(0f, (width - bwPx).coerceAtLeast(0f)).roundToInt(), -lift.roundToInt()) }.width(bw),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(bw, bh).then(if (glass != null) Modifier.liquid(glass, shape, fill = .06f) else Modifier.background(Color.Black.copy(alpha = .5f), shape))
                    .clip(shape).border(1.5.dp, Color.White.copy(alpha = .7f), shape)) {
                    frame?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Text(clock((shown * durationMs).toLong()), Modifier.padding(top = 4.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
