package app.reelbox

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun thumbSource(v: Video): Uri = if (v.images.isNotEmpty()) Uri.parse(v.images.first()) else v.uri

@Composable
fun PostImage(uri: String, scale: ContentScale, modifier: Modifier) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 1600) decoder.setTargetSampleSize(longest / 1600)
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    image?.let { Image(it, null, modifier, contentScale = scale) } ?: Box(modifier.background(Color(0xFF151515)))
}

/* A photo post: its photos stay together, swipe sideways or let them advance on their own while the song plays */
@Composable
fun SlidePost(video: Video, active: Boolean, paused: Boolean, seconds: Int, scale: ContentScale, modifier: Modifier = Modifier) {
    val pages = video.images
    val state = rememberPagerState { pages.size }
    LaunchedEffect(active, paused, state.currentPage) {
        if (active && !paused && pages.size > 1) {
            delay(seconds.coerceIn(1, 30) * 1000L)
            state.animateScrollToPage((state.currentPage + 1) % pages.size)
        }
    }
    Box(modifier) {
        HorizontalPager(state, Modifier.fillMaxSize()) { PostImage(pages[it], scale, Modifier.fillMaxSize()) }
        if (pages.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            pages.indices.forEach { i ->
                val on = i == state.currentPage
                Box(Modifier.size(if (on) 8.dp else 6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (on) 1f else .45f)))
            }
        }
    }
}

/* Change the song of a photo post */
@Composable
fun SongDialog(video: Video, activity: MainActivity, store: Store, player: ExoPlayer, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    fun change(kind: Int) {
        scope.launch {
            val uri = if (kind == 2) "" else withContext(Dispatchers.IO) { activity.music.pick(video.images, ai = kind == 1) }.orEmpty()
            video.music = uri
            store.save()
            if (uri.isNotEmpty()) { player.setMediaItem(mediaFor(activity, video)); player.prepare(); player.playWhenReady = true } else player.clearMediaItems()
            if (kind != 2 && uri.isEmpty()) activity.say("Choose a music folder first")
            close()
        }
    }
    AlertDialog(close, confirmButton = { TextButton(close) { Text("Close") } }, title = { Text("Song for this post") }, text = {
        Column {
            TextButton({ change(0) }) { Text("Shuffle a random song") }
            TextButton({ change(1) }, enabled = activity.smart.ready) { Text("Match with AI") }
            TextButton({ change(2) }) { Text("No song") }
            TextButton({ close(); activity.musicPicker.launch(null) }) { Text("Choose music folder") }
        }
    })
}
