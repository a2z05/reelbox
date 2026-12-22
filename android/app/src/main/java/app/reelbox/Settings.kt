package app.reelbox

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import java.io.File

@Composable
fun DottedDivider() {
    val c = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f)
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        drawLine(c, Offset(0f, 1f), Offset(size.width, 1f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 10.dp.toPx())))
    }
}

@Composable
fun Tile(content: @Composable () -> Unit) {
    if (LocalDesign.current.expressive) Surface(Modifier.padding(vertical = 1.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, content = content)
    else content()
}

/* Each design lays settings out differently */
@Composable
fun Section(d: Design, title: String, content: @Composable ColumnScope.() -> Unit) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    when (d.id) {
        "expressive" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(2.dp)) {
            Text(title, Modifier.padding(start = 8.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            content()
        }
        "cupertino" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(title.uppercase(), Modifier.padding(start = 16.dp, bottom = 6.dp), color = dim, style = MaterialTheme.typography.labelSmall)
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) { Column(content = content) }
        }
        "tiktok" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(title, Modifier.padding(bottom = 4.dp), color = dim, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            Column(content = content)
        }
        "instagram" -> Column(Modifier.padding(vertical = 8.dp)) {
            Text(title, Modifier.padding(16.dp, 8.dp, 16.dp, 4.dp), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Column(content = content)
        }
        "nothing" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            DottedDivider()
            Text(title.uppercase(), Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.titleLarge)
            Column(content = content)
        }
        else -> {
            Text(title, Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            Column(content = content)
        }
    }
}

@Composable
fun SettingsScreen(store: Store, activity: MainActivity, add: () -> Unit, backup: () -> Unit, restore: () -> Unit, openDesign: () -> Unit, bottom: Dp = 0.dp) {
    val design = designOf(store.get("design", "m3"))
    var photoVersion by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var showFolders by remember { mutableStateOf(false) }
    var manageTags by remember { mutableStateOf(false) }
    var confirmModel by remember { mutableStateOf(false) }
    val photoFile = File(activity.filesDir, "photo")
    val photo = remember(photoVersion) {
        runCatching { BitmapFactory.decodeFile(photoFile.path, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap() }.getOrNull()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runCatching {
            activity.contentResolver.openInputStream(uri)!!.use { input -> photoFile.outputStream().use { input.copyTo(it) } }
            photoVersion++
        }
    }

    @Composable
    fun row(title: String, sub: String, icon: ImageVector? = null, onClick: () -> Unit) {
        val tick = rememberHaptics()
        Tile {
            ListItem({ Text(title) }, Modifier.clickable { tick(false); onClick() }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = { Text(sub) }, leadingContent = icon?.let { { Icon(it, null) } })
        }
    }

    @Composable
    fun choice(title: String, key: String, options: List<String>, suffix: String = "", onChange: () -> Unit = {}) {
        val value = store.get(key, options.first())
        row(title, value + suffix) { store.set(key, options[(options.indexOf(value) + 1) % options.size]); onChange() }
    }

    @Composable
    fun toggle(title: String, key: String, default: Boolean = false, onChange: (Boolean) -> Unit = {}) {
        val tick = rememberHaptics()
        val on = store.get(key, default.toString()) == "true"
        Tile {
            ListItem({ Text(title) }, Modifier.clickable { tick(false); store.set(key, (!on).toString()); onChange(!on) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                trailingContent = { Switch(on, { tick(false); store.set(key, it.toString()); onChange(it) }) })
        }
    }

    @Composable
    fun slider(title: String, key: String, default: Int) {
        val v = (store.get(key, default.toString()).toIntOrNull() ?: default).coerceIn(0, 100)
        Tile {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row { Text(title, Modifier.weight(1f)); Text("$v%", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Slider(v / 100f, { store.set(key, (it * 100).roundToInt().toString()) })
            }
        }
    }

    var page by remember { mutableStateOf<String?>(null) }
    BackHandler(page != null) { page = null }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
        item {
            AnimatedContent(page, transitionSpec = { (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 8 }).togetherWith(fadeOut(tween(120))) }, label = "settingsPage") { shown ->
                Column(Modifier.fillMaxWidth()) {
            if (shown == null) Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Alignment.Center) {
                    if (photo != null) Image(photo, "Profile photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(Icons.Filled.Person, "Add photo")
                }
                OutlinedTextField(store.get("name", ""), { store.set("name", it.take(24)) }, Modifier.padding(start = 16.dp), label = { Text("Your name") }, singleLine = true)
            }
            if (shown == null) Section(design, "Settings") {
                row("Look", "Design, mode, text size", Icons.Filled.Palette) { page = "Look" }
                row("Motion and glass", "Bounce, blur, liquid glass", Icons.Filled.AutoAwesome) { page = "Motion and glass" }
                row("Import", "Add videos, music, data budget", Icons.Filled.Download) { page = "Import" }
                row("Playback", "Speed, resume, subtitles", Icons.Filled.PlayArrow) { page = "Playback" }
                row("Gestures", "Taps, holds and swipes", Icons.Filled.TouchApp) { page = "Gestures" }
                row("Feed", "What shows up and in what order", Icons.Filled.DynamicFeed) { page = "Feed" }
                row("Smart features", "AI tags and search", Icons.Filled.Tune) { page = "Smart features" }
                row("Privacy", "Lock and screen privacy", Icons.Filled.Lock) { page = "Privacy" }
                row("About", "Version and updates", Icons.Filled.Info) { page = "About" }
            }
            shown?.let { p ->
                Row(Modifier.fillMaxWidth().clickable { page = null }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    Text(p, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge)
                }
            }
            if (shown == "Import") Section(design, "Download") {
                row("Download on a data budget", "Instagram and TikTok videos and photo posts", Icons.Filled.CloudDownload) { activity.budgetOpen = true }
                row("Re-sync library", "Find new videos, drop missing ones, refresh music", Icons.Filled.Sync) { activity.resync() }
                row("Find old downloads", "Scan storage for TikTok and Instagram videos Android never listed", Icons.Filled.Search) { activity.deepScan() }
            }
            if (shown == "Look") Section(design, "Look") {
                val pickerDark = when (store.get("mode", "Dark")) { "Light" -> false; "System" -> isSystemInDarkTheme(); else -> true }
                Tile {
                    Column {
                        DESIGNS.forEach { d ->
                            Row(Modifier.fillMaxWidth().clickable { store.set("design", d.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Preview(d, pickerDark)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(d.name, style = MaterialTheme.typography.titleMedium)
                                    Text(d.note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                }
                                RadioButton(design.id == d.id, { store.set("design", d.id) })
                            }
                        }
                    }
                }
                if (design.id == "m3") choice("Color", "color", listOf("Material You", "Monochrome", "Blue", "Warm"))
                choice("Mode", "mode", listOf("Dark", "Light", "System"))
                choice("Video fit", "fit", listOf("Whole video", "Fill screen"))
                toggle("Reduce motion", "reduceMotion")
                choice("Text size", "textSize", listOf("Default", "Small", "Large", "Huge"))
                choice("Orientation", "orientation", listOf("Auto", "Portrait", "Landscape")) { activity.applyOrientation() }
            }
            if (shown == "Motion and glass") Section(design, "Motion and glass") {
                toggle("Bouncy scrolling and taps", "bounce", true)
                toggle("Smoother video switching", "dualPlayer", true)
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    toggle("Motion blur while scrolling", "motionBlur", true)
                    if (store.get("motionBlur", "true") == "true") slider("Blur amount", "motionBlurAmount", 50)
                    toggle("Liquid glass", "glass")
                    if (store.get("glass", "false") == "true") {
                        toggle("Navigation bar", "glassNav", true)
                        toggle("Seek bar", "glassSeek", true)
                        toggle("Feed buttons", "glassActions", true)
                        toggle("Volume panel", "glassVol", true)
                        toggle("Feed top bar", "glassTop", true)
                        toggle("Sheets and dialogs", "glassSheets", true)
                        slider("Glass clarity", "glassClarity", 40)
                    }
                }
                toggle("Seek preview", "seekPreview", true)
            }
            if (shown == "Import") Section(design, "Music for photo posts") {
                var songs by remember { mutableIntStateOf(-1) }
                val folder = store.get("musicFolder", "")
                LaunchedEffect(folder) { songs = if (folder.isEmpty()) 0 else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { activity.music.songs(true).size } }
                row("Music folder", if (folder.isEmpty()) "Not chosen. Photo posts play without a song." else if (songs < 0) "Reading the folder" else "$songs songs", Icons.Filled.MusicNote) { activity.musicPicker.launch(null) }
                toggle("Match songs to photos with AI", "musicAi", true)
                choice("Seconds per slide", "slideSeconds", listOf("2", "3", "4", "6", "8"), " s")
            }
            if (shown == "Playback") Section(design, "Playback") {
                choice("Default speed", "speed", listOf("1", "1.25", "1.5", "2", "0.75", "0.5"), "×")
                toggle("Resume where you left off", "resume", false)
                toggle("Keep screen on", "awake", true)
                toggle("Keep playing in the background", "background") { activity.keepAlive(it) }
                toggle("Scroll to next when a video ends", "autoNext")
                choice("Subtitle size", "subSize", listOf("1", "1.5", "2", "0.75"), "×")
            }
            if (shown == "Gestures") Section(design, "Gestures") {
                choice("Single tap", "tap", listOf("Pause", "Nothing"))
                choice("Double tap", "doubleTap", listOf("Like", "Seek by side"))
                choice("Seek step", "seekStep", listOf("10", "5", "15", "30"), " s")
                choice("Hold the screen edge", "holdSpeed", listOf("2", "3", "1.5"), "× speed")
                choice("Hold the middle", "holdMiddle", listOf("Options", "Nothing"))
                toggle("Vibrate on actions", "haptics", true)
            }
            if (shown == "Feed") Section(design, "Feed") {
                choice("Variety", "variety", listOf("1", "4", "0.2"), "  (0.2 favorites, 4 surprise)")
                toggle("Hide watched videos", "hideWatched")
            }
            if (shown == "Import") Section(design, "Add and manage videos") {
                row("Add videos", "${store.videos.size} added, ${store.videos.count { it.liked }} liked", Icons.Filled.Add, add)
                row("Back up", "Save or share", Icons.Filled.Backup, backup)
                row("Restore", "Open a Reelsbox backup", Icons.Filled.Restore, restore)
                row("Linked folders", "${store.folders.size} linked. Videos stay where they are.", Icons.Filled.Folder) { showFolders = true }
                toggle("Add new videos from linked folders automatically", "autoLink", true)
                row("Manage tags", "Rename, merge or delete", Icons.Filled.Edit) { manageTags = true }
                row("Run setup again", "Look, profile and import", Icons.Filled.Tune) { store.set("setup", "show") }
            }
            if (shown == "Smart features") Section(design, "Smart features") {
                val smart = activity.smart
                toggle("Learn my taste for the feed", "aiTasteOn", true)
                if (!smart.installed) {
                    row("Download the AI model", if (smart.downloading) "Downloading ${(smart.progress * 100).toInt()}%" else smart.status.ifEmpty { "154 MB, one time. Everything runs on your phone." }, Icons.Filled.AutoAwesome) { smart.download() }
                } else {
                    row("Smart search and AI tags", if (smart.ready) "On. ${smart.analyzed} of ${store.videos.size} videos analyzed" else smart.status.ifEmpty { "Loading the model" }, Icons.Filled.AutoAwesome) { if (!smart.ready) smart.start(store) }
                    toggle("Analyze new videos automatically", "aiAuto", true)
                    row("Analyze now", "Runs while the app is open", Icons.Filled.Sync) { smart.indexAll(store) }
                    row("Delete the model", "Frees about 154 MB", Icons.Filled.Delete) { confirmModel = true }
                }
            }
            if (shown == "Privacy") Section(design, "Privacy") {
                toggle("Lock with fingerprint or screen lock", "lock") { on ->
                    if (on && !activity.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure) {
                        store.set("lock", "false"); activity.say("Set a screen lock in Android settings first")
                    }
                }
                toggle("Hide in recent apps", "secure") { on ->
                    if (on) activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                    else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                row("Clear watch history", "Keeps likes and collections", Icons.Filled.Delete) { confirmClear = true }
            }
            if (shown == "About") Section(design, "About") {
                row("Made by a2z (Vnerxy)", "github.com/a2z05", Icons.Filled.Code) { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/a2z05"))) }
                row("Check for update", "Asks before it downloads anything", Icons.Filled.Sync) { checkUpdate(activity, false, activity::say) { activity.updateUi = UpdateUi(it) } }
            }
                }
            }
        }
    }
    if (confirmClear) AlertDialog({ confirmClear = false }, title = { Text("Clear watch history?") }, text = { Text("Likes and collections stay.") },
        confirmButton = {
            TextButton({
                store.videos.forEach { it.views = 0; it.score = 0.0; it.seen = 0; it.lastPos = 0f }
                store.save(); store.revision++; confirmClear = false
            }) { Text("Clear") }
        }, dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } })
    if (confirmModel) AlertDialog({ confirmModel = false }, title = { Text("Delete the AI model?") }, text = { Text("Your tags stay. AI tags and smart search stop until you download it again.") },
        confirmButton = { TextButton({ activity.smart.delete(); confirmModel = false }) { Text("Delete") } },
        dismissButton = { TextButton({ confirmModel = false }) { Text("Cancel") } })
    if (manageTags) ManageTagsDialog(store) { manageTags = false }
    if (showFolders) AlertDialog({ showFolders = false }, title = { Text("Linked folders") },
        text = {
            Column {
                if (store.folders.isEmpty()) Text("No folders linked yet. Linked videos stay where they are.")
                store.folders.toList().forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Uri.decode(f).substringAfterLast(':').ifEmpty { f }, Modifier.weight(1f))
                        TextButton({ store.folders.remove(f); store.removeAll(store.videos.filter { it.link.startsWith(f) }.map { it.id }.toSet()) }) { Text("Unlink") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                showFolders = false
                Thread { val fresh = store.newInFolders(); activity.runOnUiThread { store.add(fresh); activity.say("${fresh.size} new videos") } }.start()
            }) { Text("Scan now") }
        },
        dismissButton = { TextButton({ showFolders = false }) { Text("Close") } })
}
