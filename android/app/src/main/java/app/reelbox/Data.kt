package app.reelbox

import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.exp

val SOURCES = listOf("TikTok", "Instagram", "Camera", "WhatsApp", "Telegram", "Screen recording", "Other")

fun guess(path: String, name: String): String {
    val t = "$path $name".lowercase()
    return when {
        Regex("tiktok|snaptik|ssstik").containsMatchIn(t) -> "TikTok"
        Regex("instagram|snapinsta").containsMatchIn(t) -> "Instagram"
        Regex("whatsapp|-wa\\d").containsMatchIn(t) -> "WhatsApp"
        "telegram" in t -> "Telegram"
        Regex("screen[ _-]?record").containsMatchIn(t) -> "Screen recording"
        "dcim" in t -> "Camera"
        else -> "Other"
    }
}

fun strings(o: JSONObject, k: String, d: List<String>): List<String> = o.optJSONArray(k)?.let { a -> List(a.length()) { a.getString(it) } } ?: d

class Video(val id: Long, val name: String, val size: Long, val date: Long, source: String, var duration: Long = 0, val width: Int = 0, val height: Int = 0, val link: String = "") {
    var source by mutableStateOf(source)
    var liked by mutableStateOf(false)
    var views = 0
    var score = 0.0
    var seen = 0L
    var hidden by mutableStateOf(false)
    var lastPos = 0f
    var subtitle = ""
    var broken = false
    var tags by mutableStateOf(listOf<String>())
    var aiTags by mutableStateOf(listOf<String>())
    var aiDeny = listOf<String>()
    val uri: Uri get() = if (link.isNotEmpty()) Uri.parse(link) else ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    fun json(marks: Boolean = true) = JSONObject().put("id", id).put("name", name).put("size", size).put("date", date).put("source", source).put("duration", duration).put("width", width).put("height", height).put("link", link)
        .also { if (marks) it.put("liked", liked).put("views", views).put("score", score).put("seen", seen).put("hidden", hidden).put("lastPos", lastPos.toDouble()).put("subtitle", subtitle).put("tags", JSONArray(tags)).put("aiTags", JSONArray(aiTags)).put("aiDeny", JSONArray(aiDeny)) }
    fun marks(o: JSONObject) {
        liked = o.optBoolean("liked", liked); views = o.optInt("views", views)
        score = o.optDouble("score", score); seen = o.optLong("seen", seen)
        hidden = o.optBoolean("hidden", hidden); lastPos = o.optDouble("lastPos", lastPos.toDouble()).toFloat(); subtitle = o.optString("subtitle", subtitle)
        tags = strings(o, "tags", tags); aiTags = strings(o, "aiTags", aiTags); aiDeny = strings(o, "aiDeny", aiDeny)
    }
}

class Store(private val context: Context) {
    private val file = File(context.filesDir, "library.json")
    val videos = mutableStateListOf<Video>()
    val settings = mutableStateMapOf<String, String>()
    val collections = mutableStateMapOf<String, List<Long>>()
    val folders = mutableStateListOf<String>()
    var revision by mutableIntStateOf(0)

    init {
        runCatching {
            val o = JSONObject(file.readText())
            val list = o.getJSONArray("videos")
            for (i in 0 until list.length()) {
                val j = list.getJSONObject(i)
                videos.add(Video(j.getLong("id"), j.getString("name"), j.getLong("size"), j.getLong("date"), j.getString("source"), j.optLong("duration"), j.optInt("width"), j.optInt("height"), j.optString("link")).apply { marks(j) })
            }
            val s = o.getJSONObject("settings")
            s.keys().forEach { settings[it] = s.getString(it) }
            o.optJSONArray("folders")?.let { a -> for (i in 0 until a.length()) folders.add(a.getString(i)) }
            o.optJSONObject("collections")?.let { c -> c.keys().forEach { k -> val a = c.getJSONArray(k); collections[k] = List(a.length()) { a.getLong(it) } } }
        }
    }

    fun get(key: String, fallback: String) = settings[key] ?: fallback
    fun set(key: String, value: String) { settings[key] = value; save() }

    @Synchronized
    fun save() {
        val list = JSONArray()
        videos.toList().forEach { list.put(it.json()) }
        file.writeText(JSONObject().put("videos", list).put("settings", JSONObject(settings.toMap())).put("collections", JSONObject(collections.mapValues { JSONArray(it.value) })).put("folders", JSONArray(folders.toList())).toString())
    }

    fun add(new: List<Video>) { videos.addAll(new); revision++; save() }
    fun remove(v: Video) { videos.remove(v); revision++; save() }
    fun removeAll(ids: Set<Long>) {
        videos.removeAll { it.id in ids }
        collections.keys.toList().forEach { k -> collections[k] = collections[k]!!.filter { it !in ids } }
        revision++; save()
    }
    fun addToCollection(name: String, ids: Collection<Long>) { collections[name] = ((collections[name] ?: emptyList()) + ids).distinct(); save() }
    fun existingIds(): Set<Long> {
        val ids = HashSet<Long>()
        context.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), null, null, null)?.use { while (it.moveToNext()) ids.add(it.getLong(0)) }
        return ids
    }
    fun linkId(link: String): Long = -(java.util.UUID.nameUUIDFromBytes(link.toByteArray()).mostSignificantBits ushr 1) - 1

    /* Linked folders and chosen files stay where they are; only their address is stored */
    fun scanTree(tree: Uri): List<Video> {
        val resolver = context.contentResolver
        val out = ArrayList<Video>()
        fun walk(parent: String) {
            val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            resolver.query(children, arrayOf("document_id", "_display_name", "mime_type", "_size", "last_modified"), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0)
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (!name.startsWith(".")) walk(docId)
                    } else if (mime.startsWith("video/")) {
                        val link = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId).toString()
                        out.add(Video(linkId(link), name, c.getLong(3), c.getLong(4), guess(docId, name), link = link))
                    }
                }
            }
        }
        walk(android.provider.DocumentsContract.getTreeDocumentId(tree))
        return out
    }

    fun describe(uri: Uri): Video? =
        context.contentResolver.query(uri, arrayOf("_display_name", "_size"), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val name = c.getString(0) ?: return@use null
            Video(linkId(uri.toString()), name, c.getLong(1), System.currentTimeMillis(), guess("", name), link = uri.toString())
        }

    fun newInFolders(): List<Video> = folders.flatMap { runCatching { scanTree(Uri.parse(it)) }.getOrDefault(emptyList()) }
        .filter { v -> videos.none { it.id == v.id || (it.name == v.name && it.size == v.size) } }

    fun has(name: String, size: Long) = videos.any { it.name == name && it.size == size }

    fun phoneVideos(): List<Pair<Video, String>> {
        val out = mutableListOf<Pair<Video, String>>()
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf("_id", "_display_name", "_size", "date_modified", "relative_path", "duration", "width", "height"), null, null, "date_added DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                out.add(Video(c.getLong(0), name, c.getLong(2), c.getLong(3) * 1000, guess(c.getString(4) ?: "", name), c.getLong(5), c.getInt(6), c.getInt(7)) to (c.getString(4) ?: ""))
            }
        }
        return out
    }

    /* For You: likes, watch time, taste per source and per tag, freshness, some chance */
    fun rank(feed: String): List<Video> {
        val hide = get("hideWatched", "false") == "true"
        val pool = videos.filter {
            !it.hidden && when {
                feed == "liked" -> it.liked && !(hide && it.views > 0)
                feed.startsWith("c:") -> it.id in (collections[feed.drop(2)] ?: emptyList())
                feed.startsWith("t:") -> feed.drop(2) in it.tags || feed.drop(2) in it.aiTags
                else -> !(hide && it.views > 0)
            }
        }
        val variety = get("variety", "1").toDoubleOrNull() ?: 1.0
        /* Taste is learned from the whole library, not just this feed, so a tag you like
           elsewhere still lifts a video here. */
        val tagTaste = HashMap<String, Double>()
        videos.forEach { v ->
            val signal = (if (v.liked) 1.0 else 0.0) + if (v.views > 0) v.score / v.views - 0.5 else 0.0
            (v.tags + v.aiTags).distinct().forEach { t -> tagTaste[t] = (tagTaste[t] ?: 0.0) + signal }
        }
        val taste = videos.groupBy { it.source }.mapValues { (_, l) ->
            l.sumOf { (if (it.liked) 1.0 else 0.0) + if (it.views > 0) it.score / it.views - 0.5 else 0.0 } / l.size
        }
        val now = System.currentTimeMillis()
        val scored = pool.map { v ->
            val watched = if (v.views > 0) v.score / v.views else 0.7
            val tagLift = (v.tags + v.aiTags).maxOfOrNull { tagTaste[it] ?: 0.0 } ?: 0.0
            /* new arrivals surface, then settle down over about a week */
            val ageDays = ((now - v.date) / 86_400_000.0).coerceAtLeast(0.0)
            var s = watched + (taste[v.source] ?: 0.0) + tagLift.coerceIn(-1.0, 1.5) + Math.random() * variety
            s += (1.5 * exp(-ageDays / 7.0)).coerceIn(0.0, 1.5)
            if (v.liked) s += 1.0
            if (v.views == 0) s += 1.5
            if (v.seen > 0) s -= 3 * exp((v.seen - now) / 4.32e7)
            v to s
        }.sortedByDescending { it.second }.map { it.first }
        return spread(scored)
    }

    /* Videos shared into the app from other apps are copied into Movies/Reelsbox */
    fun importShared(uris: List<Uri>): Int {
        val resolver = context.contentResolver
        var added = 0
        for (uri in uris) runCatching {
            var name = "video.mp4"
            var size = 0L
            resolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
                    c.getColumnIndex(android.provider.OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
                }
            }
            if (size > 0 && has(name, size)) return@runCatching
            val values = ContentValues().apply { put("_display_name", name); put("mime_type", "video/mp4"); put("relative_path", "Movies/Reelsbox") }
            val out = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching
            val copied = resolver.openInputStream(uri)!!.use { input -> resolver.openOutputStream(out)!!.use { input.copyTo(it) } }
            videos.add(Video(ContentUris.parseId(out), name, if (size > 0) size else copied, System.currentTimeMillis(), guess("", name)))
            added++
        }
        revision++; save()
        return added
    }

    /* Copy mode: Reelsbox keeps its own file in Movies/Reelsbox, so it survives the original being deleted */
    fun copyIn(source: List<Video>, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<Video> {
        val resolver = context.contentResolver
        val out = ArrayList<Video>()
        source.forEachIndexed { i, v ->
            runCatching {
                val values = ContentValues().apply {
                    put("_display_name", v.name); put("mime_type", "video/mp4"); put("relative_path", "Movies/Reelsbox")
                }
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching
                val copied = resolver.openInputStream(v.uri)!!.use { input -> resolver.openOutputStream(uri)!!.use { input.copyTo(it) } }
                out.add(Video(ContentUris.parseId(uri), v.name, if (v.size > 0) v.size else copied, v.date, v.source, v.duration, v.width, v.height).apply {
                    liked = v.liked; tags = v.tags; aiTags = v.aiTags; lastPos = v.lastPos; subtitle = v.subtitle
                })
            }
            onProgress(i + 1, source.size)
        }
        return out
    }

    /* A backup is a zip: data.json plus the chosen videos */
    fun backup(chosen: List<Video>, marks: Boolean, prefs: Boolean): Uri {
        val values = ContentValues().apply {
            put("_display_name", "reelsbox-${System.currentTimeMillis()}.zip")
            put("mime_type", "application/zip")
            put("relative_path", "Download/Reelsbox")
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("No storage")
        try {
            ZipOutputStream(resolver.openOutputStream(uri)!!.buffered()).use { zip ->
                zip.setLevel(0)
                val list = JSONArray()
                chosen.forEach { list.put(it.json(marks).put("file", true)) }
                if (marks) videos.filter { it !in chosen && (it.liked || it.views > 0) }.forEach { list.put(it.json()) }
                val data = JSONObject().put("videos", list)
                if (prefs) data.put("settings", JSONObject(settings.toMap()))
                zip.putNextEntry(ZipEntry("data.json")); zip.write(data.toString().toByteArray()); zip.closeEntry()
                chosen.forEachIndexed { i, v ->
                    zip.putNextEntry(ZipEntry("v/$i"))
                    resolver.openInputStream(v.uri)!!.use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        } catch (e: Exception) {
            resolver.delete(uri, null, null); throw e
        }
        return uri
    }

    fun restore(source: Uri): Int {
        val resolver = context.contentResolver
        var added = 0
        ZipInputStream(resolver.openInputStream(source)!!.buffered()).use { zip ->
            require(zip.nextEntry?.name == "data.json") { "Not a Reelsbox backup" }
            val data = JSONObject(zip.readBytes().decodeToString())
            val list = data.getJSONArray("videos")
            for (i in 0 until list.length()) {
                val j = list.getJSONObject(i)
                videos.find { it.name == j.getString("name") && it.size == j.getLong("size") }?.marks(j)
            }
            while (true) {
                val entry = zip.nextEntry ?: break
                val j = list.getJSONObject(entry.name.removePrefix("v/").toInt())
                val name = File(j.getString("name")).name
                val size = j.getLong("size")
                if (has(name, size)) continue
                val id = phoneVideos().find { it.first.name == name && it.first.size == size }?.first?.id ?: run {
                    val values = ContentValues().apply {
                        put("_display_name", name); put("mime_type", "video/mp4"); put("relative_path", "Movies/Reelsbox")
                    }
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("No storage")
                    resolver.openOutputStream(uri)!!.use { zip.copyTo(it) }
                    ContentUris.parseId(uri)
                }
                videos.add(Video(id, name, size, j.getLong("date"), j.getString("source"), j.optLong("duration")).apply { marks(j) })
                added++
            }
            data.optJSONObject("settings")?.let { s -> s.keys().forEach { settings[it] = s.getString(it) } }
        }
        revision++; save()
        return added
    }
}

/* Keeps three of the same source from running back to back. One pass over per-source buckets,
   so a large library does not turn this into main-thread work. */
fun spread(scored: List<Video>): List<Video> {
    val buckets = LinkedHashMap<String, ArrayDeque<Video>>()
    scored.forEach { v -> buckets.getOrPut(v.source) { ArrayDeque() }.addLast(v) }
    val out = ArrayList<Video>(scored.size)
    var blocked: String? = null
    while (out.size < scored.size) {
        val source = buckets.entries.firstOrNull { it.value.isNotEmpty() && it.key != blocked }?.key
            ?: buckets.entries.firstOrNull { it.value.isNotEmpty() }?.key ?: break
        out.add(buckets.getValue(source).removeFirst())
        val n = out.size
        blocked = if (n >= 2 && out[n - 1].source == out[n - 2].source) out[n - 1].source else null
    }
    return out
}

val mediaPermissions: Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
    Build.VERSION.SDK_INT >= 33 -> arrayOf("android.permission.READ_MEDIA_VIDEO")
    else -> arrayOf("android.permission.READ_EXTERNAL_STORAGE")
}
