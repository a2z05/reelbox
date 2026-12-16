package app.reelbox

import android.content.Intent
import android.media.MediaMetadataRetriever
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Size
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import android.content.pm.ActivityInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*
import java.io.File
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    var inForeground by mutableStateOf(true)
    override fun onStart() { super.onStart(); inForeground = true }
    override fun onStop() { inForeground = false; if (store.get("lock", "false") == "true") locked = true; super.onStop() }

    fun say(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    lateinit var store: Store
    lateinit var smart: Smart
    var locked by mutableStateOf(false)
    private var asking = false

    fun applyOrientation() {
        requestedOrientation = when (store.get("orientation", "Auto")) {
            "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    fun keepAlive(on: Boolean) {
        val intent = Intent(this, KeepAlive::class.java)
        if (on) startForegroundService(intent) else stopService(intent)
    }

    fun authenticate() {
        if (asking) return
        asking = true
        val builder = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle("Reelsbox")
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(
                android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION") builder.setDeviceCredentialAllowed(true)
        }
        builder.build().authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) { asking = false; locked = false }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) { asking = false }
        })
    }

    override fun onDestroy() { stopService(Intent(this, KeepAlive::class.java)); super.onDestroy() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = Store(applicationContext)
        smart = Smart(applicationContext)
        if (store.get("secure", "false") == "true") window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
        handleShare(intent)
        applyOrientation()
        if (store.get("background", "false") == "true") keepAlive(true)
        if (store.get("lock", "false") == "true") locked = true
        setContent { Theme(store) { if (locked) LockScreen(inForeground) { authenticate() } else App(store, this) } }
        if (savedInstanceState == null) update(this, true, ::say)
        if (store.get("autoLink", "true") == "true" && store.folders.isNotEmpty()) Thread {
            val fresh = store.newInFolders()
            if (fresh.isNotEmpty()) runOnUiThread { store.add(fresh); say("${fresh.size} new videos added") }
        }.start()
        if (smart.installed) smart.start(store)
    }

    @Suppress("DEPRECATION")
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, 1) == PackageInstaller.STATUS_PENDING_USER_ACTION)
            intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { startActivity(it) }
        handleShare(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleShare(intent: Intent?) {
        val shared = intent ?: return
        val uris: List<Uri> = when (shared.action) {
            Intent.ACTION_SEND -> listOfNotNull(shared.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> shared.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) ?: emptyList()
            else -> return
        }
        shared.action = null
        say("Adding ${uris.size} videos")
        Thread { val n = store.importShared(uris); runOnUiThread { say("$n added") } }.start()
    }
}

@Composable
fun Theme(store: Store, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = when (store.get("mode", "Dark")) { "Light" -> false; "System" -> isSystemInDarkTheme(); else -> true }
    val design = designOf(store.get("design", "m3"))
    val scheme = when {
        design.id == "m3" -> m3Scheme(store, dark, context)
        design.expressive && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> design.scheme(dark)
    }
    val scale = when (store.get("textSize", "Default")) { "Small" -> .9f; "Large" -> 1.15f; "Huge" -> 1.3f; else -> 1f }
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * scale), LocalDesign provides design) {
        if (design.expressive) MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), shapes = design.shapes, typography = design.typography, content = content)
        else MaterialTheme(colorScheme = scheme, shapes = design.shapes, typography = design.typography, content = content)
    }
}

fun m3Scheme(store: Store, dark: Boolean, context: android.content.Context): ColorScheme {
    val name = store.get("color", "Material You")
    val accent = when (name) { "Blue" -> Color(0xFF8AB4F8); "Warm" -> Color(0xFFFFB77C); else -> Color(0xFFE2E2E2) }
    return when {
        name == "Material You" && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = accent, onPrimary = Color.Black, secondaryContainer = accent.copy(alpha = .25f), onSecondaryContainer = Color.White,
            background = Color.Black, surface = Color.Black, surfaceContainer = Color(0xFF141414), surfaceContainerLow = Color(0xFF101010))
        else -> {
            val strong = when (name) { "Blue" -> Color(0xFF1A5FB4); "Warm" -> Color(0xFF8B4F1D); else -> Color(0xFF222222) }
            lightColorScheme(primary = strong, secondaryContainer = strong.copy(alpha = .15f), onSecondaryContainer = Color.Black)
        }
    }
}

data class Ctx(val tab: Int, val top: Dp, val bottom: Dp, val busy: Boolean, val design: Design)

@Composable
fun App(store: Store, activity: MainActivity) {
    var tab by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf<List<Pair<Video, String>>?>(null) }
    var backup by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf("") }
    var backPressed by remember { mutableLongStateOf(0L) }
    var splash by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    fun openImport() = scope.launch {
        val list = withContext(Dispatchers.IO) { store.phoneVideos().filter { !store.has(it.first.name, it.first.size) } }
        if (list.isEmpty()) activity.say("No new videos found") else importing = list
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) openImport() else activity.say("Allow video access in Android settings")
    }
    val addFromPhone: () -> Unit = {
        if (mediaPermissions.any { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) openImport()
        else permission.launch(mediaPermissions)
    }
    fun work(label: String, block: suspend () -> Unit) = scope.launch {
        busy = label
        try { block() } catch (e: Exception) { activity.say("$label failed. Check storage and the file.") }
        busy = ""
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Restore") {
            val n = withContext(Dispatchers.IO) { store.restore(uri) }
            activity.say("$n videos restored")
        }
    }

    var methods by remember { mutableStateOf(false) }
    val linkFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { activity.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            if (uri.toString() !in store.folders) { store.folders.add(uri.toString()); store.save() }
            work("Scan") {
                val found = withContext(Dispatchers.IO) { store.scanTree(uri).filter { !store.has(it.name, it.size) } }
                if (found.isEmpty()) activity.say("No new videos in that folder")
                else importing = found.map { it to Uri.decode(it.link).substringBeforeLast('/') }
            }
        }
    }
    val chooseFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) work("Scan") {
            val found = withContext(Dispatchers.IO) {
                uris.mapNotNull { u ->
                    runCatching { activity.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    store.describe(u)
                }.filter { !store.has(it.name, it.size) }
            }
            if (found.isEmpty()) activity.say("Those are already added") else importing = found.map { it to "Files" }
        }
    }
    val add: () -> Unit = { methods = true }
    var wizard by remember { mutableStateOf(store.get("setup", "") == "" && store.videos.isEmpty() && store.settings.isEmpty()) }
    LaunchedEffect(store.get("setup", "")) { if (store.get("setup", "") == "show") wizard = true }
    LaunchedEffect(store.revision) { if (activity.smart.ready && store.get("aiAuto", "true") == "true") activity.smart.indexAll(store) }

    BackHandler {
        if (tab != 0) tab = 0
        else if (System.currentTimeMillis() - backPressed < 2000) activity.finish()
        else { backPressed = System.currentTimeMillis(); activity.say("Press back again to leave Reelsbox") }
    }

    val design = designOf(store.get("design", "m3"))
    var picker by remember { mutableStateOf(false) }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val ctx = Ctx(
        tab, if (design.nav == Nav.Header) 0.dp else status + (if (design.nav == Nav.Tabs) 48.dp else 0.dp),
        when (design.nav) { Nav.Tabs, Nav.Header -> navInset; Nav.Floating, Nav.Toolbar -> navInset + 88.dp; Nav.Dock -> navInset + 84.dp; else -> 0.dp }, busy.isNotEmpty(), design)
    /* movable, so switching design keeps the feed, scroll position and library state */
    val body = remember {
        movableContentOf { c: Ctx ->
            Box(Modifier.fillMaxSize().then(if (c.design.dots && c.tab != 0) Modifier.dotGrid(MaterialTheme.colorScheme.onSurface.copy(alpha = .18f)) else Modifier)) {
                when (c.tab) {
                    0 -> Feed(store, activity, add, c.top, c.bottom, c.design)
                    1 -> Box(Modifier.padding(top = c.top, bottom = c.bottom)) { Library(store, add, c.design) }
                    else -> Box(Modifier.padding(top = c.top, bottom = c.bottom)) {
                        SettingsScreen(store, activity, add, { backup = true }, { restore.launch(arrayOf("application/zip")) }, { picker = true })
                    }
                }
                if (c.busy) {
                    if (c.design.expressive) LoadingIndicator(Modifier.align(Alignment.TopCenter).padding(top = c.top))
                    else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = c.top))
                }
            }
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            if (wizard) Wizard(store, activity, addFromPhone, { linkFolder.launch(null) }, { chooseFiles.launch(arrayOf("video/*")) }) { store.set("setup", "done"); wizard = false }
            else Shell(design, tab, { tab = it }, add) { body(ctx) }
            if (splash) SplashOverlay(store) { splash = false }
        }
    }
    if (methods) AddMethods(store, { methods = false }, { methods = false; addFromPhone() }, { methods = false; linkFolder.launch(null) }, { methods = false; chooseFiles.launch(arrayOf("video/*")) })
    if (picker) DesignPicker(store) { picker = false }

    importing?.let { list ->
        ImportSheet(list, { importing = null }) { chosen ->
            importing = null
            work("Import") {
                withContext(Dispatchers.IO) {
                    chosen.forEach { v -> if (isTikTok(activity, v.uri)) v.source = "TikTok" }
                }
                if (store.get("importMode", "keep") == "copy") {
                    val copies = withContext(Dispatchers.IO) { store.copyIn(chosen) }
                    store.add(copies)
                    activity.say(if (copies.size == chosen.size) "${copies.size} videos copied into Movies/Reelsbox" else "${copies.size} of ${chosen.size} copied")
                } else {
                    store.add(chosen)
                    activity.say("${chosen.size} videos added")
                }
            }
        }
    }
    if (backup) BackupSheet(store, { backup = false }) { videos, marks, prefs, share ->
        backup = false
        work("Backup") {
            val uri = withContext(Dispatchers.IO) { store.backup(videos, marks, prefs) }
            if (share) send(activity, uri, "application/zip") else activity.say("Saved in Download/Reelsbox")
        }
    }
}

fun send(activity: MainActivity, uri: Uri, type: String) {
    val intent = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    activity.startActivity(Intent.createChooser(intent, "Share"))
}

/* TikTok writes a video id tag near the start or end of its files */
fun isTikTok(activity: MainActivity, uri: Uri): Boolean = runCatching {
    activity.contentResolver.openFileDescriptor(uri, "r")!!.use { fd ->
        java.io.FileInputStream(fd.fileDescriptor).use { input ->
            val channel = input.channel
            val n = minOf(524288L, channel.size()).toInt()
            listOf(0L, maxOf(0L, channel.size() - n)).any { at ->
                val buffer = java.nio.ByteBuffer.allocate(n)
                channel.read(buffer, at)
                val text = String(buffer.array(), Charsets.ISO_8859_1)
                "vid:v" in text || "aigc_info" in text
            }
        }
    }
}.getOrDefault(false)

@Composable
fun LockScreen(visible: Boolean, ask: () -> Unit) {
    LaunchedEffect(visible) { if (visible) ask() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(Icons.Filled.Lock, null, Modifier.size(48.dp))
        Text("Reelsbox is locked", Modifier.padding(16.dp))
        Button(ask) { Text("Unlock") }
    }
}

@Composable
fun Thumbnail(video: Video, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val state by produceState<Pair<androidx.compose.ui.graphics.ImageBitmap?, Boolean>>(null to false, video.id) {
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(video.uri, Size(360, 480), null).asImageBitmap() }.getOrNull()
                ?: runCatching {
                    val r = MediaMetadataRetriever()
                    try { r.setDataSource(context, video.uri); r.getFrameAtTime(1_000_000)?.asImageBitmap() } finally { r.release() }
                }.getOrNull()
        }
        value = bitmap to true
    }
    val image = state.first
    when {
        image != null -> Image(image, video.name, modifier, contentScale = scale)
        !state.second -> Skeleton(modifier)
        else -> Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.VideoLibrary, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Empty(title: String, text: String, add: (() -> Unit)?, onDark: Boolean = false) {
    val ink = if (onDark) Color.White else MaterialTheme.colorScheme.onSurface
    val dim = if (onDark) Color.White.copy(alpha = .78f) else MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = ink, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(vertical = 12.dp), color = dim, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        if (add != null) Cta("Add videos", add)
    }
}

@Composable
fun Action(icon: ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(56.dp)) { Icon(icon, label, Modifier.size(34.dp), tint = tint) }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun VideoCell(video: Video, selected: Boolean, onLong: () -> Unit = {}, onClick: () -> Unit) {
    Box(Modifier.aspectRatio(.75f).clip(RoundedCornerShape(12.dp)).combinedClickable(onLongClick = onLong, onClick = onClick)) {
        Thumbnail(video, Modifier.fillMaxSize())
        Text(video.source, Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = .62f)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        if (selected) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .5f)), Alignment.Center) { Icon(Icons.Filled.CheckCircle, "Selected", tint = Color.White) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSheet(list: List<Pair<Video, String>>, close: () -> Unit, add: (List<Video>) -> Unit) {
    var chosen by remember { mutableStateOf(setOf<Long>()) }
    val videos = list.map { it.first }
    val groups = listOf("All" to videos) + videos.groupBy { it.source }.toList() +
        list.groupBy { it.second.trimEnd('/').substringAfterLast('/') }.map { (folder, l) -> "Folder: $folder" to l.map { it.first } }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(.92f).padding(horizontal = 16.dp)) {
            Text("What do you want to add?", style = MaterialTheme.typography.titleLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups.size) { i ->
                    val (label, group) = groups[i]
                    val all = group.all { it.id in chosen }
                    FilterChip(all, { val ids = group.map { it.id }.toSet(); chosen = if (all) chosen - ids else chosen + ids }, { Text("$label (${group.size})") })
                }
            }
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(videos, key = { it.id }) { v -> VideoCell(v, v.id in chosen) { chosen = if (v.id in chosen) chosen - v.id else chosen + v.id } }
            }
            Button({ add(videos.filter { it.id in chosen }) }, Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = chosen.isNotEmpty()) {
                Text(if (chosen.isEmpty()) "Select videos" else "Add ${chosen.size} videos")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupSheet(store: Store, close: () -> Unit, start: (List<Video>, Boolean, Boolean, Boolean) -> Unit) {
    var which by remember { mutableStateOf("All") }
    var marks by remember { mutableStateOf(true) }
    var prefs by remember { mutableStateOf(true) }
    val videos = when (which) { "All" -> store.videos.toList(); "Liked" -> store.videos.filter { it.liked }; else -> emptyList() }
    ModalBottomSheet(close) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
            Text("Back up", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("All", "Liked", "No videos").forEach { FilterChip(which == it, { which = it }, { Text(it) }) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(marks, { marks = !marks }, { Text("Likes and history") })
                FilterChip(prefs, { prefs = !prefs }, { Text("Settings") })
            }
            Text("${videos.size} videos, ${videos.sumOf { it.size } / 1_000_000} MB")
            Button({ start(videos, marks, prefs, false) }, Modifier.fillMaxWidth()) { Text("Save to phone") }
            FilledTonalButton({ start(videos, marks, prefs, true) }, Modifier.fillMaxWidth()) { Text("Share with a friend") }
        }
    }
}

