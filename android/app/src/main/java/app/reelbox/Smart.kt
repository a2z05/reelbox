package app.reelbox

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.exp
import kotlin.math.sqrt

/* CLIP ViT-B/32, int8 ONNX export by Xenova (MIT). Downloaded once, then everything runs on the phone. */
private const val BASE = "https://huggingface.co/Xenova/clip-vit-base-patch32/resolve/main/"
private val FILES = listOf("onnx/vision_model_quantized.onnx" to 85_000_000L, "onnx/text_model_quantized.onnx" to 60_000_000L, "vocab.json" to 800_000L, "merges.txt" to 500_000L)

val LABELS = ("cat,dog,bird,horse,cow,rabbit,fish,monkey,bear,lion,tiger,elephant,snake,insect,spider,baby,child,man,woman,crowd,selfie,couple,family,friends," +
    "dancing,singing,guitar,piano,drums,concert,party,wedding,birthday,cooking,food,pizza,burger,cake,coffee,fruit,vegetables,drinking,restaurant,kitchen," +
    "beach,ocean,swimming,pool,river,lake,waterfall,mountain,forest,snow,rain,sunset,sunrise,night-sky,stars,city-at-night,street,building,skyscraper,bridge," +
    "village,park,garden,flowers,tree,field,desert,car,sports-car,motorcycle,bicycle,truck,bus,train,airplane,helicopter,boat,ship,driving,racing,road," +
    "football,soccer,basketball,tennis,boxing,martial-arts,gym,workout,yoga,running,skateboarding,skiing,surfing,climbing,hiking,camping,fishing," +
    "video-game,screen-recording,computer,phone,cartoon,anime,drawing,painting,meme,text,slideshow,news,tutorial,interview,presentation,movie-scene," +
    "fireworks,fire,explosion,water,smoke,lightning,space,planet,robot,drone,fashion,makeup,haircut,tattoo,jewelry,shopping,store,hospital,school," +
    "classroom,office,meeting,construction,factory,farm,toys,magic-trick,prank,fail,comedy,horror,romantic,crying,laughing,kissing,hugging,fight,police," +
    "soldier,military,protest,church,prayer,music-video,lyrics,screenshot,document,map,landscape,portrait,closeup,timelapse,slow-motion,underwater,aerial-view").split(',')

class ClipTokenizer(vocabJson: String, merges: String) {
    private val vocab = HashMap<String, Int>().also { m -> JSONObject(vocabJson).let { o -> o.keys().forEach { k -> m[k] = o.getInt(k) } } }
    private val ranks = HashMap<Pair<String, String>, Int>().also { m ->
        merges.lines().drop(1).take(48894).forEachIndexed { i, l -> val p = l.split(' '); if (p.size == 2) m[p[0] to p[1]] = i }
    }
    private val bytes: Map<Int, Char> = run {
        val bs = ((33..126) + (161..172) + (174..255)).toMutableList()
        val cs = bs.toMutableList()
        var n = 0
        for (b in 0..255) if (b !in bs) { bs.add(b); cs.add(256 + n); n++ }
        bs.zip(cs.map { it.toChar() }).toMap()
    }
    private val pattern = Regex("<\\|startoftext\\|>|<\\|endoftext\\|>|'s|'t|'re|'ve|'m|'ll|'d|\\p{L}+|\\p{N}|[^\\s\\p{L}\\p{N}]+")

    private fun bpe(word: String): List<String> {
        var parts = word.dropLast(1).map { it.toString() } + (word.last().toString() + "</w>")
        while (parts.size > 1) {
            var best = Int.MAX_VALUE
            var at = -1
            for (i in 0 until parts.size - 1) {
                val r = ranks[parts[i] to parts[i + 1]] ?: continue
                if (r < best) { best = r; at = i }
            }
            if (at < 0) break
            parts = parts.take(at) + (parts[at] + parts[at + 1]) + parts.drop(at + 2)
        }
        return parts
    }

    fun encode(text: String): LongArray {
        val ids = ArrayList<Long>().apply { add(49406) }
        for (m in pattern.findAll(text.trim().replace(Regex("\\s+"), " ").lowercase())) {
            val word = m.value.toByteArray().joinToString("") { bytes[it.toInt() and 255].toString() }
            if (word.isEmpty()) continue
            bpe(word).forEach { p -> vocab[p]?.let { ids.add(it.toLong()) } }
        }
        val out = LongArray(77)
        val body = ids.take(76) + 49407L
        body.forEachIndexed { i, v -> out[i] = v }
        return out
    }
}

class Smart(private val context: Context) {
    private val dir = File(context.filesDir, "ai").apply { mkdirs() }
    private val env = OrtEnvironment.getEnvironment()
    private var vision: OrtSession? = null
    private var text: OrtSession? = null
    private var tokenizer: ClipTokenizer? = null
    private var labelEmb: List<FloatArray> = emptyList()
    private val emb: MutableMap<Long, FloatArray> = java.util.concurrent.ConcurrentHashMap()
    @Volatile private var proto: Map<String, FloatArray> = emptyMap()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    var installed by mutableStateOf(FILES.all { File(dir, it.first.substringAfterLast('/')).exists() })
    var ready by mutableStateOf(false)
    var downloading by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var status by mutableStateOf("")
    var analyzed by mutableIntStateOf(0)

    fun download() {
        if (downloading) return
        downloading = true
        scope.launch {
            try {
                status = "Downloading"
                val total = FILES.sumOf { it.second }
                var finished = 0L
                for ((path, min) in FILES) {
                    val target = File(dir, path.substringAfterLast('/'))
                    if (target.exists() && target.length() >= min) { finished += min; continue }
                    val tmp = File(dir, target.name + ".part")
                    val c = URL(BASE + path).openConnection() as HttpURLConnection
                    c.connectTimeout = 20000
                    c.readTimeout = 30000
                    val expected = c.contentLengthLong
                    c.inputStream.use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(65536)
                            var got = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                got += n
                                progress = (finished + got).toFloat() / total
                                ensureActive()
                            }
                        }
                    }
                    if ((expected > 0 && tmp.length() != expected) || tmp.length() < min) { tmp.delete(); error("Incomplete") }
                    tmp.renameTo(target)
                    finished += min
                }
                installed = true
                status = ""
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Download failed. Check your connection and try again."
            }
            downloading = false
        }
    }

    fun load() {
        if (ready || !installed) return
        try {
            vision = env.createSession(File(dir, "vision_model_quantized.onnx").path, OrtSession.SessionOptions())
            text = env.createSession(File(dir, "text_model_quantized.onnx").path, OrtSession.SessionOptions())
            tokenizer = ClipTokenizer(File(dir, "vocab.json").readText(), File(dir, "merges.txt").readText())
            readEmb()
            labelEmb = cachedLabels()
            ready = true
            status = ""
        } catch (e: Throwable) {
            status = "The model could not be loaded"
            vision = null
            text = null
        }
    }

    fun start(store: Store) { scope.launch { load(); if (ready && store.get("aiAuto", "true") == "true") indexAll(store) } }

    fun delete() {
        job?.cancel()
        runCatching { vision?.close(); text?.close() }
        vision = null; text = null; ready = false; installed = false; emb.clear(); proto = emptyMap(); analyzed = 0
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun norm(v: FloatArray): FloatArray {
        var s = 0.0
        for (x in v) s += x * x
        val d = sqrt(s).toFloat().coerceAtLeast(1e-6f)
        return FloatArray(v.size) { v[it] / d }
    }

    private fun dot(a: FloatArray, b: FloatArray): Float { var s = 0f; for (i in a.indices) s += a[i] * b[i]; return s }

    @Suppress("UNCHECKED_CAST")
    private fun run(session: OrtSession, inputs: Map<String, OnnxTensor>, wanted: String): FloatArray =
        session.run(inputs).use { r ->
            val names = session.outputNames.toList()
            val idx = names.indexOfFirst { wanted in it }.coerceAtLeast(0)
            norm((r.get(idx).value as Array<FloatArray>)[0])
        }

    private fun textEmbed(s: String): FloatArray {
        val ids = tokenizer!!.encode(s)
        val eos = ids.indexOf(49407L)
        val tensors = HashMap<String, OnnxTensor>()
        try {
            for (name in text!!.inputNames) tensors[name] = when (name) {
                "attention_mask" -> OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(77) { if (it <= eos) 1L else 0L }), longArrayOf(1, 77))
                else -> OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, 77))
            }
            return run(text!!, tensors, "text_embeds")
        } finally { tensors.values.forEach { it.close() } }
    }

    private fun pixels(src: Bitmap): FloatArray {
        val scale = 224f / minOf(src.width, src.height)
        val w = maxOf(224, Math.round(src.width * scale))
        val h = maxOf(224, Math.round(src.height * scale))
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(224 * 224)
        scaled.getPixels(px, 0, 224, (w - 224) / 2, (h - 224) / 2, 224, 224)
        if (scaled !== src) scaled.recycle()
        val mean = floatArrayOf(0.48145466f, 0.4578275f, 0.40821073f)
        val std = floatArrayOf(0.26862954f, 0.26130258f, 0.27577711f)
        val out = FloatArray(3 * 224 * 224)
        for (i in px.indices) {
            val p = px[i]
            out[i] = (((p shr 16) and 255) / 255f - mean[0]) / std[0]
            out[224 * 224 + i] = (((p shr 8) and 255) / 255f - mean[1]) / std[1]
            out[2 * 224 * 224 + i] = ((p and 255) / 255f - mean[2]) / std[2]
        }
        return out
    }

    private fun imageEmbed(bitmap: Bitmap): FloatArray {
        val session = vision!!
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(pixels(bitmap)), longArrayOf(1, 3, 224, 224))
        try { return run(session, mapOf(session.inputNames.first() to tensor), "image_embeds") } finally { tensor.close() }
    }

    private fun embedVideo(v: Video): FloatArray? {
        if (v.images.isNotEmpty()) return embedImages(v.images.take(3))
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, v.uri)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val frames = listOf(.2, .5, .8).mapNotNull { f ->
                r.getFrameAtTime((dur * f * 1000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { b -> try { imageEmbed(b) } finally { b.recycle() } }
            }
            if (frames.isEmpty()) null else norm(FloatArray(frames[0].size) { i -> frames.sumOf { it[i].toDouble() }.toFloat() })
        } catch (e: Exception) { null } finally { runCatching { r.release() } }
    }

    /* Zero-shot labels, plus tags you gave to near-identical videos, minus anything you rejected */
    private fun suggest(v: Video, e: FloatArray, store: Store): List<String> {
        val never = store.get("aiNever", "").split(',').toSet()
        val logits = labelEmb.map { dot(it, e) * 100f }
        val top = logits.max()
        val ex = logits.map { exp(it - top) }
        val sum = ex.sum()
        val zero = LABELS.indices.sortedByDescending { logits[it] }.filter { ex[it] / sum > 0.12f }.map { LABELS[it] }
        val near = emb.entries.filter { it.key != v.id }.map { it.key to dot(it.value, e) }.filter { it.second > .9f }.sortedByDescending { it.second }.take(5)
        val byId = store.videos.associateBy { it.id }
        val inherited = near.flatMap { byId[it.first]?.tags ?: emptyList() }.groupingBy { it }.eachCount().filter { it.value >= 2 }.keys
        val denied = near.flatMap { byId[it.first]?.aiDeny ?: emptyList() }.toSet() + v.aiDeny
        val learnt = proto.filter { it.key !in v.tags }.map { it.key to dot(it.value, e) }.filter { it.second > .86f }.sortedByDescending { it.second }.take(2).map { it.first }
        return (inherited + knnTags(v, e, store) + learnt + zero).filter { it !in never && it !in denied && it !in v.tags }.distinct().take(3)
    }

    fun indexAll(store: Store) {
        if (!ready || job?.isActive == true) return
        job = scope.launch {
            learn(store)
            val todo = store.videos.filter { it.id !in emb }
            for ((i, v) in todo.withIndex()) {
                ensureActive()
                val e = embedVideo(v) ?: continue
                emb[v.id] = e
                val tags = suggest(v, e, store)
                withContext(Dispatchers.Main) { v.aiTags = tags }
                analyzed = emb.size
                if (i % 10 == 9) { saveEmb(); withContext(Dispatchers.Main) { store.save() } }
            }
            analyzed = emb.size
            saveEmb()
            withContext(Dispatchers.Main) { store.save() }
        }
    }

    /* Your own tags teach the AI: every tag you used on 2+ analyzed videos becomes an average look to match against */
    fun learn(store: Store) {
        learnTaste(store)
        val groups = HashMap<String, MutableList<FloatArray>>()
        store.videos.toList().forEach { v ->
            val e = emb[v.id] ?: return@forEach
            v.tags.forEach { groups.getOrPut(it) { mutableListOf() }.add(e) }
        }
        proto = groups.filter { it.value.size >= 2 }.mapValues { (_, l) -> norm(FloatArray(l[0].size) { i -> l.sumOf { it[i].toDouble() }.toFloat() }) }
    }

    /* The videos you already tagged that look most like this one vote on its tags. Tags you marked Wrong count against. */
    private fun knnTags(v: Video, e: FloatArray, store: Store): List<String> {
        val labeled = store.videos.filter { it.id != v.id && (it.tags.isNotEmpty() || it.aiDeny.isNotEmpty()) }
        if (labeled.size < 2) return emptyList()
        val near = labeled.mapNotNull { o -> emb[o.id]?.let { o to dot(e, it) } }.sortedByDescending { it.second }.take(8)
        if (near.size < 2 || near.first().second < .78f) return emptyList()
        val weight = { s: Float -> Math.pow(s.toDouble(), 12.0) }
        val total = near.sumOf { weight(it.second) }
        val votes = HashMap<String, Double>()
        val seen = HashMap<String, Int>()
        near.forEach { (o, s) ->
            o.tags.forEach { t -> votes[t] = (votes[t] ?: 0.0) + weight(s); seen[t] = (seen[t] ?: 0) + 1 }
            o.aiDeny.forEach { t -> votes[t] = (votes[t] ?: 0.0) - weight(s) * .8 }
        }
        return votes.filter { (t, w) -> w / total >= .45 && (seen[t] ?: 0) >= 2 }.entries.sortedByDescending { it.value }.take(3).map { it.key }
    }

    /* What you like, as a direction in the AI's space: liked videos pull up, hidden and skipped ones push down */
    fun learnTaste(store: Store) {
        val liked = store.videos.filter { it.liked }.mapNotNull { emb[it.id] }
        if (liked.size < 3) { store.aiTaste = emptyMap(); return }
        val pos = norm(mean(liked))
        val bad = store.videos.filter { it.hidden || (it.views > 2 && it.score / it.views < .25) }.mapNotNull { emb[it.id] }
        val neg = if (bad.size >= 3) norm(mean(bad)) else null
        val raw = store.videos.toList().mapNotNull { v -> emb[v.id]?.let { e -> v.id to (dot(e, pos) - .5f * (neg?.let { n -> dot(e, n) } ?: 0f)) } }
        if (raw.isEmpty()) { store.aiTaste = emptyMap(); return }
        val avg = raw.map { it.second }.average().toFloat()
        store.aiTaste = raw.associate { (id, s) -> id to ((s - avg) * 4f).coerceIn(-1f, 1f) }
    }

    private fun mean(l: List<FloatArray>) = FloatArray(l[0].size) { i -> l.sumOf { it[i].toDouble() }.toFloat() / l.size }

    /* Run again after you add tags or answer the AI, so suggestions follow what it just learned */
    fun resuggest(store: Store) {
        if (!ready) return
        scope.launch {
            learn(store)
            for (v in store.videos.toList()) {
                val e = emb[v.id] ?: continue
                val tags = suggest(v, e, store)
                withContext(Dispatchers.Main) { v.aiTags = tags }
            }
            withContext(Dispatchers.Main) { store.save() }
        }
    }

    /* Backups carry the analysis by name and size, so it still matches after a restore on another phone */
    fun exportEmb(store: Store, out: OutputStream) {
        val s = DataOutputStream(out)
        val byId = store.videos.toList().associateBy { it.id }
        val rows = emb.entries.toList().mapNotNull { (id, v) -> byId[id]?.let { Triple(it.name, it.size, v) } }
        s.writeInt(rows.size)
        rows.forEach { (name, size, v) -> s.writeUTF(name); s.writeLong(size); s.writeInt(v.size); v.forEach(s::writeFloat) }
        s.flush()
    }

    fun importEmb(store: Store, input: InputStream): Int {
        if (emb.isEmpty()) readEmb()
        val s = DataInputStream(input)
        var added = 0
        repeat(s.readInt()) {
            val name = s.readUTF()
            val size = s.readLong()
            val v = FloatArray(s.readInt()) { s.readFloat() }
            store.videos.toList().find { it.name == name && it.size == size }?.let { if (it.id !in emb) { emb[it.id] = v; added++ } }
        }
        analyzed = emb.size
        saveEmb()
        return added
    }

    /* The average look of a few photos, used to match them to a song */
    fun embedImages(uris: List<String>): FloatArray? {
        if (!ready) return null
        val vecs = uris.mapNotNull { u ->
            runCatching {
                val src = android.graphics.ImageDecoder.createSource(context.contentResolver, android.net.Uri.parse(u))
                val bmp = android.graphics.ImageDecoder.decodeBitmap(src) { d, info, _ ->
                    val m = maxOf(info.size.width, info.size.height)
                    d.setTargetSampleSize((m / 512).coerceAtLeast(1))
                    d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }
                try { imageEmbed(bmp) } finally { bmp.recycle() }
            }.getOrNull()
        }
        if (vecs.isEmpty()) return null
        return norm(FloatArray(vecs[0].size) { i -> vecs.sumOf { it[i].toDouble() }.toFloat() })
    }

    fun embedText(s: String): FloatArray? = if (ready) runCatching { textEmbed(s) }.getOrNull() else null
    fun similarity(a: FloatArray, b: FloatArray): Float = dot(a, b)

    fun search(query: String, ids: Collection<Long>): Map<Long, Float> {
        val q = textEmbed(query)
        val ranked = emb.filterKeys { it in ids }.map { it.key to dot(it.value, q) }.sortedByDescending { it.second }
        val best = ranked.firstOrNull()?.second ?: return emptyMap()
        return ranked.filter { it.second > .17f && it.second >= best - .07f }.take(60).toMap()
    }

    private fun cachedLabels(): List<FloatArray> {
        val file = File(dir, "labels.bin")
        if (file.exists()) runCatching {
            DataInputStream(file.inputStream().buffered()).use { s -> return List(s.readInt()) { FloatArray(s.readInt()) { s.readFloat() } } }
        }
        val made = LABELS.map { textEmbed("a photo of a " + it.replace('-', ' ')) }
        DataOutputStream(file.outputStream().buffered()).use { s -> s.writeInt(made.size); made.forEach { v -> s.writeInt(v.size); v.forEach(s::writeFloat) } }
        return made
    }

    private fun saveEmb() {
        runCatching {
            DataOutputStream(File(dir, "emb.bin").outputStream().buffered()).use { s ->
                val copy = emb.entries.toList()
                s.writeInt(copy.size)
                copy.forEach { (id, v) -> s.writeLong(id); s.writeInt(v.size); v.forEach(s::writeFloat) }
            }
        }
    }

    private fun readEmb() {
        val file = File(dir, "emb.bin")
        if (!file.exists()) return
        runCatching {
            DataInputStream(file.inputStream().buffered()).use { s ->
                repeat(s.readInt()) { val id = s.readLong(); emb[id] = FloatArray(s.readInt()) { s.readFloat() } }
            }
        }
        analyzed = emb.size
    }
}
