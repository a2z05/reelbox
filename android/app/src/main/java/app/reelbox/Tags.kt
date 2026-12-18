package app.reelbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

fun cleanTag(s: String) = s.trim().trimStart('#').lowercase().replace(Regex("\\s+"), "-").take(24)
fun parseTags(text: String) = text.split(',', '\n').map(::cleanTag).filter { it.isNotEmpty() }.distinct()

/* Your own tags and the AI's tags are counted together so search covers both */
fun Store.allTags(): List<Pair<String, Int>> =
    videos.flatMap { (it.tags + it.aiTags).distinct() }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }

fun Store.renameTag(old: String, new: String) {
    val n = cleanTag(new)
    if (n.isEmpty()) return
    videos.forEach { v ->
        v.tags = v.tags.map { if (it == old) n else it }.distinct()
        v.aiTags = v.aiTags.map { if (it == old) n else it }.distinct()
    }
    save()
}

fun Store.deleteTag(tag: String) {
    videos.forEach { v -> v.tags = v.tags - tag; v.aiTags = v.aiTags - tag }
    save()
}

@Composable
fun TagDialog(store: Store, video: Video, close: () -> Unit) {
    var text by remember { mutableStateOf(video.tags.joinToString(", ")) }
    var ai by remember { mutableStateOf(video.aiTags) }
    val known = remember { store.allTags().map { it.first }.take(20) }
    AlertDialog(close, title = { Text("Tags") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Separate with commas") })
                if (known.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(known.size) { i -> AssistChip({ text = (parseTags(text) + known[i]).distinct().joinToString(", ") }, { Text("#${known[i]}") }) }
                }
                if (ai.isNotEmpty()) Text("Suggested by the AI", style = MaterialTheme.typography.labelLarge)
                ai.forEach { tag ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#$tag", Modifier.weight(1f))
                        TextButton({ text = (parseTags(text) + tag).distinct().joinToString(", "); ai = ai - tag }) { Text("Right") }
                        TextButton({ video.aiDeny = video.aiDeny + tag; ai = ai - tag }) { Text("Wrong") }
                        TextButton({ store.set("aiNever", (store.get("aiNever", "").split(',').filter { it.isNotBlank() } + tag).distinct().joinToString(",")); ai = ai - tag }) { Text("Never") }
                    }
                }
            }
        },
        confirmButton = { TextButton({ video.tags = parseTags(text); video.aiTags = ai; store.save(); close() }) { Text("Save") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
fun ManageTagsDialog(store: Store, close: () -> Unit) {
    var rename by remember { mutableStateOf<String?>(null) }
    var value by remember { mutableStateOf("") }
    val tags = store.allTags()
    val never = store.get("aiNever", "").split(',').filter { it.isNotBlank() }
    AlertDialog(close, title = { Text("Manage tags") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                if (tags.isEmpty() && never.isEmpty()) item { Text("No tags yet. Add some from a video's menu.") }
                items(tags.size) { i ->
                    val (tag, n) = tags[i]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#$tag  ($n)", Modifier.weight(1f))
                        TextButton({ rename = tag; value = tag }) { Text("Rename") }
                        TextButton({ store.deleteTag(tag) }) { Text("Delete") }
                    }
                }
                items(never.size) { i ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Never suggest: ${never[i]}", Modifier.weight(1f))
                        TextButton({ store.set("aiNever", never.filter { it != never[i] }.joinToString(",")) }) { Text("Undo") }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Done") } })
    rename?.let { old ->
        AlertDialog({ rename = null }, title = { Text("Rename #$old") },
            text = { OutlinedTextField(value, { value = it }, singleLine = true, supportingText = { Text("Using an existing name merges the tags") }) },
            confirmButton = { TextButton({ store.renameTag(old, value); rename = null }) { Text("Save") } },
            dismissButton = { TextButton({ rename = null }) { Text("Cancel") } })
    }
}

/* The tag button on the feed only adds tags. The AI's suggestions and your answers teach it. */
@Composable
fun TagSheet(store: Store, video: Video, learn: () -> Unit, close: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val known = store.allTags().map { it.first }.filter { it !in video.tags }.take(24)
    fun add(raw: String) {
        val fresh = parseTags(raw)
        if (fresh.isEmpty()) return
        video.tags = (video.tags + fresh).distinct()
        video.aiTags = video.aiTags - fresh.toSet()
        store.save(); text = ""
    }
    fun finish() { learn(); close() }
    ModalBottomSheet({ finish() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Add tags", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(text, { text = it.take(60) }, Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true,
                label = { Text("New tag, separate with commas") },
                trailingIcon = { IconButton({ add(text) }, enabled = text.isNotBlank()) { Icon(Icons.Filled.Add, "Add") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add(text) }))
            if (video.tags.isNotEmpty()) {
                Text("On this video", style = MaterialTheme.typography.labelLarge)
                LazyRow(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(video.tags.size) { i ->
                        val t = video.tags[i]
                        FilterChip(true, { video.tags = video.tags - t; store.save() }, { Text("#$t") }, trailingIcon = { Icon(Icons.Filled.Close, "Remove", Modifier.size(16.dp)) })
                    }
                }
            }
            if (video.aiTags.isNotEmpty()) {
                Text("Suggested by the AI", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                Text("Right teaches it to suggest this tag for similar videos.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                video.aiTags.forEach { tag ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#$tag", Modifier.weight(1f))
                        TextButton({ add(tag) }) { Text("Right") }
                        TextButton({ video.aiDeny = video.aiDeny + tag; video.aiTags = video.aiTags - tag; store.save() }) { Text("Wrong") }
                        TextButton({
                            store.set("aiNever", (store.get("aiNever", "").split(',').filter { it.isNotBlank() } + tag).distinct().joinToString(","))
                            video.aiTags = video.aiTags - tag; store.save()
                        }) { Text("Never") }
                    }
                }
            }
            if (known.isNotEmpty()) {
                Text("Your tags", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                LazyRow(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(known.size) { i -> AssistChip({ add(known[i]) }, { Text("#${known[i]}") }) }
                }
            }
        }
    }
}

/* Search from the feed: pick a tag, or describe a video and let the AI find it */
@Composable
fun SearchSheet(store: Store, activity: MainActivity, pick: (String) -> Unit, close: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val q = cleanTag(query)
    val tags = store.allTags().filter { q.isEmpty() || q in it.first }.take(60)
    val ai = activity.smart.ready && query.isNotBlank()
    val clear = ListItemDefaults.colors(containerColor = Color.Transparent)
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(.8f).padding(horizontal = 16.dp)) {
            Text("Search", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(query, { query = it.take(60) }, Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true,
                placeholder = { Text(if (activity.smart.ready) "Search tags or describe a video" else "Search tags") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (ai) pick("q:" + query.trim()) else tags.firstOrNull()?.let { pick("t:" + it.first) } }))
            LazyColumn(Modifier.weight(1f)) {
                if (ai) item {
                    ListItem({ Text("Find videos like “${query.trim()}”") }, Modifier.clickable { pick("q:" + query.trim()) }, colors = clear,
                        supportingContent = { Text("Smart search with the AI") }, leadingContent = { Icon(Icons.Filled.AutoAwesome, null) })
                }
                if (tags.isEmpty()) item { Text("No tags match.", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(tags.size, key = { tags[it].first }) { i ->
                    val (tag, n) = tags[i]
                    ListItem({ Text("#$tag") }, Modifier.clickable { pick("t:$tag") }, colors = clear,
                        supportingContent = { Text("$n videos") }, leadingContent = { Icon(Icons.Filled.Tag, null) })
                }
            }
        }
    }
}
