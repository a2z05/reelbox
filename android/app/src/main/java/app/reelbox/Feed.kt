package app.reelbox

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*
import java.io.File
import java.text.DateFormat
import java.util.Date

fun mediaFor(activity: MainActivity, v: Video): MediaItem {
    val builder = MediaItem.Builder().setUri(v.uri)
    if (v.subtitle.isNotEmpty()) {
        val file = File(activity.filesDir, "subs/${v.id}.${v.subtitle}")
        if (file.exists()) builder.setSubtitleConfigurations(listOf(
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file))
                .setMimeType(if (v.subtitle == "vtt") MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()))
    }
    return builder.build()
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun Feed(store: Store, activity: MainActivity, add: () -> Unit, top: Dp, bottom: Dp) {
    var feed by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val queue = remember(feed, store.revision) { mutableStateListOf<Video>().apply { addAll(store.rank(feed)) } }
    var more by remember { mutableStateOf<Video?>(null) }
    var collect by remember { mutableStateOf<Video?>(null) }
    var subTarget by remember { mutableStateOf<Video?>(null) }
    fun tint(on: Boolean) = Color.White.copy(alpha = if (on) 1f else .5f)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (queue.isEmpty()) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Empty(
                    when { feed == "liked" -> "No likes yet"; feed.startsWith("c:") -> "This collection is empty"; else -> "Add your videos" },
                    if (feed == "liked") "Double tap a video to like it." else "Everything plays offline.", if (feed.isEmpty()) add else null)
            }
        } else key(feed, store.revision) {
            val pager = rememberPagerState { queue.size }
            val player = remember { ExoPlayer.Builder(activity).build() }
            val scope = rememberCoroutineScope()
            var position by remember { mutableFloatStateOf(0f) }
            var paused by remember { mutableStateOf(false) }
            val current = queue[pager.settledPage.coerceAtMost(queue.lastIndex)]
            DisposableEffect(Unit) { onDispose { player.release() } }
            DisposableEffect(player) {
                val listener = object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        queue.getOrNull(pager.settledPage)?.broken = true
                        activity.say("This video can't be played")
                    }
                }
                player.addListener(listener)
                onDispose { player.removeListener(listener) }
            }
            val subtitles = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                val target = subTarget
                if (uri != null && target != null) runCatching {
                    val bytes = activity.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    val ext = if (bytes.decodeToString(0, minOf(6, bytes.size)) == "WEBVTT") "vtt" else "srt"
                    val dir = File(activity.filesDir, "subs").apply { mkdirs() }
                    File(dir, "${target.id}.$ext").writeBytes(bytes)
                    target.subtitle = ext; store.save()
                    if (target.id == current.id) {
                        val at = player.currentPosition
                        player.setMediaItem(mediaFor(activity, target)); player.prepare(); player.seekTo(at)
                    }
                    activity.say("Subtitles added")
                }.onFailure { activity.say("That subtitle file could not be read") }
            }

            LaunchedEffect(pager.settledPage) {
                var furthest = 0f
                var last = 0f
                paused = false
                position = 0f
                player.setPlaybackSpeed(store.get("speed", "1").toFloat())
                player.setMediaItem(mediaFor(activity, current))
                player.prepare()
                if (store.get("resume", "true") == "true" && current.lastPos > .03f && current.duration > 0) player.seekTo((current.lastPos * current.duration).toLong())
                if (pager.settledPage >= queue.lastIndex - 1 && queue.size > 1) queue.addAll(store.rank(feed))
                try {
                    var advanced = false
                    while (true) {
                        val autoNext = store.get("autoNext", "false") == "true"
                        player.repeatMode = if (autoNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                        if (player.duration > 0) {
                            position = (player.currentPosition.toFloat() / player.duration).coerceIn(0f, 1f)
                            if (current.duration == 0L) current.duration = player.duration
                        }
                        furthest = maxOf(furthest, position)
                        last = position
                        if (autoNext && !advanced && player.playbackState == Player.STATE_ENDED && pager.currentPage < queue.lastIndex) {
                            advanced = true
                            scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                        }
                        delay(200)
                    }
                } finally {
                    current.views++
                    current.score += furthest
                    current.seen = System.currentTimeMillis()
                    current.lastPos = if (last > .95f) 0f else last
                    store.save()
                }
            }
            LaunchedEffect(activity.inForeground, paused, more, collect, pager.settledPage) {
                player.playWhenReady = (activity.inForeground || store.get("background", "false") == "true") && !paused && more == null && collect == null
            }

            VerticalPager(pager, Modifier.fillMaxSize()) { page ->
                Clip(store, activity, queue[page], player, page == pager.settledPage, position, bottom,
                    onPause = { paused = !paused }, onMore = { more = queue[page] })
            }
            more?.let { v -> MoreSheet(store, v, player, { more = null }, { subTarget = v; subtitles.launch(arrayOf("*/*")) }, { collect = v }) }
            collect?.let { v -> CollectionDialog(store, listOf(v.id)) { collect = null } }
        }
        Row(Modifier.align(Alignment.TopCenter).padding(top = top), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ feed = "" }) { Text("For you", color = tint(feed.isEmpty())) }
            TextButton({ feed = "liked" }) { Text("Liked", color = tint(feed == "liked")) }
            if (store.collections.isNotEmpty()) Box {
                TextButton({ menu = true }) { Text(if (feed.startsWith("c:")) feed.drop(2) else "Collections", color = tint(feed.startsWith("c:"))) }
                DropdownMenu(menu, { menu = false }) {
                    store.collections.keys.toList().forEach { name -> DropdownMenuItem({ Text(name) }, { feed = "c:$name"; menu = false }) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreSheet(store: Store, v: Video, player: ExoPlayer, close: () -> Unit, addSubtitles: () -> Unit, collect: () -> Unit) {
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    ModalBottomSheet(close) {
        LazyColumn {
            item {
                val facts = listOfNotNull(v.source, DateFormat.getDateInstance().format(Date(v.date)), "${v.size / 1_000_000} MB",
                    v.duration.takeIf { it > 0 }?.let { "${it / 1000} s" }, v.width.takeIf { it > 0 }?.let { "$it×${v.height}" }).joinToString(", ")
                ListItem({ Text(v.name, maxLines = 2) }, supportingContent = { Text(facts) })
                Text("Speed", Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge)
                val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f)
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(speeds.size) { i -> FilterChip(speed == speeds[i], { speed = speeds[i]; player.setPlaybackSpeed(speeds[i]) }, { Text("${speeds[i]}×") }) }
                }
                Text("Source", Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge)
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SOURCES.size) { i -> FilterChip(v.source == SOURCES[i], { v.source = SOURCES[i]; store.save() }, { Text(SOURCES[i]) }) }
                }
                ListItem({ Text("Add to collection") }, Modifier.clickable { close(); collect() }, leadingContent = { Icon(Icons.Filled.Add, null) })
                ListItem({ Text("Add subtitles") }, Modifier.clickable { addSubtitles() }, supportingContent = { Text("An .srt or .vtt file") }, leadingContent = { Icon(Icons.Filled.Subtitles, null) })
                ListItem({ Text(if (v.hidden) "Show in feed" else "Hide from feed") }, Modifier.clickable { v.hidden = !v.hidden; store.save(); store.revision++; close() },
                    supportingContent = { Text("Stays in your library") }, leadingContent = { Icon(if (v.hidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, null) })
                ListItem({ Text("Remove from Reelsbox") }, Modifier.clickable { close(); store.remove(v) },
                    supportingContent = { Text("The file stays on your phone") }, leadingContent = { Icon(Icons.Filled.Delete, null) })
            }
        }
    }
}

fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
fun Clip(store: Store, activity: MainActivity, video: Video, player: ExoPlayer, active: Boolean, position: Float, bottom: Dp, onPause: () -> Unit, onMore: () -> Unit) {
    val scope = rememberCoroutineScope()
    val heart = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    val fill = store.get("fit", "Whole video") == "Fill screen"
    val still = store.get("reduceMotion", "false") == "true" ||
        android.provider.Settings.Global.getFloat(activity.contentResolver, "animator_duration_scale", 1f) == 0f
    fun like(value: Boolean) { video.liked = value; store.save() }
    fun buzz() { if (store.get("haptics", "true") == "true") haptic.performHapticFeedback(HapticFeedbackType.LongPress) }

    Box(Modifier.fillMaxSize()) {
        if (active) AndroidView(
            factory = { PlayerView(it).apply { useController = false; keepScreenOn = store.get("awake", "true") == "true" } },
            modifier = Modifier.fillMaxSize(),
            update = {
                it.player = player
                it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                it.subtitleView?.setFractionalTextSize(0.0533f * store.get("subSize", "1").toFloat())
            },
            onRelease = { it.player = null })
        else Thumbnail(video, Modifier.fillMaxSize(), if (fill) ContentScale.Crop else ContentScale.Fit)

        Box(Modifier.fillMaxSize().pointerInput(video.id) {
            detectTapGestures(
                onTap = { if (store.get("tap", "Pause") == "Pause") onPause() },
                onDoubleTap = { o ->
                    if (store.get("doubleTap", "Like") == "Like") {
                        like(true); buzz()
                        scope.launch {
                            if (still) { heart.snapTo(1f); delay(350) } else { heart.snapTo(.2f); heart.animateTo(1f, spring(dampingRatio = .4f)); delay(250) }
                            heart.snapTo(0f)
                        }
                    } else {
                        val step = store.get("seekStep", "10").toLong() * 1000
                        player.seekTo((player.currentPosition + if (o.x < size.width / 2f) -step else step).coerceAtLeast(0))
                    }
                },
                onLongPress = { o ->
                    if (o.x < size.width * .25f || o.x > size.width * .75f) { buzz(); player.setPlaybackSpeed(store.get("holdSpeed", "2").toFloat()) }
                    else if (store.get("holdMiddle", "Options") == "Options") { buzz(); onMore() }
                },
                onPress = { tryAwaitRelease(); player.setPlaybackSpeed(store.get("speed", "1").toFloat()) })
        })
        if (heart.value > 0f) Icon(Icons.Filled.Favorite, null, Modifier.align(Alignment.Center).size(120.dp).scale(heart.value), tint = Color(0xFFFF4867))

        Column(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 48.dp + bottom), Arrangement.spacedBy(8.dp)) {
            Action(if (video.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (video.liked) "Unlike" else "Like", if (video.liked) Color(0xFFFF4867) else Color.White) { like(!video.liked); buzz() }
            Action(Icons.Filled.Share, "Share") { send(activity, video.uri, "video/*") }
            Action(Icons.Filled.MoreVert, "More") { onMore() }
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = bottom)) {
            Row(Modifier.padding(start = 16.dp, end = 80.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(video.source, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (active && player.duration > 0) Text("${clock((position * player.duration).toLong())} / ${clock(player.duration)}", color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelMedium)
            }
            Slider(if (active) position else 0f, { if (player.duration > 0) player.seekTo((it * player.duration).toLong()) },
                Modifier.padding(horizontal = 8.dp).height(32.dp).semantics { contentDescription = "Seek" })
        }
    }
}
