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
import androidx.compose.ui.unit.dp
import java.io.File

/* Each design lays settings out differently */
@Composable
fun Section(d: Design, title: String, content: @Composable ColumnScope.() -> Unit) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    when (d.id) {
        "cupertino", "fluent", "expressive" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(title.uppercase(), Modifier.padding(start = 16.dp, bottom = 6.dp), color = dim, style = MaterialTheme.typography.labelSmall)
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) { Column(content = content) }
        }
        "swiss", "carbon" -> Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            HorizontalDivider(thickness = if (d.id == "swiss") 2.dp else 1.dp, color = MaterialTheme.colorScheme.onSurface)
            Text(if (d.id == "swiss") title.uppercase() else title, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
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
        else -> {
            Text(title, Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            Column(content = content)
        }
    }
}

@Composable
fun SettingsScreen(store: Store, activity: MainActivity, add: () -> Unit, backup: () -> Unit, restore: () -> Unit, openDesign: () -> Unit) {
    val design = designOf(store.get("design", "m3"))
    var photoVersion by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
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
    fun row(title: String, sub: String, icon: ImageVector? = null, onClick: () -> Unit) =
        ListItem({ Text(title) }, Modifier.clickable(onClick = onClick), colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = { Text(sub) }, leadingContent = icon?.let { { Icon(it, null) } })

    @Composable
    fun choice(title: String, key: String, options: List<String>, suffix: String = "", onChange: () -> Unit = {}) {
        val value = store.get(key, options.first())
        row(title, value + suffix) { store.set(key, options[(options.indexOf(value) + 1) % options.size]); onChange() }
    }

    @Composable
    fun toggle(title: String, key: String, default: Boolean = false, onChange: (Boolean) -> Unit = {}) {
        val on = store.get(key, default.toString()) == "true"
        ListItem({ Text(title) }, Modifier.clickable { store.set(key, (!on).toString()); onChange(!on) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            trailingContent = { Switch(on, { store.set(key, it.toString()); onChange(it) }) })
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Alignment.Center) {
                    if (photo != null) Image(photo, "Profile photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(Icons.Filled.Person, "Add photo")
                }
                OutlinedTextField(store.get("name", ""), { store.set("name", it.take(24)) }, Modifier.padding(start = 16.dp), label = { Text("Your name") }, singleLine = true)
            }
            Section(design, "Videos") {
                row("Add videos", "${store.videos.size} added, ${store.videos.count { it.liked }} liked", Icons.Filled.Add, add)
                row("Back up", "Save or share", Icons.Filled.Backup, backup)
                row("Restore", "Open a Reelsbox backup", Icons.Filled.Restore, restore)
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
}
