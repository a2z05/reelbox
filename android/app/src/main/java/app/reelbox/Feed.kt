package app.reelbox

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import android.graphics.Bitmap
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import android.media.MediaMetadataRetriever
import android.view.LayoutInflater
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.kashif_e.backdrop.backdrops.layerBackdrop
import com.kashif_e.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/* The feed for a filter: collections, tags, likes, or an AI description (q:) */
fun feedList(store: Store, smart: Smart, feed: String): List<Video> =
    if (feed.startsWith("q:") && smart.ready) {
        val scores = smart.search(feed.drop(2), store.videos.filter { !it.hidden }.map { it.id })
        store.videos.filter { it.id in scores }.sortedByDescending { scores[it.id] }
    } else store.rank(feed)

fun mediaFor(activity: MainActivity, v: Video): MediaItem {
    val builder = MediaItem.Builder().setUri(if (v.images.isNotEmpty()) Uri.parse(v.music) else v.uri)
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
    val queue = remember(feed, store.revision) { mutableStateListOf<Video>().apply { addAll(feedList(store, activity.smart, feed)) } }
    var more by remember { mutableStateOf<Video?>(null) }
    var collect by remember { mutableStateOf<Video?>(null) }
    var subTarget by remember { mutableStateOf<Video?>(null) }
    var tagFor by remember { mutableStateOf<Video?>(null) }
    var tagSheet by remember { mutableStateOf<Video?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    val topBackdrop = rememberLayerBackdrop()
    var songFor by remember { mutableStateOf<Video?>(null) }
    fun tint(on: Boolean) = Color.White.copy(alpha = if (on) 1f else .5f)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (queue.isEmpty()) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Empty(
                    when { feed == "liked" -> "No likes yet"; feed.startsWith("c:") -> "This collection is empty"; feed.startsWith("t:") || feed.startsWith("q:") -> "No videos found"; else -> "Add your videos" },
                    if (feed == "liked") "Double tap a video to like it." else "Everything plays offline.", if (feed.isEmpty()) add else null)
            }
        } else key(feed, store.revision) {
            val pager = rememberPagerState { queue.size }
            val players = remember { arrayOf(ExoPlayer.Builder(activity).build(), ExoPlayer.Builder(activity).build().also { it.volume = 0f }) }
            var front by remember { mutableIntStateOf(0) }
            var spareId by remember { mutableLongStateOf(-1L) }
            val player = players[front]
            val spare = players[1 - front]
            val scope = rememberCoroutineScope()
            var position by remember { mutableFloatStateOf(0f) }
            var paused by remember { mutableStateOf(false) }
            val current = queue[pager.settledPage.coerceAtMost(queue.lastIndex)]
            DisposableEffect(Unit) { onDispose { players.forEach { it.release() } } }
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
                val dual = store.get("dualPlayer", "true") == "true"
                var p = player
                if (dual && spareId == current.id && current.images.isEmpty() && !current.broken) {
                    // The next video was already loaded on the spare player: it becomes the front one, and the old one goes quiet
                    val old = player
                    front = 1 - front
                    p = players[front]
                    old.playWhenReady = false
                    old.volume = 0f
                    old.stop()
                    old.clearMediaItems()
                    p.volume = 1f
                } else {
                    p.volume = 1f
                    if (current.images.isEmpty() || current.music.isNotEmpty()) { p.setMediaItem(mediaFor(activity, current)); p.prepare() } else p.clearMediaItems()
                }
                spareId = -1L
                p.setPlaybackSpeed(store.get("speed", "1").toFloat())
                if (store.get("resume", "false") == "true" && current.lastPos > .03f && current.duration > 0) p.seekTo((current.lastPos * current.duration).toLong())
                // Load the next video on the other player, paused and muted, so the swipe lands on a ready picture
                val spareP = players[1 - front]
                spareP.playWhenReady = false
                spareP.volume = 0f
                val nextVideo = queue.getOrNull(pager.settledPage + 1)
                if (dual && nextVideo != null && nextVideo.images.isEmpty() && !nextVideo.broken) {
                    spareP.setMediaItem(mediaFor(activity, nextVideo))
                    spareP.prepare()
                    spareP.playWhenReady = false
                    spareId = nextVideo.id
                } else {
                    spareP.stop()
                    spareP.clearMediaItems()
                }
                if (pager.settledPage >= queue.lastIndex - 1 && queue.size > 1) queue.addAll(feedList(store, activity.smart, feed))
                try {
                    var advanced = false
                    while (true) {
                        val autoNext = store.get("autoNext", "false") == "true"
                        p.repeatMode = if (autoNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                        players.forEach { if (it !== p) it.playWhenReady = false }
                        if (p.duration > 0) {
                            position = (p.currentPosition.toFloat() / p.duration).coerceIn(0f, 1f)
                            if (current.duration == 0L) current.duration = p.duration
                        }
                        furthest = maxOf(furthest, position)
                        last = position
                        if (autoNext && !advanced && p.playbackState == Player.STATE_ENDED && pager.currentPage < queue.lastIndex) {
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
            LaunchedEffect(activity.inForeground, paused, more, collect, tagFor, tagSheet, searchOpen, pager.settledPage, player) {
                val shouldPlay = (activity.inForeground || store.get("background", "false") == "true") && !paused && more == null && collect == null && tagFor == null && tagSheet == null && !searchOpen
                // Only the front player may play. The spare is always held paused.
                players[1 - front].playWhenReady = false
                players[front].playWhenReady = shouldPlay
            }

            val motion = LocalGlass.current
            val tick = rememberHaptics()
            var lastPage by remember { mutableIntStateOf(-1) }
            LaunchedEffect(pager.settledPage) { if (lastPage >= 0 && lastPage != pager.settledPage) tick(false); lastPage = pager.settledPage }
            val fling = if (motion.bounce) PagerDefaults.flingBehavior(pager, snapAnimationSpec = spring(dampingRatio = .72f, stiffness = 320f)) else PagerDefaults.flingBehavior(pager)
            VerticalPager(pager, Modifier.fillMaxSize().then(if (motion.top) Modifier.layerBackdrop(topBackdrop) else Modifier), flingBehavior = fling, beyondViewportPageCount = 1) { page ->
                Box(Modifier.fillMaxSize().graphicsLayer {
                    if (motion.motionBlur) {
                        val away = kotlin.math.abs((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        val radius = away * 38f * motion.blurAmount
                        renderEffect = if (radius > .5f) BlurEffect(0f, radius, TileMode.Clamp) else null
                    }
                }) {
                    Clip(store, activity, queue[page], player, page == pager.settledPage, position, bottom, design,
                        onPause = { paused = !paused }, onMore = { more = queue[page] }, onTag = { feed = "t:$it" }, onTags = { tagSheet = queue[page] }, paused = paused, onSong = { songFor = queue[page] }, spare = spare, nextUp = page == pager.settledPage + 1 && spareId == queue[page].id)
                }
            }
            more?.let { v -> MoreSheet(store, v, player, { more = null }, { subTarget = v; subtitles.launch(arrayOf("*/*")) }, { collect = v }, { tagFor = v }) }
            collect?.let { v -> CollectionDialog(store, listOf(v.id)) { collect = null } }
            tagFor?.let { v -> TagDialog(store, v) { tagFor = null } }
            tagSheet?.let { v -> TagSheet(store, v, { activity.smart.resuggest(store) }) { tagSheet = null } }
            songFor?.let { v -> SongDialog(v, activity, store, player) { songFor = null } }
        }
        if (LocalGlass.current.top && design.feed == FeedStyle.Standard) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top + 56.dp).liquid(topBackdrop, androidx.compose.foundation.shape.RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 28.dp, bottomEnd = 28.dp), fill = .05f))
        FeedTop(design, feed, { feed = it }, store, add, top) { searchOpen = true }
        if (searchOpen) SearchSheet(store, activity, { feed = it; searchOpen = false }) { searchOpen = false }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreSheet(store: Store, v: Video, player: ExoPlayer, close: () -> Unit, addSubtitles: () -> Unit, collect: () -> Unit, tags: () -> Unit) {
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    GlassSheet(close) {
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
fun Clip(store: Store, activity: MainActivity, video: Video, player: ExoPlayer, active: Boolean, position: Float, bottom: Dp, design: Design, onPause: () -> Unit, onMore: () -> Unit, onTag: (String) -> Unit, onTags: () -> Unit, paused: Boolean = false, onSong: () -> Unit = {}, spare: Player? = null, nextUp: Boolean = false) {
    val scope = rememberCoroutineScope()
    val heart = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    val fill = store.get("fit", "Whole video") == "Fill screen"
    val still = store.get("reduceMotion", "false") == "true" ||
        android.provider.Settings.Global.getFloat(activity.contentResolver, "animator_duration_scale", 1f) == 0f
    fun like(value: Boolean) { video.liked = value; store.save() }
    fun buzz() { if (store.get("haptics", "true") == "true") haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    val smoothPos by animateFloatAsState(if (active) position else 0f, tween(if (still) 0 else 240, easing = LinearEasing), label = "wave")
    val glass = LocalGlass.current
    val vb = rememberLayerBackdrop()
    var firstFrame by remember(video.id) { mutableStateOf(false) }
    val bound: Player? = if (active) player else if (nextUp) spare else null
    DisposableEffect(bound, video.id) {
        val listener = object : Player.Listener { override fun onRenderedFirstFrame() { firstFrame = true } }
        bound?.addListener(listener)
        onDispose { bound?.removeListener(listener) }
    }
    LaunchedEffect(active, nextUp) { if (!active && !nextUp) firstFrame = false }
    LaunchedEffect(video.id, active) { if (active) { delay(700); firstFrame = true } }
    val cover by animateFloatAsState(if ((active || nextUp) && !firstFrame) 1f else 0f, tween(160), label = "cover")
    val captured = glass.seek || glass.actions || glass.motionBlur || glass.top
    val capture = if (glass.seek || glass.actions || glass.top) Modifier.layerBackdrop(vb) else Modifier
    var held by remember { mutableStateOf(false) }
    val g = design.glyphs()
    val ctx = LocalContext.current
    val retriever = remember(video.id) { lazy { MediaMetadataRetriever().apply { setDataSource(ctx, video.uri) } } }
    DisposableEffect(video.id) { onDispose { if (retriever.isInitialized()) runCatching { retriever.value.release() } } }
    val durMs = if (video.duration > 0) video.duration else player.duration.coerceAtLeast(0L)
    val frameAt: suspend (Float) -> ImageBitmap? = { f ->
        withContext(Dispatchers.IO) {
            runCatching {
                synchronized(retriever) {
                    retriever.value.getFrameAtTime((f * durMs * 1000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { b ->
                        Bitmap.createScaledBitmap(b, 180, (180f * b.height / b.width).toInt().coerceAtLeast(1), true).asImageBitmap()
                    }
                }
            }.getOrNull()
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (video.images.isNotEmpty()) SlidePost(video, active, paused, store.get("slideSeconds", "4").toIntOrNull() ?: 4, if (fill) ContentScale.Crop else ContentScale.Fit, Modifier.fillMaxSize().then(capture))
        else if (active || nextUp) AndroidView(
            factory = { c -> (if (captured) LayoutInflater.from(c).inflate(R.layout.player_texture, null) as PlayerView else PlayerView(c)).apply { useController = false; keepScreenOn = store.get("awake", "true") == "true" } },
            modifier = Modifier.fillMaxSize().then(capture),
            update = {
                it.player = if (active) player else spare
                it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                it.subtitleView?.setFractionalTextSize(0.0533f * store.get("subSize", "1").toFloat())
            },
            onRelease = { it.player = null })
        else Thumbnail(video, Modifier.fillMaxSize().then(capture), if (fill) ContentScale.Crop else ContentScale.Fit)
        if (cover > 0f && video.images.isEmpty()) Thumbnail(video, Modifier.fillMaxSize().graphicsLayer { alpha = cover }, if (fill) ContentScale.Crop else ContentScale.Fit)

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
                    if (o.x < size.width * .25f || o.x > size.width * .75f) { buzz(); held = true; player.setPlaybackSpeed(store.get("holdSpeed", "2").toFloat()) }
                    else if (store.get("holdMiddle", "Options") == "Options") { buzz(); onMore() }
                },
                onPress = { tryAwaitRelease(); held = false; player.setPlaybackSpeed(store.get("speed", "1").toFloat()) })
        })
        if (heart.value > 0f) GlyphIcon(g.liked, null, Modifier.align(Alignment.Center).size(120.dp).scale(heart.value), design.like)
        if (held) Surface(Modifier.align(Alignment.TopCenter).padding(top = 120.dp), shape = CircleShape, color = Color.Black.copy(alpha = .55f)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(store.get("holdSpeed", "2") + "×", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Filled.FastForward, null, Modifier.padding(start = 6.dp).size(20.dp), tint = Color.White)
            }
        }

        Column(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 48.dp + bottom), Arrangement.spacedBy(8.dp)) {
            val glassBack = if (glass.actions && design.feed == FeedStyle.Standard) vb else null
            Action(if (video.liked) g.liked else g.like, if (video.liked) "Unlike" else "Like", if (video.liked) design.like else Color.White, glassBack) { like(!video.liked); buzz() }
            Action(g.tag, "Tags", Color.White, glassBack) { onTags() }
            Action(g.share, "Share", Color.White, glassBack) { send(activity, video.uri, "video/*") }
            if (video.images.isNotEmpty()) Action(Glyph(Icons.Filled.MusicNote), "Song", Color.White, glassBack) { onSong() }
            Action(g.more, "More", Color.White, glassBack) { onMore() }
            if (design.feed == FeedStyle.Instagram) Box(Modifier.padding(top = 4.dp).size(32.dp).border(2.dp, Color.White, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp))) { Thumbnail(video, Modifier.fillMaxSize()) }
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = bottom)) {
            val shownTags = (video.tags + video.aiTags).take(4)
            if (shownTags.isNotEmpty()) Row(Modifier.padding(start = 16.dp, end = 80.dp, bottom = 4.dp), Arrangement.spacedBy(10.dp)) {
                shownTags.forEach { t -> Text("#$t", Modifier.clickable { onTag(t) }, color = Color.White.copy(alpha = if (t in video.tags) 1f else .65f), style = MaterialTheme.typography.labelLarge) }
            }
            Caption(design, video, active, position, player)
            val seekTo: (Float) -> Unit = { if (player.duration > 0) player.seekTo((it * player.duration).toLong()) }
            if (design.expressive) Box(Modifier.fillMaxWidth()) {
                LinearWavyProgressIndicator(progress = { smoothPos },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).align(Alignment.Center), color = Color.White, trackColor = Color.White.copy(alpha = .3f))
                Slider(if (active) position else 0f, seekTo, Modifier.padding(horizontal = 8.dp).height(32.dp).semantics { contentDescription = "Seek" },
                    colors = SliderDefaults.colors(thumbColor = Color.Transparent, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent))
            } else SeekBar(if (active) position else 0f, seekTo, design.seek, Modifier.padding(horizontal = 8.dp).semantics { contentDescription = "Seek" }, glide = !still,
                dots = design.dots, accent = design.like, glass = if (glass.seek && design.feed == FeedStyle.Standard) vb else null, durationMs = durMs, preview = if (glass.preview && active) frameAt else null)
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
        FeedStyle.Instagram -> Column(Modifier.padding(start = 16.dp, end = 80.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val ring = Brush.sweepGradient(listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF), Color(0xFF4F5BD5), Color(0xFFFEDA75)))
                Box(Modifier.size(40.dp).border(2.dp, ring, CircleShape).padding(3.dp).clip(CircleShape).background(Color.White.copy(alpha = .25f)), Alignment.Center) {
                    Text(video.source.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Text(video.source.lowercase(), Modifier.padding(start = 10.dp), color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            Text(buildAnnotatedString {
                append(title)
                (video.tags + video.aiTags).forEach { t -> append("  "); withStyle(SpanStyle(color = Color(0xFF6CB8FF))) { append("#$t") } }
            }, Modifier.padding(top = 8.dp), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text("♫  " + (if (video.music.isNotEmpty()) "Song from your folder" else "Original audio"), Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.bodySmall)
        }
        FeedStyle.Standard -> Row(Modifier.padding(start = 16.dp, end = 80.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(video.source, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(time, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun BoxScope.FeedTop(design: Design, feed: String, setFeed: (String) -> Unit, store: Store, add: () -> Unit, top: Dp, onSearch: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    fun tint(on: Boolean) = Color.White.copy(alpha = if (on) 1f else .55f)
    val options = listOf("" to "For you", "liked" to "Liked") + store.collections.keys.map { "c:$it" to it } + (if (feed.startsWith("t:")) listOf(feed to "#" + feed.drop(2)) else if (feed.startsWith("q:")) listOf(feed to "“" + feed.drop(2) + "”") else emptyList())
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
            IconButton(onSearch) { GlyphIcon(design.glyphs().search, "Search", tint = Color.White) }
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
                Text("More", Modifier.clickable { menu = true }.padding(vertical = 10.dp), color = tint(feed.startsWith("c:") || feed.startsWith("t:") || feed.startsWith("q:")), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                DropdownMenu(menu, { menu = false }) { options.drop(2).forEach { (k, name) -> DropdownMenuItem({ Text(name) }, { setFeed(k); menu = false }) } }
            }
        }
        FeedStyle.Standard -> Row(Modifier.align(Alignment.TopCenter).padding(top = top), verticalAlignment = Alignment.CenterVertically) {
            options.take(2).forEach { (k, name) -> TextButton({ setFeed(k) }) { Text(name, color = tint(feed == k)) } }
            if (options.size > 2) Box {
                TextButton({ menu = true }) { Text(options.find { it.first == feed && it.first.length > 1 && it.first != "liked" }?.second ?: "More", color = tint(feed.startsWith("c:") || feed.startsWith("t:") || feed.startsWith("q:"))) }
                DropdownMenu(menu, { menu = false }) { options.drop(2).forEach { (k, name) -> DropdownMenuItem({ Text(name) }, { setFeed(k); menu = false }) } }
            }
        }
    }
    if (design.feed != FeedStyle.Instagram) IconButton(onSearch, Modifier.align(Alignment.TopEnd).padding(top = top, end = 4.dp)) { GlyphIcon(design.glyphs().search, "Search", tint = Color.White) }
}
