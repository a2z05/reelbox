package app.reelbox

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import java.io.File

@Composable
fun MethodRow(title: String, note: String, icon: ImageVector, onClick: () -> Unit) =
    ListItem({ Text(title) }, Modifier.clickable(onClick = onClick), supportingContent = { Text(note) }, leadingContent = { Icon(icon, null) })

/* Every method here keeps the files where they are */
@Composable
fun AddMethods(close: () -> Unit, phone: () -> Unit, link: () -> Unit, files: () -> Unit, budget: () -> Unit, photos: () -> Unit, photoFolder: () -> Unit, deep: () -> Unit) {
    GlassSheet(close) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text("Add videos", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
            Text("Videos stay where they are. Reelsbox only remembers their address, so nothing is copied.", Modifier.padding(16.dp, 4.dp, 16.dp, 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            MethodRow("Videos on this phone", "Pick from Camera, Movies and other folders", Icons.Filled.VideoLibrary, phone)
            MethodRow("Link a folder", "New videos in it are added automatically", Icons.Filled.Folder, link)
            MethodRow("Choose files", "Pick videos one by one from any app", Icons.Filled.Add, files)
            MethodRow("Download on a data budget", "Instagram reels, saved posts or a hashtag, inside a limit you set", Icons.Filled.CloudDownload, budget)
            MethodRow("Photo post from photos", "Pick photos and they become one slide post with a song", Icons.Filled.PhotoLibrary, photos)
            MethodRow("Photo folders as posts", "Each folder, or photos named post_1, post_2, becomes a slide post", Icons.Filled.Folder, photoFolder)
            MethodRow("Find old downloads", "Scans storage for TikTok and Instagram videos Android never listed", Icons.Filled.Search, deep)
        }
    }
}

@Composable
fun Wizard(store: Store, activity: MainActivity, phone: () -> Unit, link: () -> Unit, files: () -> Unit, finish: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    val last = 5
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
    BackHandler(step > 0) { step-- }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
        LinearProgressIndicator(progress = { (step + 1f) / (last + 1) }, Modifier.fillMaxWidth())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (step) {
                0 -> {
                    Text("Pick a look", style = MaterialTheme.typography.headlineMedium)
                    Text("You can change it any time in Settings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Dark", "Light", "System").forEach { m -> FilterTag(store.get("mode", "Dark") == m, m) { store.set("mode", m) } }
                    }
                    val current = store.get("design", "m3")
                    DESIGNS.forEach { d ->
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { store.set("design", d.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Preview(d, dark)
                            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                                Text(d.name, style = MaterialTheme.typography.titleMedium)
                                Text(d.note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            RadioButton(current == d.id, { store.set("design", d.id) })
                        }
                    }
                }
                1 -> {
                    Text("Who are you?", style = MaterialTheme.typography.headlineMedium)
                    Text("Your name and photo stay on this phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
                            .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Alignment.Center) {
                            if (photo != null) Image(photo, "Profile photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Filled.Person, "Add photo", Modifier.size(36.dp))
                        }
                        OutlinedTextField(store.get("name", ""), { store.set("name", it.take(24)) }, Modifier.padding(start = 16.dp), label = { Text("Your name") }, singleLine = true)
                    }
                }
                2 -> {
                    Text("Add your videos", style = MaterialTheme.typography.headlineMedium)
                    Text("They stay where they are. Nothing is copied or duplicated.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MethodRow("Videos on this phone", "Pick from Camera, Movies and other folders", Icons.Filled.VideoLibrary, phone)
                    MethodRow("Link a folder", "New videos in it are added automatically", Icons.Filled.Folder, link)
                    MethodRow("Choose files", "Pick videos one by one from any app", Icons.Filled.Add, files)
                    Text("${store.videos.size} videos added so far. You can skip this and add them later.", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Low on data? The + button can also download Instagram and TikTok videos and photo posts inside a data limit you set.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                3 -> {
                    Text("Motion and glass", style = MaterialTheme.typography.headlineMedium)
                    Text("All optional. You can change them any time in Settings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf("bounce" to "Bouncy scrolling and taps", "motionBlur" to "Motion blur while scrolling", "glass" to "Liquid glass (needs Android 12 or newer)").forEach { (key, label) ->
                        val on = store.get(key, if (key == "glass") "false" else "true") == "true"
                        ListItem({ Text(label) }, Modifier.clickable { store.set(key, (!on).toString()) }, trailingContent = { Switch(on, { store.set(key, it.toString()) }) })
                    }
                }
                4 -> {
                    Text("Music for photo posts", style = MaterialTheme.typography.headlineMedium)
                    Text("Photo posts from Instagram and TikTok play as slides. Choose a folder with your music and posts without music get a random song.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MethodRow("Music folder", if (store.get("musicFolder", "").isEmpty()) "Not chosen yet" else "Chosen. Change it in Settings.", Icons.Filled.MusicNote, { activity.musicPicker.launch(null) })
                    val ai = store.get("musicAi", "true") == "true"
                    ListItem({ Text("Match songs to photos with AI") }, Modifier.clickable { store.set("musicAi", (!ai).toString()) }, supportingContent = { Text("Needs the AI model from Settings. Otherwise songs are random.") }, trailingContent = { Switch(ai, { store.set("musicAi", it.toString()) }) })
                }
                else -> {
                    Text("How should it play?", style = MaterialTheme.typography.headlineMedium)
                    listOf("resume" to "Resume where you left off", "autoNext" to "Scroll to next when a video ends", "hideWatched" to "Hide watched videos", "autoLink" to "Add new videos from linked folders").forEach { (key, label) ->
                        val on = store.get(key, if (key == "autoLink") "true" else "false") == "true"
                        ListItem({ Text(label) }, Modifier.clickable { store.set(key, (!on).toString()) }, trailingContent = { Switch(on, { store.set(key, it.toString()) }) })
                    }
                    Text("AI tags and smart search are optional. Turn them on later in Settings.", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton({ if (step == 0) finish() else step-- }) { Text(if (step == 0) "Skip setup" else "Back") }
            Cta(if (step == last) "Finish" else "Next", { if (step == last) finish() else step++ })
        }
    }
}
