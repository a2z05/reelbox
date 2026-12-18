package app.reelbox

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/* A thin seek bar that glides between updates, thickens while you drag and shows its thumb only then */
@Composable
fun SeekBar(progress: Float, onSeek: (Float) -> Unit, thickness: Dp, modifier: Modifier = Modifier, glide: Boolean = true, color: Color = Color.White) {
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val seek by rememberUpdatedState(onSeek)
    val smooth by animateFloatAsState(progress.coerceIn(0f, 1f), tween(if (glide) 240 else 0, easing = LinearEasing), label = "seek")
    val shown = if (dragging) drag else smooth
    val height by animateDpAsState(if (dragging) thickness * 2.5f else thickness, tween(if (glide) 140 else 0), label = "seekHeight")
    Box(modifier.fillMaxWidth().height(28.dp)
        .pointerInput(Unit) { detectTapGestures { o -> seek((o.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { o -> dragging = true; drag = (o.x / size.width).coerceIn(0f, 1f) },
                onDragEnd = { seek(drag); dragging = false },
                onDragCancel = { dragging = false },
                onHorizontalDrag = { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f); change.consume() })
        }) {
        Canvas(Modifier.fillMaxSize()) {
            val th = height.toPx()
            val top = (size.height - th) / 2f
            val corner = CornerRadius(th / 2f)
            drawRoundRect(color.copy(alpha = .3f), Offset(0f, top), Size(size.width, th), corner)
            drawRoundRect(color, Offset(0f, top), Size(size.width * shown, th), corner)
            if (dragging) drawCircle(color, th * 1.4f, Offset(size.width * shown, size.height / 2f))
        }
    }
}
