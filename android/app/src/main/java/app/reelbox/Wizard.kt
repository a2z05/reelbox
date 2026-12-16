package app.reelbox

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.File

@Composable
fun MethodRow(title: String, note: String, icon: ImageVector, onClick: () -> Unit) =
    ListItem({ Text(title) }, Modifier.clickable(onClick = onClick), supportingContent = { Text(note) }, leadingContent = { Icon(icon, null) })

/* Import methods, with the keep or copy choice right where you add videos */
@Composable
fun AddMethods(store: Store, close: () -> Unit, phone: () -> Unit, link: () -> Unit, files: () -> Unit) {
    val mode = store.get("importMode", "keep")
    ModalBottomSheet(close) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text("Add videos", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
            Text(
                if (mode == "copy") "Videos are copied into Movies/Reelsbox, so they stay even if the original is deleted."
                else "Videos stay where they are. Reelsbox only remembers their address, so nothing is copied.",
                Modifier.padding(16.dp, 4.dp, 16.dp, 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            MethodRow("Videos on this phone", "Pick from Camera, Movies and other folders", Icons.Filled.VideoLibrary, phone)
            MethodRow("Link a folder", "New videos in it are added automatically", Icons.Filled.Folder, link)
            MethodRow("Choose files", "Pick videos one by one from any app", Icons.Filled.Add, files)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterTag(mode == "keep", "Keep where they are") { store.set("importMode", "keep") }
                FilterTag(mode == "copy", "Copy into Reelsbox") { store.set("importMode", "copy") }
            }
        }
    }
}

private val STEPS = listOf(
    "Pick a look" to "Ten designs. Switch any time in Settings.",
    "Who are you?" to "Your name and photo never leave this phone.",
    "Add your videos" to "Choose how Reelsbox keeps them.",
    "How should it play?" to "Sensible defaults. Change anything later.",
)

@Composable
fun Wizard(store: Store, activity: MainActivity, phone: () -> Unit, link: () -> Unit, files: () -> Unit, finish: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    val last = STEPS.lastIndex
    var photoVersion by remember { mutableIntStateOf(0) }
    val dark = when (store.get("mode", "Dark")) { "Light" -> false; "System" -> isSystemInDarkTheme(); else -> true }
    val photoFile = File(activity.filesDir, "photo")
    val photo = remember(photoVersion) {
        runCatching { android.graphics.BitmapFactory.decodeFile(photoFile.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap() }.getOrNull()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runCatching {
            activity.contentResolver.openInputStream(uri)!!.use { input -> photoFile.outputStream().use { input.copyTo(it) } }
            photoVersion++
        }
    }
    /* name lives in local state so typing never writes the library file on every keystroke */
    var name by remember { mutableStateOf(store.get("name", "")) }
    fun commitName() { if (name != store.get("name", "")) store.set("name", name.take(24)) }
    /* back on the first step leaves setup too, so the wizard never traps anyone */
    BackHandler { commitName(); if (step > 0) step-- else finish() }

    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        /* header: title, step count, always-visible skip and progress */
        Column(Modifier.padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reelsbox", Modifier.weight(1f), color = scheme.primary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${step + 1} / ${STEPS.size}", Modifier.padding(end = 4.dp), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                TextButton({ commitName(); finish() }) { Text("Skip") }
            }
            Row(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(STEPS.size) { i ->
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(if (i <= step) scheme.primary else scheme.onSurface.copy(alpha = .15f)))
                }
            }
        }
        /* content: cross-fades per step, each step scrolls independently */
        Crossfade(step, Modifier.weight(1f), label = "wizard") { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text(STEPS[s].first, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(STEPS[s].second, Modifier.padding(top = 4.dp), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(20.dp))
                when (s) {
                    0 -> LookStep(store, dark)
                    1 -> YouStep(name, { name = it.take(24) }, photo, { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    2 -> ImportStep(store, phone, link, files, store.videos.size)
                    else -> PlayStep(store)
                }
            }
        }
        /* footer */
        Surface(color = scheme.background, tonalElevation = 0.dp) {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) TextButton({ commitName(); step-- }) { Text("Back") }
                else Text("Editable later in Settings", Modifier.padding(start = 12.dp), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.weight(1f))
                Cta(if (step == last) "Start watching" else "Next", { commitName(); if (step == last) finish() else step++ })
            }
        }
    }
}

@Composable
private fun LookStep(store: Store, dark: Boolean) {
    val current = store.get("design", "m3")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Dark", "Light", "System").forEach { m ->
            FilterTag(store.get("mode", "Dark") == m, m) { store.set("mode", m) }
        }
    }
    Spacer(Modifier.height(16.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        items(DESIGNS.size) { i ->
            val d = DESIGNS[i]
            val on = d.id == current
            val shape = RoundedCornerShape(18.dp)
            Column(Modifier.width(112.dp).clip(shape)
                .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
                .clickable { store.set("design", d.id) }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Preview(d, dark, 76.dp, 132.dp) }
                Spacer(Modifier.height(10.dp))
                Text(d.name, maxLines = 1, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                if (on) Text("Selected", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    DESIGNS.find { it.id == current }?.let { d ->
        Text(d.note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun YouStep(name: String, setName: (String) -> Unit, photo: androidx.compose.ui.graphics.ImageBitmap?, pickPhoto: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer).clickable { pickPhoto() }, Alignment.Center) {
            if (photo != null) Image(photo, "Profile photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(Icons.Filled.Person, "Add photo", Modifier.size(36.dp))
        }
        OutlinedTextField(name, setName, Modifier.weight(1f).padding(start = 16.dp), label = { Text("Your name") }, singleLine = true)
    }
    Spacer(Modifier.height(12.dp))
    Text("Tap the circle to add a photo. Both are only stored on this device.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ImportStep(store: Store, phone: () -> Unit, link: () -> Unit, files: () -> Unit, count: Int) {
    val mode = store.get("importMode", "keep")
    Card(shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(4.dp)) {
            MethodRow("Videos on this phone", "Pick from Camera, Movies and other folders", Icons.Filled.VideoLibrary, phone)
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            MethodRow("Link a folder", "New videos in it are added automatically", Icons.Filled.Folder, link)
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            MethodRow("Choose files", "Pick videos one by one from any app", Icons.Filled.Add, files)
        }
    }
    Spacer(Modifier.height(16.dp))
    Text("When you add videos", style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterTag(mode == "keep", "Keep where they are") { store.set("importMode", "keep") }
        FilterTag(mode == "copy", "Copy into Reelsbox") { store.set("importMode", "copy") }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        if (mode == "copy") "Reelsbox keeps its own copy in Movies/Reelsbox. Uses space, but survives the original being deleted."
        else "Nothing is copied. Reelsbox only remembers where each file is, so it is instant and uses no extra space.",
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(16.dp))
    Text("$count videos added so far. You can skip this and add them later.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun PlayStep(store: Store) {
    Card(shape = MaterialTheme.shapes.medium) {
        Column {
            listOf(
                "resume" to "Resume where you left off",
                "autoNext" to "Scroll to next when a video ends",
                "hideWatched" to "Hide watched videos",
                "autoLink" to "Add new videos from linked folders",
            ).forEachIndexed { i, (key, label) ->
                val on = store.get(key, if (key == "resume" || key == "autoLink") "true" else "false") == "true"
                ListItem({ Text(label) }, Modifier.clickable { store.set(key, (!on).toString()) }, trailingContent = { Switch(on, { store.set(key, it.toString()) }) })
                if (i < 3) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Text("AI tags and smart search are optional and can be turned on later in Settings.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}
