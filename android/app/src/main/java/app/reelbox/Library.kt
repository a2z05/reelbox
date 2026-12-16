package app.reelbox

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun CollectionDialog(store: Store, ids: List<Long>, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(close, title = { Text("Add to collection") },
        text = {
            Column {
                store.collections.keys.toList().forEach { n -> TextButton({ store.addToCollection(n, ids); close() }) { Text(n) } }
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("New collection") }, singleLine = true)
            }
        },
        confirmButton = { TextButton({ store.addToCollection(name.trim(), ids); close() }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

private val SORTS = listOf("Newest", "Oldest", "Name", "Longest", "Largest", "Last played", "Most played")

@Composable
fun Library(store: Store, add: () -> Unit, design: Design) {
    var filter by remember { mutableStateOf("All") }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("Newest") }
    var sortMenu by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Video?>(null) }
    var picked by remember { mutableStateOf(setOf<Long>()) }
    var collect by remember { mutableStateOf<List<Long>?>(null) }
    var tagSel by remember { mutableStateOf(setOf<String>()) }
    var smart by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    val context = LocalContext.current as MainActivity
    val noMatch = remember { Fun.NO_MATCH.random() }
    if (store.videos.isEmpty()) return Empty("Nothing here yet", Fun.LIBRARY_EMPTY, add)

    val full = context.checkSelfPermission(mediaPermissions.first()) == PackageManager.PERMISSION_GRANTED
    val existing by produceState<Set<Long>?>(null, store.revision, full) { value = if (full) withContext(Dispatchers.IO) { store.existingIds() } else null }
    val missing = existing?.let { e -> store.videos.filter { it.link.isEmpty() && it.id !in e }.map { it.id }.toSet() } ?: emptySet()
    val dupes = store.videos.filter { it.size > 0 && it.duration > 0 }.groupBy { it.size to it.duration }.values.filter { it.size > 1 }.flatten().map { it.id }.toSet()
    val tags = store.allTags()
    val scores by produceState<Map<Long, Float>?>(null, query, smart, store.revision) {
        value = if (smart && query.isNotBlank() && context.smart.ready) { delay(400); withContext(Dispatchers.Default) { context.smart.search(query, store.videos.map { it.id }) } } else null
    }

    val filters = listOf("All", "Liked", "Unwatched", "Untagged", "Short", "Long", "Hidden") + store.collections.keys.map { "c:$it" } +
        listOfNotNull("Duplicates".takeIf { dupes.isNotEmpty() }, "Missing".takeIf { missing.isNotEmpty() }, "Unplayable".takeIf { store.videos.any { it.broken } }) +
        store.videos.map { it.source }.distinct()
    fun matches(v: Video) = when {
        filter == "Hidden" -> v.hidden
        filter == "Duplicates" -> v.id in dupes
        filter == "Missing" -> v.id in missing
        filter == "Unplayable" -> v.broken
        v.hidden -> false
        filter == "All" -> true
        filter == "Liked" -> v.liked
        filter == "Unwatched" -> v.views == 0
        filter == "Untagged" -> v.tags.isEmpty()
        filter == "Short" -> v.duration in 1 until 60_000
        filter == "Long" -> v.duration >= 180_000
        filter.startsWith("c:") -> v.id in (store.collections[filter.drop(2)] ?: emptyList())
        else -> v.source == filter
    }
    val base = store.videos.filter { v -> matches(v) && tagSel.all { it in v.tags || it in v.aiTags } }
    val shown = scores?.let { s -> base.filter { it.id in s }.sortedByDescending { s[it.id] } } ?: base
        .filter { query.isBlank() || smart || it.name.contains(query, ignoreCase = true) || (it.tags + it.aiTags).any { t -> t.contains(query.trim().trimStart('#').lowercase()) } }
        .let { list ->
            when (sort) {
                "Oldest" -> list.sortedBy { it.date }
                "Name" -> list.sortedBy { it.name.lowercase() }
                "Longest" -> list.sortedByDescending { it.duration }
                "Largest" -> list.sortedByDescending { it.size }
                "Last played" -> list.sortedByDescending { it.seen }
                "Most played" -> list.sortedByDescending { it.views }
                else -> list.sortedByDescending { it.date }
            }
        }

    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.padding(top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Library", style = MaterialTheme.typography.headlineMedium)
                Text("${store.videos.size} videos  ·  ${store.videos.count { it.liked }} liked  ·  ${shown.size} shown",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            FilledTonalIconButton(add, Modifier.size(48.dp)) { Icon(Icons.Filled.Add, "Add videos") }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
            placeholder = { Text(if (smart) "Describe a video, like cat on a sofa" else "Search names and tags") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                Box {
                    IconButton({ sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort: $sort") }
                    DropdownMenu(sortMenu, { sortMenu = false }) { SORTS.forEach { s -> DropdownMenuItem({ Text(s) }, { sort = s; sortMenu = false }) } }
                }
            })
        val q = query.trim().lowercase()
        if (q == "reelsbox" || q == "vnerxy") {
            Text(Fun.EGG_SEARCH, Modifier.padding(start = 4.dp, top = 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        LazyRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (context.smart.ready) item { FilterTag(smart, "Smart search") { smart = !smart } }
            items(filters.size) { i -> FilterTag(filter == filters[i], filters[i].removePrefix("c:")) { filter = filters[i] } }
        }
        if (tags.isNotEmpty()) LazyRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tags.size.coerceAtMost(40)) { i -> FilterTag(tags[i].first in tagSel, "#${tags[i].first}") { tagSel = if (tags[i].first in tagSel) tagSel - tags[i].first else tagSel + tags[i].first } }
            item { TextButton({ manage = true }) { Text("Manage") } }
        }
        if (picked.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${picked.size} selected", Modifier.weight(1f))
            TextButton({ collect = picked.toList() }) { Text("Collect") }
            TextButton({ store.videos.filter { it.id in picked }.forEach { it.hidden = filter != "Hidden" }; store.save(); store.revision++; picked = emptySet() }) { Text(if (filter == "Hidden") "Show" else "Hide") }
            TextButton({ store.removeAll(picked); picked = emptySet() }) { Text("Remove") }
            TextButton({ picked = emptySet() }) { Text("Clear") }
        }
        if (shown.isEmpty()) Text(noMatch, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LibraryList(shown, design, picked, { picked = if (it.id in picked) picked - it.id else picked + it.id }) {
            if (picked.isNotEmpty()) picked = if (it.id in picked) picked - it.id else picked + it.id else open = it
        }
    }
    open?.let { v ->
        AlertDialog({ open = null }, title = { Text(v.source) }, text = { Text(v.name + (v.tags + v.aiTags).joinToString("") { "  #$it" }) },
            confirmButton = { TextButton({ open = null; send(context, v.uri, "video/*") }) { Text("Share") } },
            dismissButton = {
                Row {
                    TextButton({ open = null; v.hidden = !v.hidden; store.save(); store.revision++ }) { Text(if (v.hidden) "Show" else "Hide") }
                    TextButton({ open = null; store.remove(v) }) { Text("Remove") }
                }
            })
    }
    collect?.let { ids -> CollectionDialog(store, ids) { collect = null; picked = emptySet() } }
    if (manage) ManageTagsDialog(store) { manage = false }
}
