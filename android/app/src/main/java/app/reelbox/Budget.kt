package app.reelbox

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.ContentValues
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/* ---------- Planner: how many videos, how sharp, how long, inside a data budget ---------- */

enum class Lever { QUALITY, DURATION, COUNT }

class BudgetRequest(
    val budgetBytes: Long, val count: Int, val heightP: Int, val maxSec: Int,
    val order: List<Lever> = listOf(Lever.QUALITY, Lever.DURATION, Lever.COUNT),
    val minHeightP: Int = 240, val minSec: Int = 8, val minCount: Int = 1,
    val reservePct: Double = 0.10,
)

class BudgetPlan(
    val count: Int, val heightP: Int, val maxSec: Int, val estBytes: Long,
    val fitsAsRequested: Boolean, val fitsBudget: Boolean, val changes: List<String>,
)

object DataBudget {
    private val LADDER = listOf(1080, 720, 540, 480, 360, 240)

    /* Rough kbps for short vertical video. Real sizes replace these once a video is probed. */
    fun kbps(h: Int) = when {
        h >= 1080 -> 4500; h >= 720 -> 2500; h >= 540 -> 1500
        h >= 480 -> 1100; h >= 360 -> 700; else -> 400
    }

    /* Worst case: every video is exactly maxSec long. */
    fun estimate(count: Int, heightP: Int, maxSec: Int): Long = count.toLong() * maxSec * kbps(heightP) * 125L

    fun order(first: String): List<Lever> {
        val f = when (first) { "Length" -> Lever.DURATION; "Count" -> Lever.COUNT; else -> Lever.QUALITY }
        return listOf(f) + listOf(Lever.QUALITY, Lever.DURATION, Lever.COUNT).filter { it != f }
    }

    fun plan(r: BudgetRequest): BudgetPlan {
        val usable = (r.budgetBytes * (1 - r.reservePct)).toLong()
        var c = r.count; var h = r.heightP; var s = r.maxSec
        val fitsAsRequested = estimate(c, h, s) <= usable
        val changes = mutableListOf<String>()
        outer@ while (estimate(c, h, s) > usable) {
            for (lever in r.order) {
                when (lever) {
                    Lever.QUALITY -> {
                        val next = LADDER.firstOrNull { it < h && it >= r.minHeightP }
                        if (next != null) { h = next; changes += "quality ${h}p"; continue@outer }
                    }
                    Lever.DURATION -> if (s > r.minSec) {
                        s = maxOf(r.minSec, (s * 0.75).toInt()); changes += "length ${s} s"; continue@outer
                    }
                    Lever.COUNT -> if (c > r.minCount) {
                        c -= 1; changes += "count $c"; continue@outer
                    }
                }
            }
            break
        }
        val est = estimate(c, h, s)
        return BudgetPlan(c, h, s, est, fitsAsRequested, est <= usable, changes)
    }
}

/* ---------- Hard cap: every byte read from the network goes through this ---------- */

class BudgetExceeded : IOException("Data budget reached")

class BudgetMeter(val limit: Long) {
    @Volatile var used = 0L
        private set
    val remaining get() = limit - used

    @Synchronized fun charge(n: Long) {
        used += n
        if (used > limit) throw BudgetExceeded()
    }

    /* Never reads past the limit, so a stream stops exactly at the budget */
    fun wrap(src: InputStream): InputStream = object : FilterInputStream(src) {
        override fun read(): Int {
            if (remaining <= 0) throw BudgetExceeded()
            return super.read().also { if (it >= 0) charge(1) }
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val room = remaining
            if (room <= 0) throw BudgetExceeded()
            val n = super.read(b, off, minOf(len.toLong(), room).toInt())
            if (n > 0) charge(n.toLong())
            return n
        }
    }
}

/* ---------- Instagram (uses the session from the in-app login) ---------- */

private const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
private const val IG = "https://www.instagram.com"

fun igCookie(): String = CookieManager.getInstance().getCookie(IG).orEmpty()
fun igLoggedIn(): Boolean = "sessionid=" in igCookie()

class Variant(val url: String, val width: Int, val height: Int) { val short get() = minOf(width, height) }
class Candidate(val id: String, val name: String, val durationSec: Double, val variants: List<Variant>)

private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)

class IgSource(private val meter: BudgetMeter) {
    private val cookie = igCookie()
    private val csrf = Regex("csrftoken=([^;]+)").find(cookie)?.groupValues?.get(1).orEmpty()

    private fun json(url: String, post: String? = null): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 20000
            c.setRequestProperty("Cookie", cookie)
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("X-IG-App-ID", "936619743392459")
            c.setRequestProperty("X-CSRFToken", csrf)
            c.setRequestProperty("X-Requested-With", "XMLHttpRequest")
            c.setRequestProperty("Referer", "$IG/")
            if (post != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write(post.toByteArray()) }
            }
            check(c.responseCode == 200) { "Instagram refused (${c.responseCode}). Try logging in again." }
            meter.charge(1500)
            return JSONObject(meter.wrap(c.inputStream).use { it.readBytes().decodeToString() })
        } finally { c.disconnect() }
    }

    /* One page of videos plus the cursor for the next page (null when there is no more) */
    fun page(source: String, cursor: String): Pair<List<Candidate>, String?> {
        val j = if (source == "Saved") json("$IG/api/v1/feed/saved/posts/" + if (cursor.isEmpty()) "" else "?max_id=$cursor")
        else json("$IG/api/v1/clips/discover/", "include_feed_video=true&max_id=$cursor")
        val items = j.optJSONArray("items") ?: JSONArray()
        val out = ArrayList<Candidate>()
        for (i in 0 until items.length()) {
            val row = items.optJSONObject(i) ?: continue
            val m = row.optJSONObject("media") ?: row
            val vv = m.optJSONArray("video_versions") ?: continue
            val variants = ArrayList<Variant>()
            for (k in 0 until vv.length()) {
                val o = vv.optJSONObject(k) ?: continue
                val u = o.str("url")
                if (u.isNotEmpty()) variants.add(Variant(u, o.optInt("width"), o.optInt("height")))
            }
            val key = m.str("code").ifEmpty { m.str("pk") }.ifEmpty { m.str("id") }
            if (variants.isEmpty() || key.isEmpty()) continue
            out.add(Candidate(key, "ig_$key.mp4", m.optDouble("video_duration", 0.0), variants))
        }
        val next = j.str("next_max_id").ifEmpty { j.optJSONObject("paging_info")?.str("max_id").orEmpty() }
        val more = j.optBoolean("more_available", next.isNotEmpty())
        return out to (if (more && next.isNotEmpty()) next else null)
    }

    /* Size without downloading: a HEAD request, billed as about 1 KB of headers */
    private fun size(url: String): Long {
        meter.charge(1200)
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "HEAD"; c.connectTimeout = 10000; c.readTimeout = 10000
            c.setRequestProperty("User-Agent", UA)
            c.contentLengthLong
        } catch (e: IOException) { -1L } finally { c.disconnect() }
    }

    /* The sharpest version at or under the wanted quality that still fits what is left */
    fun pick(c: Candidate, target: Int, room: () -> Long): Variant? {
        val ordered = c.variants.sortedByDescending { it.short }
        val tries = ordered.filter { it.short <= target * 11 / 10 }.ifEmpty { ordered.takeLast(1) }.take(3)
        for (v in tries) {
            val real = size(v.url)
            val est = if (real > 0) real else (c.durationSec * DataBudget.kbps(v.short) * 125 * 1.2).toLong()
            if (est <= room()) return v
        }
        return null
    }

    suspend fun copy(url: String, out: OutputStream, progress: () -> Unit): Long {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 20000
            c.setRequestProperty("User-Agent", UA)
            check(c.responseCode == 200) { "Download failed (${c.responseCode})" }
            meter.charge(1500)
            var total = 0L
            meter.wrap(c.inputStream).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n); total += n; progress()
                }
            }
            return total
        } finally { c.disconnect() }
    }
}

/* ---------- Runner: keeps going when the sheet is closed ---------- */

class BudgetRunner(private val activity: MainActivity, private val store: Store) {
    var running by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var used by mutableLongStateOf(0L)
        private set
    var limit by mutableLongStateOf(0L)
        private set
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun cancel() { job?.cancel() }

    fun start(plan: BudgetPlan, budget: Long, source: String) {
        if (running) return
        running = true; done = 0; total = plan.count; used = 0; limit = budget; status = "Starting"
        job = scope.launch {
            try { withContext(Dispatchers.IO) { run(plan, budget, source) } }
            catch (e: CancellationException) { status = "Stopped. $done videos kept." }
            catch (e: BudgetExceeded) { status = "Budget reached. $done videos saved." }
            catch (e: Exception) { status = e.message ?: "Download failed" }
            finally { running = false; activity.keepDownloadAlive(false) }
        }
    }

    private suspend fun run(plan: BudgetPlan, budget: Long, source: String) {
        val meter = BudgetMeter(budget)
        val ig = IgSource(meter)
        val seen = HashSet<String>()
        var cursor = ""
        var pages = 0
        status = "Finding videos"
        while (done < plan.count && pages < 6) {
            currentCoroutineContext().ensureActive()
            val (list, next) = ig.page(source, cursor)
            pages++; used = meter.used
            for (c in list) {
                if (done >= plan.count) break
                currentCoroutineContext().ensureActive()
                if (!seen.add(c.id) || c.durationSec <= 0.0 || c.durationSec > plan.maxSec) continue
                if (store.videos.any { it.name == c.name }) continue
                val variant = ig.pick(c, plan.heightP) { meter.remaining - 150_000 } ?: continue
                status = "Downloading ${done + 1} of ${plan.count}"
                val resolver = activity.contentResolver
                val values = ContentValues().apply {
                    put("_display_name", c.name); put("mime_type", "video/mp4"); put("relative_path", "Movies/Reelsbox")
                }
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("No storage")
                val copied = try {
                    resolver.openOutputStream(uri)!!.use { ig.copy(variant.url, it) { used = meter.used } }
                } catch (e: Throwable) { resolver.delete(uri, null, null); throw e }
                val video = Video(ContentUris.parseId(uri), c.name, copied, System.currentTimeMillis(), "Instagram",
                    (c.durationSec * 1000).toLong(), variant.width, variant.height)
                withContext(Dispatchers.Main) { store.add(listOf(video)) }
                done++; used = meter.used
            }
            cursor = next ?: break
        }
        used = meter.used
        status = if (done == 0) "Nothing fit. Raise the budget or lower the quality."
        else "Done. $done videos, ${"%.1f".format(meter.used / 1048576.0)} MB used."
    }
}

/* ---------- UI: built from the active design's colors, shapes and type ---------- */

@Composable
private fun Choices(store: Store, title: String, key: String, options: List<String>, default: String, label: (String) -> String = { it }) {
    val current = store.get(key, default)
    Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options.size) { i -> FilterTag(current == options[i], label(options[i])) { store.set(key, options[i]) } }
    }
}

@Composable
fun LoginDialog(done: () -> Unit) {
    Dialog(done, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Log in to Instagram", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                    TextButton(done) { Text("Done") }
                }
                AndroidView({ ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl("$IG/accounts/login/")
                    }
                }, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
fun BudgetSheet(store: Store, activity: MainActivity, close: () -> Unit) {
    val run = activity.budget
    var login by remember { mutableStateOf(false) }
    var loggedIn by remember { mutableStateOf(igLoggedIn()) }
    var ask by remember { mutableStateOf(false) }
    var keepAsk by remember { mutableStateOf(false) }
    val mb = store.get("bgMb", "100").toInt()
    val count = store.get("bgCount", "20").toInt()
    val quality = store.get("bgQuality", "720").toInt()
    val auto = store.get("bgAuto", "true") == "true"
    val plan = DataBudget.plan(BudgetRequest(mb * 1_048_576L, count, quality, store.get("bgSec", "30").toInt(), DataBudget.order(store.get("bgFirst", "Quality"))))
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    fun start() = run.start(plan, mb * 1_048_576L, store.get("bgSource", "Reels"))
    fun go(alive: Boolean) { keepAsk = false; if (alive) activity.keepDownloadAlive(true); start() }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { go(true) }

    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(4.dp)) {
            Text("Data budget", style = MaterialTheme.typography.titleLarge)
            Text("Download Instagram videos without going over your data limit.", color = dim, style = MaterialTheme.typography.bodyMedium)
            ListItem({ Text(if (loggedIn) "Instagram connected" else "Instagram not connected") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = { Text(if (loggedIn) "Signed in inside this app" else "Log in to use your own feed") },
                trailingContent = {
                    TextButton({
                        if (loggedIn) { CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush(); loggedIn = false }
                        else login = true
                    }) { Text(if (loggedIn) "Log out" else "Log in") }
                })
            Choices(store, "From", "bgSource", listOf("Reels", "Saved"), "Reels") { if (it == "Reels") "Reels feed" else "Saved posts" }
            Choices(store, "Data limit", "bgMb", listOf("25", "50", "100", "250", "500", "1000"), "100") { "$it MB" }
            Choices(store, "Videos", "bgCount", listOf("5", "10", "20", "30", "50"), "20")
            Choices(store, "Quality", "bgQuality", listOf("240", "360", "480", "720", "1080"), "720") { "${it}p" }
            Choices(store, "Longest video", "bgSec", listOf("15", "30", "60", "90"), "30") { "$it s" }
            ListItem({ Text("Adjust automatically") }, Modifier.clickable { store.set("bgAuto", (!auto).toString()) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = { Text(if (auto) "Lowers quality, length or count to fit" else "Ask me first. Never goes over the limit.") },
                trailingContent = { Switch(auto, { store.set("bgAuto", it.toString()) }) })
            if (auto) Choices(store, "Lower this first", "bgFirst", listOf("Quality", "Length", "Count"), "Quality")

            Surface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(2.dp)) {
                    Text("${plan.count} videos, ${plan.heightP}p, up to ${plan.maxSec} s", style = MaterialTheme.typography.titleMedium)
                    Text("About ${plan.estBytes / 1_048_576} MB of $mb MB", color = dim, style = MaterialTheme.typography.bodyMedium)
                    if (!plan.fitsBudget) Text("Too small even at the lowest settings. Raise the limit.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    else if (!plan.fitsAsRequested) Text((if (auto) "Adjusted: " else "Doesn't fit as set. Suggested: ") + plan.changes.joinToString(", "), color = dim, style = MaterialTheme.typography.bodySmall)
                }
            }

            if (run.running || run.status.isNotEmpty()) Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(6.dp)) {
                Text(run.status, style = MaterialTheme.typography.bodyMedium)
                val progress = { if (run.limit > 0) (run.used.toFloat() / run.limit).coerceIn(0f, 1f) else 0f }
                if (LocalDesign.current.expressive) LinearWavyProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                Text("${"%.1f".format(run.used / 1048576.0)} of ${run.limit / 1_048_576} MB, ${run.done} of ${run.total} videos", color = dim, style = MaterialTheme.typography.labelMedium)
            }
            Cta(if (run.running) "Downloading" else "Download", { if (!auto && !plan.fitsAsRequested) ask = true else keepAsk = true },
                Modifier.fillMaxWidth().padding(top = 8.dp), enabled = loggedIn && !run.running && plan.fitsBudget)
            if (run.running) OutlinedButton({ run.cancel() }, Modifier.fillMaxWidth()) { Text("Stop") }
        }
    }
    if (login) LoginDialog { login = false; CookieManager.getInstance().flush(); loggedIn = igLoggedIn() }
    if (ask) AlertDialog({ ask = false }, title = { Text("Over the limit as set") },
        text = { Text("$mb MB is not enough for $count videos at ${quality}p. Use ${plan.count} videos at ${plan.heightP}p, up to ${plan.maxSec} s?") },
        confirmButton = { TextButton({ ask = false; keepAsk = true }) { Text("Use this plan") } },
        dismissButton = { TextButton({ ask = false }) { Text("Change settings") } })
    if (keepAsk) AlertDialog({ keepAsk = false }, title = { Text("Keep Reelsbox awake?") },
        text = { Text("Android can pause downloads when the app goes to the background. Keep it alive with a small notification until the download finishes?") },
        confirmButton = {
            TextButton({
                if (Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                else go(true)
            }) { Text("Keep alive") }
        },
        dismissButton = { TextButton({ go(false) }) { Text("Not now") } })
}
