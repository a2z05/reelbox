package app.reelbox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/* Tap a video in the library: it plays right there, and you can tag, hide, share or remove it without leaving */
@Composable
fun LibraryPlayer(video: Video, store: Store, activity: MainActivity, close: () -> Unit) {
    val context = LocalContext.current
    val player = remember { ExoPlayer.Builder(context).build() }
    var tags by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    DisposableEffect(video.id) {
        player.repeatMode = Player.REPEAT_MODE_ONE
        if (video.images.isEmpty() || video.music.isNotEmpty()) {
            player.setMediaItem(mediaFor(activity, video))
            player.prepare()
            player.playWhenReady = true
        }
        onDispose { player.release() }
    }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (video.images.isNotEmpty()) SlidePost(video, true, false, store.get("slideSeconds", "4").toIntOrNull() ?: 4, ContentScale.Fit, Modifier.fillMaxSize())
            else AndroidView({ c -> PlayerView(c).apply { this.player = player; useController = true } }, Modifier.fillMaxSize())
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .6f), Color.Transparent)))
                    .statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text(video.name.substringBeforeLast('.'), Modifier.weight(1f), color = Color.White, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                IconButton({ tags = true }) { Icon(Icons.Filled.Sell, "Tags", tint = Color.White) }
                IconButton({ send(activity, video.uri, if (video.images.isNotEmpty()) "image/*" else "video/*") }) { Icon(Icons.Filled.Share, "Share", tint = Color.White) }
                IconButton({ video.hidden = !video.hidden; store.save(); store.revision++ }) { Icon(if (video.hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Hide", tint = Color.White) }
                IconButton({ confirm = true }) { Icon(Icons.Filled.Delete, "Remove", tint = Color.White) }
            }
        }
    }
    if (tags) TagSheet(store, video, { activity.smart.resuggest(store) }) { tags = false }
    if (confirm) AlertDialog({ confirm = false }, title = { Text("Remove from the library?") },
        text = { Text("The file stays on your phone. Only the library entry goes.") },
        confirmButton = { TextButton({ confirm = false; store.remove(video); close() }) { Text("Remove") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
}
