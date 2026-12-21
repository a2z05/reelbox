package app.reelbox

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

fun isImageName(n: String) = n.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif")

private fun naturalKey(s: String) = s.lowercase().replace(Regex("\\d+")) { it.value.padStart(8, '0') }

class PhotoGroup(val name: String, val uris: List<Uri>)

/*
 Photos you already have become slide posts: photos named like post_1, post_2 stay together,
 and a folder whose photos have unrelated names becomes one post, in file order.
*/
fun photoGroups(context: Context, tree: Uri): List<PhotoGroup> {
    val out = ArrayList<PhotoGroup>()
    fun walk(parent: String, dirName: String) {
        try {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            val here = ArrayList<Pair<String, Uri>>()
            context.contentResolver.query(children, arrayOf("document_id", "_display_name", "mime_type"), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) { if (!name.startsWith(".")) walk(id, name) }
                    else if (mime.startsWith("image/") || isImageName(name)) here.add(name to DocumentsContract.buildDocumentUriUsingTree(tree, id))
                }
            }
            if (here.isEmpty()) return
            val stems = here.groupBy { (n, _) -> n.substringBeforeLast('.').replace(Regex("[ _\\-]*\\(?\\d+\\)?$"), "") }
            if (here.size >= 2 && stems.values.all { it.size == 1 }) {
                out.add(PhotoGroup(dirName, here.sortedBy { naturalKey(it.first) }.map { it.second }))
            } else {
                for ((stem, items) in stems) out.add(PhotoGroup(stem.ifEmpty { dirName }, items.sortedBy { naturalKey(it.first) }.map { it.second }))
            }
        } catch (e: Exception) {
        }
    }
    walk(DocumentsContract.getTreeDocumentId(tree), "Photos")
    return out
}
