package app.reelbox

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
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
        "fluent" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(title, Modifier.padding(start = 4.dp, bottom = 8.dp), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) { Column(content = content) }
        }
        "carbon" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            HorizontalDivider(thickness = 1.dp, color = ink)
            Text(title, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
            Column(content = content)
        }
        "geist" -> Column(Modifier.padding(16.dp).border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)) {
            Text(title, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), style = MaterialTheme.typography.titleSmall)
            Column(content = content)
        }
        "noir" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(title.lowercase(), Modifier.padding(vertical = 8.dp), color = dim, style = MaterialTheme.typography.labelMedium)
            Column(content = content)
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
        else -> Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(title, Modifier.padding(start = 8.dp, top = 8.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(content = content)
            }
        }
    }
}

@Composable
fun SettingsScreen(store: Store, activity: MainActivity, add: () -> Unit, backup: () -> Unit, restore: () -> Unit, openDesign: () -> Unit) {
    val design = designOf(store.get("design", "m3"))
    var photoVersion by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var showFolders by remember { mutableStateOf(false) }
    var manageTags by remember { mutableStateOf(false) }
    var confirmModel by remember { mutableStateOf(false) }
    var budget by remember { mutableStateOf(false) }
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
    /* name is local state and commits on focus loss or leave, so typing does not rewrite the library file each key */
    var name by remember { mutableStateOf(store.get("name", "")) }
    val latestName by rememberUpdatedState(name)
    val focus = LocalFocusManager.current
    fun commitName() { if (latestName != store.get("name", "")) store.set("name", latestName.take(24)) }
    DisposableEffect(Unit) { onDispose { if (latestName != store.get("name", "")) store.set("name", latestName.take(24)) } }

    @Composable
    fun row(title: String, sub: String, icon: ImageVector? = null, onClick: () -> Unit) {
        Tile {
            ListItem({ Text(title) }, Modifier.clickable(onClick = onClick), colors = ListItemDefaults.colors(containerColor = Color.Transparent),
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
        val on = store.get(key, default.toString()) == "true"
        Tile {
            ListItem({ Text(title) }, Modifier.clickable { store.set(key, (!on).toString()); onChange(!on) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                trailingContent = { Switch(on, { store.set(key, it.toString()); onChange(it) }) })
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Alignment.Center) {
                    if (photo != null) Image(photo, "Profile photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(Icons.Filled.Person, "Add photo")
                    Box(Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), Alignment.Center) {
                        Icon(Icons.Filled.PhotoCamera, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                OutlinedTextField(name, { name = it.take(24) },
                    Modifier.weight(1f).padding(start = 16.dp).onFocusChanged { if (!it.isFocused) commitName() },
                    label = { Text("Your name") }, singleLine = true, shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commitName(); focus.clearFocus() }))
            }
            Section(design, "Videos") {
                row("Add videos", "${store.videos.size} added, ${store.videos.count { it.liked }} liked", Icons.Filled.Add, add)
                row("Back up", "Save or share", Icons.Filled.Backup, backup)
                row("Restore", "Open a Reelsbox backup", Icons.Filled.Restore, restore)
                row("Linked folders", "${store.folders.size} linked. Videos stay where they are.", Icons.Filled.Folder) { showFolders = true }
                toggle("Add new videos from linked folders automatically", "autoLink", true)
                row("When adding videos", if (store.get("importMode", "keep") == "copy") "Copy into Movies/Reelsbox" else "Keep where they are", Icons.Filled.ContentCopy) {
                    store.set("importMode", if (store.get("importMode", "keep") == "copy") "keep" else "copy")
                }
                row("Manage tags", "Rename, merge or delete", Icons.Filled.Edit) { manageTags = true }
                row("Setup wizard", "Optional. Pick a look, profile and import again", Icons.Filled.Tune) { store.set("setup", "show") }
            }
            Section(design, "Appearance") {
                row("Design", design.name, Icons.Filled.Palette, openDesign)
                if (design.id == "m3") choice("Color", "color", listOf("Material You", "Monochrome", "Blue", "Warm"))
                choice("Mode", "mode", listOf("Dark", "Light", "System"))
                choice("Video fit", "fit", listOf("Whole video", "Fill screen"))
                toggle("Reduce motion", "reduceMotion")
                choice("Text size", "textSize", listOf("Default", "Small", "Large", "Huge"))
                choice("Orientation", "orientation", listOf("Auto", "Portrait", "Landscape")) { activity.applyOrientation() }
            }
            Section(design, "Playback") {
                choice("Default speed", "speed", listOf("1", "1.25", "1.5", "2", "0.75", "0.5"), "×")
                toggle("Resume where you left off", "resume", true)
                toggle("Keep screen on", "awake", true)
                toggle("Keep playing in the background", "background") { activity.keepAlive(it) }
                toggle("Scroll to next when a video ends", "autoNext")
                choice("Subtitle size", "subSize", listOf("1", "1.5", "2", "0.75"), "×")
            }
            Section(design, "Gestures") {
                choice("Single tap", "tap", listOf("Pause", "Nothing"))
                choice("Double tap", "doubleTap", listOf("Like", "Seek by side"))
                choice("Seek step", "seekStep", listOf("10", "5", "15", "30"), " s")
                choice("Hold the screen edge", "holdSpeed", listOf("2", "3", "1.5"), "× speed")
                choice("Hold the middle", "holdMiddle", listOf("Options", "Nothing"))
                toggle("Vibrate on actions", "haptics", true)
            }
            Section(design, "Feed") {
                choice("Variety", "variety", listOf("1", "4", "0.2"), "  (0.2 favorites, 4 surprise)")
                toggle("Hide watched videos", "hideWatched")
                row("Data budget", "How much video fits in a set amount of data", Icons.Filled.DataUsage) { budget = true }
            }
            Section(design, "Privacy") {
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
            Section(design, "Smart features") {
                val smart = activity.smart
                if (!smart.installed) {
                    row("Download the AI model", if (smart.downloading) "Downloading ${(smart.progress * 100).toInt()}%" else smart.status.ifEmpty { "154 MB, one time. Everything runs on your phone." }, Icons.Filled.AutoAwesome) { smart.download() }
                } else {
                    row("Smart search and AI tags", if (smart.ready) "On. ${smart.analyzed} of ${store.videos.size} videos analyzed" else smart.status.ifEmpty { "Loading the model" }, Icons.Filled.AutoAwesome) { if (!smart.ready) smart.start(store) }
                    toggle("Analyze new videos automatically", "aiAuto", true)
                    row("Analyze now", "Runs while the app is open", Icons.Filled.Sync) { smart.indexAll(store) }
                    row("Delete the model", "Frees about 154 MB", Icons.Filled.Delete) { confirmModel = true }
                }
            }
            Section(design, "About") {
                row("Made by a2z (Vnerxy)", "github.com/a2z05", Icons.Filled.Code) { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/a2z05"))) }
                row("Check for update", "Also checked when the app opens", Icons.Filled.Sync) { update(activity, false, activity::say) }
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
    if (budget) BudgetDialog(store) { budget = false }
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

/* Planning a data budget: what fits, and what to trim so nothing overshoots */
@Composable
fun BudgetDialog(store: Store, close: () -> Unit) {
    val budgets = listOf(50.0, 100.0, 250.0, 500.0, 1000.0)
    val lengths = listOf(15, 30, 60, 180)
    var mb by remember { mutableDoubleStateOf(100.0) }
    var seconds by remember { mutableIntStateOf(60) }
    var quality by remember { mutableStateOf("1080p") }
    val plan = Budget.plan(mb, seconds, quality)
    val fitting = Budget.pickFitting(store.videos.map { it.size }, mb)
    val fittingBytes = fitting.sumOf { store.videos[it].size }
    AlertDialog(close, title = { Text("Data budget") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Budget", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(budgets.size) { i -> FilterTag(mb == budgets[i], Budget.fmt(budgets[i])) { mb = budgets[i] } }
                }
                Text("Length of each video", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(lengths.size) { i ->
                        val s = lengths[i]
                        FilterTag(seconds == s, if (s < 60) "${s}s" else "${s / 60}min") { seconds = s }
                    }
                }
                Text("Quality", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Budget.QUALITIES.size) { i ->
                        val q = Budget.QUALITIES[i].first
                        FilterTag(quality == q, q) { quality = q }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text(plan.note, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("${Budget.fmt(plan.usedMb)} of ${Budget.fmt(plan.budgetMb)} used",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text("In your library: ${fitting.size} of ${store.videos.size} videos fit, ${Budget.fmt(fittingBytes / 1e6)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(close) { Text("Done") } })
}
