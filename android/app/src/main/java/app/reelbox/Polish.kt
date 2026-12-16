package app.reelbox

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/* Short branded curtain on launch; the library loads underneath it */
@Composable
fun SplashOverlay(store: Store, onDone: () -> Unit) {
    val context = LocalContext.current
    val systemStill = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, "animator_duration_scale", 1f) == 0f
    }
    val still = store.get("reduceMotion", "false") == "true" || systemStill
    val appear = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!still) appear.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        delay(if (still) 300 else 520)
        onDone()
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.art), null, Modifier.size(104.dp).clip(RoundedCornerShape(26.dp))
                .graphicsLayer { alpha = appear.value; val s = .88f + .12f * appear.value; scaleX = s; scaleY = s })
            Spacer(Modifier.height(18.dp))
            Text("Reelsbox", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Your camera roll, on shuffle.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/* Thumbnail placeholder that breathes a little while the frame is decoded; static when motion is reduced */
@Composable
fun Skeleton(modifier: Modifier) {
    val context = LocalContext.current
    val still = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, "animator_duration_scale", 1f) == 0f
    }
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    if (still) { Box(modifier.background(base)); return }
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = .45f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "alpha")
    Box(modifier.drawBehind { drawRect(base.copy(alpha = pulse)) })
}
