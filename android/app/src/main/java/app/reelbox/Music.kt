package app.reelbox

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import kotlin.math.exp

class Song(val uri: String, val name: String)

fun isAudioName(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "wma")

/* Songs from the folder you chose. Photo posts without music get one: random, or matched to the photos by the AI. */
class Music(private val context: Context, private val store: Store, private val smart: Smart) {
    @Volatile private var cache: List<Song> = emptyList()
    @Volatile private var cacheKey = ""
    private val vectors = java.util.concurrent.ConcurrentHashMap<String, FloatArray>()

    fun songs(refresh: Boolean = false): List<Song> {
        val folder = store.get("musicFolder", "")
        if (folder.isEmpty()) return emptyList()
        if (!refresh && cacheKey == folder) return cache
        val tree = Uri.parse(folder)
        val out = ArrayList<Song>()
        fun walk(parent: String) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            context.contentResolver.query(children, arrayOf("document_id", "_display_name", "mime_type"), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) walk(id)
                    else if (mime.startsWith("audio/") || isAudioName(name)) out.add(Song(DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), name))
                }
            }
        }
        runCatching { walk(DocumentsContract.getTreeDocumentId(tree)) }
        cache = out
        cacheKey = folder
        return out
    }

    fun count(): Int = songs().size

    fun pick(images: List<String>, ai: Boolean = store.get("musicAi", "true") == "true"): String? {
        val list = songs()
        if (list.isEmpty()) return null
        if (ai && smart.ready) runCatching { match(list, images)?.let { return it } }
        return list.random().uri
    }

    /* Rank songs by how well their title, artist and genre fit the photos, then draw from the best few so it stays varied */
    private fun match(all: List<Song>, images: List<String>): String? {
        val photos = smart.embedImages(images.take(3)) ?: return null
        val pool = if (all.size > 120) all.shuffled().take(120) else all
        val scored = pool.mapNotNull { s -> vector(s)?.let { s to smart.similarity(it, photos) } }.sortedByDescending { it.second }.take(5)
        if (scored.isEmpty()) return null
        val best = scored.first().second
        val weights = scored.map { exp((it.second - best) * 40.0) }
        var r = Math.random() * weights.sum()
        for ((i, w) in weights.withIndex()) { r -= w; if (r <= 0) return scored[i].first.uri }
        return scored.first().first.uri
    }

    private fun vector(s: Song): FloatArray? = vectors[s.uri] ?: smart.embedText(describe(s))?.also { vectors[s.uri] = it }

    private fun describe(s: Song): String {
        val base = s.name.substringBeforeLast('.').replace(Regex("[_\\-.]+"), " ").replace(Regex("\\d+"), " ").trim()
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, Uri.parse(s.uri))
            val parts = listOf(MediaMetadataRetriever.METADATA_KEY_TITLE, MediaMetadataRetriever.METADATA_KEY_ARTIST, MediaMetadataRetriever.METADATA_KEY_GENRE).mapNotNull { r.extractMetadata(it) }
            ("music: " + parts.ifEmpty { listOf(base) }.joinToString(" ")).take(120)
        } catch (e: Exception) {
            "music: $base".take(120)
        } finally {
            runCatching { r.release() }
        }
    }
}
