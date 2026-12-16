package app.reelbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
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
                        TextButton({
                            store.set("aiAccept", Learn.bump(store.get("aiAccept", ""), tag))
                            text = (parseTags(text) + tag).distinct().joinToString(", "); ai = ai - tag
                        }) { Text("Right") }
                        TextButton({
                            video.aiDeny = (video.aiDeny + tag).distinct()
                            store.set("aiWrong", Learn.bump(store.get("aiWrong", ""), tag))
                            ai = ai - tag
                        }) { Text("Wrong") }
                        TextButton({
                            store.videos.forEach { v -> v.aiTags = v.aiTags - tag }
                            store.set("aiNever", (store.get("aiNever", "").split(',').filter { it.isNotBlank() } + tag).distinct().joinToString(","))
                            store.set("aiWrong", Learn.bump(store.get("aiWrong", ""), tag))
                            ai = ai - tag
                        }) { Text("Never") }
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
    val accepted = Learn.decode(store.get("aiAccept", ""))
    val rejected = Learn.decode(store.get("aiWrong", ""))
    AlertDialog(close, title = { Text("Manage tags") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                if (tags.isEmpty() && never.isEmpty() && accepted.isEmpty() && rejected.isEmpty()) item { Text("No tags yet. Add some from a video's menu.") }
                if (accepted.isNotEmpty() || rejected.isNotEmpty()) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("AI feedback: ${accepted.values.sum()} kept, ${rejected.values.sum()} rejected", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton({ store.set("aiAccept", ""); store.set("aiWrong", "") }) { Text("Reset") }
                    }
                }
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
