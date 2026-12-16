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
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.automirrored.filled.Send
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
fun Feed(store: Store, activity: MainActivity, add: () -> Unit, top: Dp, bottom: Dp, design: Design) {
    var feed by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val queue = remember(feed, store.revision) { mutableStateListOf<Video>().apply { addAll(store.rank(feed)) } }
    var more by remember { mutableStateOf<Video?>(null) }
    var collect by remember { mutableStateOf<Video?>(null) }
    var subTarget by remember { mutableStateOf<Video?>(null) }
    var tagFor by remember { mutableStateOf<Video?>(null) }
    fun tint(on: Boolean) = Color.White.copy(alpha = if (on) 1f else .5f)
    val quip = remember(feed) {
        when {
            feed == "liked" -> Fun.LIKED_EMPTY.random()
            feed.startsWith("c:") -> Fun.COLLECTION_EMPTY.random()
            else -> Fun.FEED_EMPTY.random()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (queue.isEmpty()) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Empty(
                    when { feed == "liked" -> "No likes yet"; feed.startsWith("c:") -> "This collection is empty"; else -> "Add your videos" },
                    quip, if (feed.isEmpty()) add else null, onDark = true)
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
            LaunchedEffect(activity.inForeground, paused, more, collect, tagFor, pager.settledPage) {
                player.playWhenReady = (activity.inForeground || store.get("background", "false") == "true") && !paused && more == null && collect == null && tagFor == null
            }

            VerticalPager(pager, Modifier.fillMaxSize()) { page ->
                Clip(store, activity, queue[page], player, page == pager.settledPage, position, bottom, design,
                    onPause = { paused = !paused }, onMore = { more = queue[page] }, onTag = { feed = "t:$it" })
            }
            more?.let { v -> MoreSheet(store, v, player, { more = null }, { subTarget = v; subtitles.launch(arrayOf("*/*")) }, { collect = v }, { tagFor = v }) }
            collect?.let { v -> CollectionDialog(store, listOf(v.id)) { collect = null } }
            tagFor?.let { v -> TagDialog(store, v) { tagFor = null } }
        }
        FeedTop(design, feed, { feed = it }, store, add, top)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreSheet(store: Store, v: Video, player: ExoPlayer, close: () -> Unit, addSubtitles: () -> Unit, collect: () -> Unit, tags: () -> Unit) {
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
                ListItem({ Text("Tags") }, Modifier.clickable { close(); tags() }, supportingContent = { Text((v.tags + v.aiTags).joinToString(" ") { "#$it" }.ifEmpty { "Add tags to find this video later" }) }, leadingContent = { Icon(Icons.Filled.Edit, null) })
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
fun Clip(store: Store, activity: MainActivity, video: Video, player: ExoPlayer, active: Boolean, position: Float, bottom: Dp, design: Design, onPause: () -> Unit, onMore: () -> Unit, onTag: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val heart = remember { Animatable(0f) }
    var holding by remember { mutableFloatStateOf(0f) }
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
                    if (o.x < size.width * .25f || o.x > size.width * .75f) {
                        buzz(); holding = store.get("holdSpeed", "2").toFloat(); player.setPlaybackSpeed(holding)
                    } else if (store.get("holdMiddle", "Options") == "Options") { buzz(); onMore() }
                },
                onPress = { tryAwaitRelease(); holding = 0f; player.setPlaybackSpeed(store.get("speed", "1").toFloat()) })
        })
        /* Scrim so the feed tabs stay readable over bright frames */
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(120.dp)
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .55f), Color.Transparent))))
        if (heart.value > 0f) Icon(Icons.Filled.Favorite, null, Modifier.align(Alignment.Center).size(120.dp).scale(heart.value), tint = design.like)
        /* so a held edge never looks like a freeze: say the speed out loud */
        if (holding > 0f) Row(Modifier.align(Alignment.Center).clip(CircleShape).background(Color.Black.copy(alpha = .6f)).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.FastForward, null, Modifier.size(22.dp), tint = Color.White)
            Text("${holding}×", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }

        /* Scrim so white captions and icons stay readable over bright frames */
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(240.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .72f)))))
        /* lifted clear of the floating add button on designs that have one */
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 48.dp + bottom + if (design.fab) 78.dp else 0.dp), Arrangement.spacedBy(10.dp), Alignment.End) {
            (video.tags + video.aiTags).distinct().take(3).forEach { t ->
                Box(Modifier.heightIn(min = 44.dp).clickable { onTag(t) }, contentAlignment = Alignment.Center) {
                    Text("#$t", Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .68f)).padding(horizontal = 10.dp, vertical = 5.dp),
                        color = if (t in video.tags) Color.White else Color.White.copy(alpha = .85f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            Action(if (video.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (video.liked) "Unlike" else "Like", if (video.liked) design.like else Color.White) { like(!video.liked); buzz() }
            Action(if (design.feed == FeedStyle.Instagram) Icons.AutoMirrored.Filled.Send else Icons.Filled.Share, "Share") { send(activity, video.uri, "video/*") }
            Action(Icons.Filled.MoreVert, "More") { onMore() }
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = bottom)) {
            Caption(design, video, active, position, player)
            Box(Modifier.fillMaxWidth().padding(end = if (design.fab) 72.dp else 0.dp)) {
                if (design.expressive) LinearWavyProgressIndicator(progress = { if (active) position else 0f },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).align(Alignment.Center), color = Color.White, trackColor = Color.White.copy(alpha = .3f))
                Slider(if (active) position else 0f, { if (player.duration > 0) player.seekTo((it * player.duration).toLong()) },
                    Modifier.padding(horizontal = 8.dp).height(32.dp).semantics { contentDescription = "Seek" },
                    colors = if (design.expressive) SliderDefaults.colors(thumbColor = Color.Transparent, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent) else SliderDefaults.colors())
            }
        }
    }
}

@Composable
fun Caption(design: Design, video: Video, active: Boolean, position: Float, player: ExoPlayer) {
    val time = if (active && player.duration > 0) "${clock((position * player.duration).toLong())} / ${clock(player.duration)}" else ""
    val title = video.name.substringBeforeLast('.')
    when (design.feed) {
        FeedStyle.TikTok -> Column(Modifier.padding(start = 16.dp, end = 80.dp)) {
            Text("@" + video.source.lowercase().replace(" ", ""), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(time, color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.labelMedium)
        }
        FeedStyle.Instagram -> Row(Modifier.padding(start = 16.dp, end = 80.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = .25f)), Alignment.Center) { Text(video.source.take(1), color = Color.White, fontWeight = FontWeight.Bold) }
            Column(Modifier.padding(start = 10.dp)) {
                Text(video.source, color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(title, color = Color.White.copy(alpha = .85f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
        FeedStyle.Standard -> Row(Modifier.padding(start = 16.dp, end = 80.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(video.source, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(time, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun BoxScope.FeedTop(design: Design, feed: String, setFeed: (String) -> Unit, store: Store, add: () -> Unit, top: Dp) {
    var menu by remember { mutableStateOf(false) }
    fun tint(on: Boolean) = Color.White.copy(alpha = if (on) 1f else .55f)
    val options = listOf("" to "For you", "liked" to "Liked") + store.collections.keys.map { "c:$it" to it } + (if (feed.startsWith("t:")) listOf(feed to "#" + feed.drop(2)) else emptyList())
    when (design.feed) {
        FeedStyle.Instagram -> Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(top = top, start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(Modifier.clickable { menu = true }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (feed.isEmpty()) "Reels" else options.find { it.first == feed }?.second ?: "Reels", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    Icon(Icons.Filled.KeyboardArrowDown, null, tint = Color.White)
                }
                DropdownMenu(menu, { menu = false }) { options.forEach { (k, name) -> DropdownMenuItem({ Text(name) }, { setFeed(k); menu = false }) } }
            }
            Spacer(Modifier.weight(1f))
            IconButton(add) { Icon(Icons.Filled.Add, "Add videos", tint = Color.White) }
        }
        FeedStyle.TikTok -> Row(Modifier.align(Alignment.TopCenter).padding(top = top), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            options.take(2).forEach { (k, name) ->
                Column(Modifier.clickable { setFeed(k) }.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(name, color = tint(feed == k), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Box(Modifier.padding(top = 4.dp).size(24.dp, 3.dp).background(if (feed == k) Color.White else Color.Transparent))
                }
            }
            if (options.size > 2) Box {
                Text("More", Modifier.clickable { menu = true }.padding(vertical = 10.dp), color = tint(feed.startsWith("c:") || feed.startsWith("t:")), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                DropdownMenu(menu, { menu = false }) { options.drop(2).forEach { (k, name) -> DropdownMenuItem({ Text(name) }, { setFeed(k); menu = false }) } }
            }
        }
        FeedStyle.Standard -> Row(Modifier.align(Alignment.TopCenter).padding(top = top, start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            options.take(2).forEach { (k, name) ->
                val on = feed == k
                TextButton({ setFeed(k) }) {
                    Text(name, color = if (on) Color.White else Color.White.copy(alpha = .62f), fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
            if (options.size > 2) Box {
                val on = feed.startsWith("c:") || feed.startsWith("t:")
                TextButton({ menu = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(options.find { it.first == feed && it.first.length > 1 && it.first != "liked" }?.second ?: "More",
                            color = tint(on), fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                        Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp), tint = tint(on))
                    }
                }
                DropdownMenu(menu, { menu = false }) { options.drop(2).forEach { (k, name) -> DropdownMenuItem({ Text(name) }, { setFeed(k); menu = false }) } }
            }
        }
    }
}
