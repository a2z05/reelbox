package app.reelbox

import android.content.Intent
import android.media.AudioManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import android.media.MediaMetadataRetriever
import android.view.KeyEvent
import com.kashif_e.backdrop.Backdrop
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
    override fun onStart() { super.onStart(); inForeground = true; autoAdd() }

    private var lastScan = 0L

    /* Deep scan: finds videos Android never indexed, such as old TikTok saves, by reading storage directly */
    class DeepFind(val files: List<java.io.File>)

    var deepFind by mutableStateOf<DeepFind?>(null)
    var deepBusy by mutableStateOf(false)

    private fun findVideoFiles(): List<java.io.File> {
        val root = android.os.Environment.getExternalStorageDirectory()
        val skipDirs = setOf("android/data", "android/obb", ".thumbnails", ".trash", ".trashed")
        val out = ArrayList<java.io.File>()
        fun walk(dir: java.io.File, depth: Int) {
            if (depth > 9 || out.size > 30000) return
            val list = dir.listFiles() ?: return
            for (f in list) {
                if (f.isDirectory) {
                    val rel = f.absolutePath.removePrefix(root.absolutePath + "/").lowercase()
                    if (rel in skipDirs || f.name.lowercase() in skipDirs) continue
                    walk(f, depth + 1)
                } else if (isVideoName(f.name) && f.length() > 100_000) out.add(f)
            }
        }
        walk(root, 0)
        return out
    }

    fun deepScan() {
        if (Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
            say("Allow all files access, then tap this again")
            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (deepBusy) return
        deepBusy = true
        say("Scanning storage")
        Thread {
            val found = findVideoFiles().filter { f -> store.videos.none { it.name == f.name && it.size == f.length() } }
            runOnUiThread {
                deepBusy = false
                if (found.isEmpty()) say("No new videos found") else deepFind = DeepFind(found)
            }
        }.start()
    }

    /* The files stay where they are. Each one is added to the library by its path. */
    fun importFiles(files: List<java.io.File>) {
        Thread {
            val added = files.mapNotNull { f ->
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(f.absolutePath)
                    val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val turn = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (turn == 90 || turn == 270) { val t = w; w = h; h = t }
                    Video(store.linkId("file:" + f.absolutePath), f.name, f.length(), f.lastModified(), guess(f.parent ?: "", f.name), dur, w, h, Uri.fromFile(f).toString())
                } catch (e: Exception) {
                    null
                } finally {
                    runCatching { r.release() }
                }
            }.filter { v -> store.videos.none { it.id == v.id } }
            runCatching { android.media.MediaScannerConnection.scanFile(this, files.map { it.absolutePath }.toTypedArray(), null, null) }
            runOnUiThread { if (added.isNotEmpty()) store.add(added); say("${added.size} videos added") }
        }.start()
    }

    /* Re-sync: new videos from linked folders, entries whose file is gone, the music folder and the AI */
    fun resync() {
        Thread {
            val fresh = store.newInFolders()
            val present = store.existingIds()
            val gone = if (present.isEmpty()) emptyList() else store.videos.filter { it.id > 0 && it.images.isEmpty() && it.id !in present }
            music.songs(true)
            runOnUiThread {
                if (fresh.isNotEmpty()) store.add(fresh)
                if (gone.isNotEmpty()) store.removeAll(gone.map { it.id }.toSet())
                if (smart.ready) smart.resuggest(store)
                say("Synced: ${fresh.size} new, ${gone.size} removed")
            }
        }.start()
    }

    /* Looks for new videos in linked folders every time the app opens, not only after a restart */
    fun autoAdd() {
        if (store.get("autoLink", "true") != "true" || store.folders.isEmpty()) return
        val now = System.currentTimeMillis()
        if (now - lastScan < 20_000) return
        lastScan = now
        Thread {
            val fresh = store.newInFolders()
            if (fresh.isNotEmpty()) runOnUiThread { store.add(fresh); say("${fresh.size} new videos added") }
        }.start()
    }
    override fun onStop() { inForeground = false; if (store.get("lock", "false") == "true") locked = true; super.onStop() }

    fun say(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    lateinit var store: Store
    lateinit var smart: Smart
    val budget by lazy { BudgetRunner(this, store) }
    var budgetOpen by mutableStateOf(false)

    /* A photo post: its photos stay together, in order, and it gets a song from your folder */
    fun buildPost(name: String, uris: List<android.net.Uri>): Video {
        val post = Video(store.linkId("post:" + uris.joinToString("|")), name, 0L, System.currentTimeMillis(), "Photos", 0L, 0, 0, uris.first().toString(), uris.map { it.toString() })
        post.music = music.pick(post.images).orEmpty()
        return post
    }

    val photoPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) Thread {
            uris.forEach { runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            val post = buildPost("Photos " + java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date()), uris)
            runOnUiThread { if (store.videos.none { it.id == post.id }) { store.add(listOf(post)); say("Photo post added") } }
        }.start()
    }

    val photoFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) Thread {
            runCatching { contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val posts = photoGroups(this, tree).map { buildPost(it.name, it.uris) }.filter { p -> store.videos.none { it.id == p.id } }
            runOnUiThread { if (posts.isNotEmpty()) store.add(posts); say("${posts.size} photo posts added") }
        }.start()
    }
    var updateUi by mutableStateOf<UpdateUi?>(null)
    val music by lazy { Music(this, store, smart) }
    val musicPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            store.set("musicFolder", uri.toString())
            Thread { val n = music.songs(true).size; runOnUiThread { say("$n songs found") } }.start()
        }
    }
    var volTick by mutableIntStateOf(0)
    var volume by mutableFloatStateOf(0f)

    /* With the glass volume panel on, the volume keys are ours and the system bar stays hidden */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (glassCfg(store).volume && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            val am = getSystemService(AudioManager::class.java)
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            volume = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            volTick++
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean =
        if (glassCfg(store).volume && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) true else super.onKeyUp(keyCode, event)
    var locked by mutableStateOf(false)
    private var asking = false

    fun applyOrientation() {
        requestedOrientation = when (store.get("orientation", "Auto")) {
            "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    fun keepDownloadAlive(on: Boolean) {
        val intent = Intent(this, DownloadAlive::class.java)
        if (on) startForegroundService(intent) else stopService(intent)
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

    var crashReport by mutableStateOf<String?>(null)

    override fun onPause() {
        super.onPause()
        if (::store.isInitialized) runCatching { store.saveNow() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { java.io.File(filesDir, "crash.txt").writeText(e.stackTraceToString().take(4000)) }
            previous?.uncaughtException(t, e)
        }
        enableEdgeToEdge()
        store = Store(applicationContext)
        // If the last run crashed, go back to the default look and turn the risky effects off, and say why
        val crashFile = java.io.File(filesDir, "crash.txt")
        if (crashFile.exists()) {
            crashReport = crashFile.readText()
            crashFile.delete()
            store.set("design", "m3"); store.set("glass", "false"); store.set("motionBlur", "false"); store.set("dualPlayer", "false")
            store.saveNow()
        }
        smart = Smart(applicationContext)
        if (store.get("secure", "false") == "true") window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
        handleShare(intent)
        applyOrientation()
        if (store.get("background", "false") == "true") keepAlive(true)
        if (store.get("lock", "false") == "true") locked = true
        setContent { Theme(store) { if (locked) LockScreen(inForeground) { authenticate() } else App(store, this) } }
        if (savedInstanceState == null) checkUpdate(this, true, ::say) { updateUi = UpdateUi(it) }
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
    val base = when {
        design.id == "m3" -> m3Scheme(store, dark, context)
        design.expressive && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> design.scheme(dark)
    }
    val cfg = glassCfg(store)
    val scheme = if (cfg.sheets) base.copy(surfaceContainerLow = base.surfaceContainerLow.copy(alpha = .72f), surfaceContainerHigh = base.surfaceContainerHigh.copy(alpha = .78f), surfaceContainerHighest = base.surfaceContainerHighest.copy(alpha = .8f)) else base
    val scale = when (store.get("textSize", "Default")) { "Small" -> .9f; "Large" -> 1.15f; "Huge" -> 1.3f; else -> 1f }
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * scale), LocalDesign provides design, LocalGlass provides cfg) {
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

class BackupOpts(val marks: Boolean, val prefs: Boolean, val tags: Boolean, val ai: Boolean)

data class Ctx(val tab: Int, val top: Dp, val bottom: Dp, val busy: Boolean, val design: Design)

@Composable
fun App(store: Store, activity: MainActivity) {
    var tab by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf<List<Pair<Video, String>>?>(null) }
    var partial by remember { mutableStateOf(false) }
    fun partialAccess(): Boolean = Build.VERSION.SDK_INT >= 34 &&
        activity.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED &&
        activity.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED &&
        !android.os.Environment.isExternalStorageManager()
    var backup by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf("") }
    var backPressed by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()

    fun openImport() = scope.launch {
        val list = withContext(Dispatchers.IO) { store.phoneVideos().filter { !store.has(it.first.name, it.first.size) } }
        if (list.isEmpty()) activity.say("No new videos found") else importing = list
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) { if (partialAccess()) partial = true else openImport() } else activity.say("Allow video access in Android settings")
    }
    val addFromPhone: () -> Unit = {
        if (mediaPermissions.any { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) { if (partialAccess()) partial = true else openImport() }
        else permission.launch(mediaPermissions)
    }
    fun work(label: String, block: suspend () -> Unit) = scope.launch {
        busy = label
        try { block() } catch (e: Exception) { activity.say("$label failed. Check storage and the file.") }
        busy = ""
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Restore") {
            val n = withContext(Dispatchers.IO) { store.restore(uri, activity.smart) }
            if (activity.smart.ready) activity.smart.resuggest(store)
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
        else { backPressed = System.currentTimeMillis(); activity.say("Press back again to exit") }
    }

    val design = designOf(store.get("design", "m3"))
    var picker by remember { mutableStateOf(false) }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val ctx = Ctx(
        tab, if (design.nav == Nav.Header) 0.dp else status + (if (design.nav == Nav.Tabs) 48.dp else 0.dp),
        if (glassCfg(store).nav) navInset + (if (design.nav == Nav.Bar || design.nav == Nav.IconBar || design.nav == Nav.TikTok) 56.dp else 88.dp) else when (design.nav) { Nav.Tabs, Nav.Header -> navInset; Nav.Floating, Nav.Toolbar -> navInset + 88.dp; Nav.Dock -> navInset + 84.dp; else -> 0.dp }, busy.isNotEmpty(), design)
    /* movable, so switching design keeps the feed, scroll position and library state */
    val body = remember {
        movableContentOf { c: Ctx ->
            Box(Modifier.fillMaxSize().then(if (c.design.dots && c.tab != 0) Modifier.dotGrid(MaterialTheme.colorScheme.onSurface.copy(alpha = .18f)) else Modifier)) {
                when (c.tab) {
                    0 -> Feed(store, activity, add, c.top, c.bottom, c.design)
                    1 -> Box(Modifier.padding(top = c.top)) { Library(store, add, c.design, c.bottom) { activity.budgetOpen = true } }
                    else -> Box(Modifier.padding(top = c.top)) {
                        SettingsScreen(store, activity, add, { backup = true }, { restore.launch(arrayOf("application/zip")) }, { picker = true }, c.bottom)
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
        if (wizard) Wizard(store, activity, addFromPhone, { linkFolder.launch(null) }, { chooseFiles.launch(arrayOf("video/*", "application/octet-stream")) }) { store.set("setup", "done"); wizard = false }
        else Shell(design, tab, { tab = it }, add) { body(ctx) }
    }
    if (methods) AddMethods({ methods = false }, { methods = false; addFromPhone() }, { methods = false; linkFolder.launch(null) }, { methods = false; chooseFiles.launch(arrayOf("video/*", "application/octet-stream")) }, { methods = false; activity.budgetOpen = true }, { methods = false; activity.photoPicker.launch(arrayOf("image/*")) }, { methods = false; activity.photoFolder.launch(null) }, { methods = false; activity.deepScan() })
    if (picker) DesignPicker(store) { picker = false }
    if (activity.budgetOpen) BudgetSheet(store, activity) { activity.budgetOpen = false }
    activity.crashReport?.let { r ->
        AlertDialog({ activity.crashReport = null }, title = { Text("Reelsbox closed unexpectedly") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("I switched back to the default look and turned the risky effects off, so the app can open. If you report this, include the text below.")
                    Text(r.take(900), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = { TextButton({ activity.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("crash", r)); activity.crashReport = null }) { Text("Copy") } },
            dismissButton = { TextButton({ activity.crashReport = null }) { Text("Close") } })
    }
    if (partial) AlertDialog({ partial = false }, title = { Text("Only some videos are visible") },
        text = { Text("Android is only letting Reelsbox see the videos you picked earlier. To see all of them, open settings, choose Photos and videos, then Allow all. Find old downloads also works without it.") },
        confirmButton = { TextButton({ partial = false; activity.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName))) }) { Text("Open settings") } },
        dismissButton = { TextButton({ partial = false; openImport() }) { Text("Continue anyway") } })
    activity.updateUi?.let { UpdateDialog(it, activity) { activity.updateUi = null } }
    activity.deepFind?.let { f ->
        val social = f.files.filter { guess(it.parent ?: "", it.name) in setOf("TikTok", "Instagram") }
        AlertDialog({ activity.deepFind = null }, title = { Text("Found ${f.files.size} videos") },
            text = { Text("TikTok and Instagram: ${social.size}\nOther: ${f.files.size - social.size}\nThey stay where they are. Nothing is copied.") },
            confirmButton = { TextButton({ activity.importFiles(social); activity.deepFind = null }) { Text("Add TikTok and Instagram") } },
            dismissButton = {
                Row {
                    TextButton({ activity.importFiles(f.files); activity.deepFind = null }) { Text("Add all") }
                    TextButton({ activity.deepFind = null }) { Text("Cancel") }
                }
            })
    }

    importing?.let { list ->
        ImportSheet(list, { importing = null }) { chosen ->
            importing = null
            work("Import") {
                withContext(Dispatchers.IO) {
                    chosen.forEach { v -> if (isTikTok(activity, v.uri)) v.source = "TikTok" }
                }
                store.add(chosen)
                activity.say("${chosen.size} videos added")
            }
        }
    }
    if (backup) BackupSheet(store, { backup = false }) { videos, o, share ->
        backup = false
        work("Backup") {
            val uri = withContext(Dispatchers.IO) { store.backup(videos, o.marks, o.prefs, o.tags, if (o.ai) activity.smart else null) }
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
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, video.id) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(thumbSource(video), Size(360, 480), null).asImageBitmap() }.getOrNull()
                ?: runCatching {
                    val r = MediaMetadataRetriever()
                    try { r.setDataSource(context, video.uri); r.getFrameAtTime(1_000_000)?.asImageBitmap() } finally { r.release() }
                }.getOrNull()
        }
    }
    image?.let { Image(it, video.name, modifier, contentScale = scale) } ?: Box(modifier.background(Color(0xFF151515)))
}

@Composable
fun Empty(title: String, text: String, add: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(text, Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (add != null) Cta("Add videos", add)
    }
}

@Composable
fun Action(glyph: Glyph, label: String, tint: Color = Color.White, backdrop: Backdrop? = null, onClick: () -> Unit) {
    val ring = LocalDesign.current.dots
    val plain = backdrop == null && !ring
    val look = when {
        backdrop != null -> Modifier.liquid(backdrop, CircleShape)
        ring -> Modifier.border(1.dp, Color.White.copy(alpha = .6f), CircleShape)
        else -> Modifier
    }
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val bounce = LocalGlass.current.bounce
    val press by animateFloatAsState(if (pressed && bounce) .82f else 1f, spring(dampingRatio = .42f, stiffness = 600f), label = "press")
    val pop by animateFloatAsState(if (tint != Color.White) 1.15f else 1f, spring(dampingRatio = .35f, stiffness = 450f), label = "pop")
    Box(Modifier.size(if (plain) 56.dp else 52.dp).graphicsLayer { scaleX = press; scaleY = press }.then(look).clip(CircleShape).clickable(interactionSource = src, indication = null, onClick = onClick), Alignment.Center) {
        GlyphIcon(glyph, label, Modifier.size(if (plain) 34.dp else 24.dp).graphicsLayer { scaleX = pop; scaleY = pop }, tint)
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
        Text(video.source, Modifier.align(Alignment.BottomStart).padding(6.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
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
    GlassSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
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
fun BackupSheet(store: Store, close: () -> Unit, start: (List<Video>, BackupOpts, Boolean) -> Unit) {
    val hasAi = (LocalContext.current as MainActivity).smart.analyzed > 0
    var tagsOn by remember { mutableStateOf(true) }
    var aiOn by remember { mutableStateOf(true) }
    var which by remember { mutableStateOf("All") }
    var marks by remember { mutableStateOf(true) }
    var prefs by remember { mutableStateOf(true) }
    val videos = when (which) { "All" -> store.videos.toList(); "Liked" -> store.videos.filter { it.liked }; else -> emptyList() }
    GlassSheet(close) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
            Text("Back up", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("All", "Liked", "No videos").forEach { FilterChip(which == it, { which = it }, { Text(it) }) } }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(marks, { marks = !marks }, { Text("Likes and history") }) }
                item { FilterChip(tagsOn, { tagsOn = !tagsOn }, { Text("Tags and AI feedback") }) }
                if (hasAi) item { FilterChip(aiOn, { aiOn = !aiOn }, { Text("AI analysis") }) }
                item { FilterChip(prefs, { prefs = !prefs }, { Text("Settings") }) }
            }
            Text("${videos.size} videos, ${videos.sumOf { it.size } / 1_000_000} MB")
            Button({ start(videos, BackupOpts(marks, prefs, tagsOn, aiOn && hasAi), false) }, Modifier.fillMaxWidth()) { Text("Save to phone") }
            FilledTonalButton({ start(videos, BackupOpts(marks, prefs, tagsOn, aiOn && hasAi), true) }, Modifier.fillMaxWidth()) { Text("Share with a friend") }
        }
    }
}

