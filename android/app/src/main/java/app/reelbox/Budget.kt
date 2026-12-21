package app.reelbox

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.ConsoleMessage
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebResourceResponse
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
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
import kotlin.math.roundToInt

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

/* TikTok's scripts call WebAuthn objects that this WebView does not have, and stop when they are missing. These stand in for them. */
private val WEB_POLYFILL = """
(function(){
  try {
    if (!window.PublicKeyCredential) {
      var P = function(){};
      P.isUserVerifyingPlatformAuthenticatorAvailable = function(){ return Promise.resolve(false); };
      P.isConditionalMediationAvailable = function(){ return Promise.resolve(false); };
      window.PublicKeyCredential = P;
    }
    if (!navigator.credentials) {
      var no = function(){ return Promise.reject(new DOMException('Not allowed', 'NotAllowedError')); };
      Object.defineProperty(navigator, 'credentials', { value: { get: no, create: no, store: no, preventSilentAccess: function(){ return Promise.resolve(); } } });
    }
  } catch (e) {}
})();
"""
private const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

fun igCookie(): String = CookieManager.getInstance().getCookie(IG).orEmpty()
fun igLoggedIn(): Boolean = "sessionid=" in igCookie()
fun siteCookie(tiktok: Boolean): String = CookieManager.getInstance().getCookie(if (tiktok) "https://www.tiktok.com" else IG).orEmpty()
fun siteLoggedIn(tiktok: Boolean): Boolean = "sessionid=" in siteCookie(tiktok)

class Variant(val url: String, val width: Int, val height: Int, val size: Long = -1) { val short get() = minOf(width, height) }
class Candidate(val id: String, val name: String, val durationSec: Double, val variants: List<Variant>, val photos: List<List<Variant>> = emptyList(), val musicUrl: String = "", val headers: Map<String, String> = emptyMap())

private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)

/* Finds every post that has video files, wherever the response nests it */
private fun medias(o: Any?, out: MutableList<JSONObject>) {
    when (o) {
        is JSONObject -> if ((o.optJSONArray("video_versions") != null && o.has("video_duration")) || o.optJSONArray("carousel_media") != null || (o.optJSONObject("image_versions2") != null && o.optInt("media_type") == 1)) out.add(o) else o.keys().forEach { medias(o.opt(it), out) }
        is JSONArray -> for (i in 0 until o.length()) medias(o.opt(i), out)
    }
}

private fun photoVariants(o: JSONObject): List<Variant> {
    val arr = o.optJSONObject("image_versions2")?.optJSONArray("candidates") ?: return emptyList()
    val out = ArrayList<Variant>()
    for (i in 0 until arr.length()) {
        val c = arr.optJSONObject(i) ?: continue
        val u = c.str("url")
        if (u.isNotEmpty()) out.add(Variant(u, c.optInt("width"), c.optInt("height")))
    }
    return out
}

/*
 Paste links instead of logging in. A TikTok video page carries its own data as JSON inside the HTML, so no script has to run,
 and an Instagram post is looked up by its short code. Everything is read through the data meter.
*/
object Links {
    fun split(text: String): List<String> = Regex("https?://\\S+").findAll(text).map { it.value.trimEnd(')', '.', ',') }.distinct().toList()

    fun fetch(text: String, photos: Boolean, meter: BudgetMeter): List<Candidate> {
        val out = ArrayList<Candidate>()
        for (u in split(text)) {
            try {
                val c = when {
                    u.contains("tiktok.com") -> tiktok(u, meter, photos)
                    u.contains("instagram.com") -> instagram(u, meter, photos)
                    else -> null
                }
                if (c != null) out.add(c)
            } catch (e: BudgetExceeded) {
                throw e
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: Exception) {
            }
        }
        return out
    }

    private fun ttCandidate(item: JSONObject, photos: Boolean, headers: Map<String, String>): Candidate? {
        val key = item.str("id")
        if (key.isEmpty()) return null
        val post = item.optJSONObject("imagePost")
        if (post != null) {
            if (!photos) return null
            val imgs = post.optJSONArray("images") ?: return null
            val sets = ArrayList<List<Variant>>()
            for (k in 0 until imgs.length()) {
                val im = imgs.optJSONObject(k) ?: continue
                val u = im.optJSONObject("imageURL")?.optJSONArray("urlList")?.optString(0).orEmpty()
                if (u.isNotEmpty()) sets.add(listOf(Variant(u, im.optInt("imageWidth"), im.optInt("imageHeight"))))
            }
            if (sets.isEmpty()) return null
            return Candidate("tt_$key", "tt_$key.post", 0.0, emptyList(), sets, item.optJSONObject("music")?.str("playUrl").orEmpty(), headers)
        }
        val v = item.optJSONObject("video") ?: return null
        val variants = ArrayList<Variant>()
        val infos = v.optJSONArray("bitrateInfo")
        if (infos != null) for (k in 0 until infos.length()) {
            val pa = infos.optJSONObject(k)?.optJSONObject("PlayAddr") ?: continue
            val url = pa.optJSONArray("UrlList")?.optString(0).orEmpty()
            if (url.isNotEmpty()) variants.add(Variant(url, pa.optInt("Width"), pa.optInt("Height"), pa.optLong("DataSize", -1)))
        }
        if (variants.isEmpty()) {
            val url = v.str("playAddr").ifEmpty { v.str("downloadAddr") }
            if (url.isNotEmpty()) variants.add(Variant(url, v.optInt("width"), v.optInt("height")))
        }
        if (variants.isEmpty()) return null
        return Candidate("tt_$key", "tt_$key.mp4", v.optDouble("duration", 0.0), variants, emptyList(), "", headers)
    }

    private fun tiktok(url: String, meter: BudgetMeter, photos: Boolean): Candidate? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", DESKTOP_UA)
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            if (c.responseCode != 200) return null
            meter.charge(1500)
            val html = meter.wrap(c.inputStream).use { it.readBytes().decodeToString() }
            val cookies = (c.headerFields["Set-Cookie"] ?: emptyList()).joinToString("; ") { it.substringBefore(';') }
            val data = Regex("<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1) ?: return null
            val found = ArrayList<JSONObject>()
            tiktokItems(JSONObject(data), found)
            val headers = mapOf("Cookie" to cookies, "Referer" to "https://www.tiktok.com/", "User-Agent" to DESKTOP_UA)
            return found.firstNotNullOfOrNull { ttCandidate(it, photos, headers) }
        } finally {
            c.disconnect()
        }
    }

    private fun instagram(url: String, meter: BudgetMeter, photos: Boolean): Candidate? {
        val code = Regex("instagram\\.com/(?:[^/]+/)?(?:reel|reels|p|tv)/([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1) ?: return null
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        var id = java.math.BigInteger.ZERO
        for (ch in code) id = id.multiply(java.math.BigInteger.valueOf(64)).add(java.math.BigInteger.valueOf(alphabet.indexOf(ch).toLong().coerceAtLeast(0)))
        val ig = IgSource(meter)
        return ig.page("Info", "", "", photos, "/api/v1/media/$id/info/").first.firstOrNull()
    }
}

class IgSource(private val meter: BudgetMeter, private val headers: Map<String, String> = emptyMap()) {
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
    fun page(source: String, cursor: String, query: String = "", photos: Boolean = true, path: String? = null): Pair<List<Candidate>, String?> {
        val j = if (path != null) json("$IG$path") else when (source) {
            "Saved" -> json("$IG/api/v1/feed/saved/posts/" + if (cursor.isEmpty()) "" else "?max_id=$cursor")
            "Search" -> json("$IG/api/v1/tags/web_info/?tag_name=" + java.net.URLEncoder.encode(query.trim().trimStart('#').lowercase().replace(" ", ""), "UTF-8"))
            else -> json("$IG/api/v1/clips/discover/", "include_feed_video=true&max_id=$cursor")
        }
        val found = ArrayList<JSONObject>()
        medias(j, found)
        val out = ArrayList<Candidate>()
        for (m in found) {
            if (m.optJSONArray("video_versions") == null) {
                if (!photos) continue
                val key0 = m.str("code").ifEmpty { m.str("pk") }.ifEmpty { m.str("id") }
                val slides = m.optJSONArray("carousel_media")
                val items = ArrayList<JSONObject>()
                if (slides != null) { for (k in 0 until slides.length()) slides.optJSONObject(k)?.let { items.add(it) } } else items.add(m)
                if (key0.isEmpty() || items.any { it.optJSONArray("video_versions") != null }) continue
                val sets = items.map { photoVariants(it) }.filter { it.isNotEmpty() }
                if (sets.isEmpty()) continue
                val song = m.optJSONObject("music_metadata")?.optJSONObject("music_info")?.optJSONObject("music_asset_info")?.str("progressive_download_url").orEmpty()
                out.add(Candidate(key0, "ig_$key0.post", 0.0, emptyList(), sets, song))
                continue
            }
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
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.contentLengthLong
        } catch (e: IOException) { -1L } finally { c.disconnect() }
    }

    /* The sharpest version at or under the wanted quality that still fits what is left */
    fun pick(c: Candidate, target: Int, room: () -> Long): Variant? {
        val ordered = c.variants.sortedByDescending { it.short }
        val tries = ordered.filter { it.short <= target * 11 / 10 }.ifEmpty { ordered.takeLast(1) }.take(3)
        for (v in tries) {
            val real = if (v.size > 0) v.size else size(v.url)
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
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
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

/*
 TikTok signs its own requests with scripts inside its pages. PyTok and TikTok-Api get around that with a desktop browser;
 here the browser is a hidden WebView that stays logged in and sends the requests from inside a real TikTok page.
*/
class TikTokBridge {
    val pending = java.util.concurrent.ConcurrentHashMap<Int, CompletableDeferred<String>>()
    @android.webkit.JavascriptInterface
    fun done(id: Int, text: String) { pending.remove(id)?.complete(text) }
}

private fun tiktokItems(o: Any?, out: MutableList<JSONObject>) {
    when (o) {
        is JSONObject -> {
            val v = o.optJSONObject("video")
            if ((v != null && o.has("id") && (v.has("playAddr") || v.has("bitrateInfo"))) || (o.optJSONObject("imagePost") != null && o.has("id"))) out.add(o) else o.keys().forEach { tiktokItems(o.opt(it), out) }
        }
        is JSONArray -> for (i in 0 until o.length()) tiktokItems(o.opt(i), out)
    }
}

class TikTokSource(private val activity: MainActivity, private val meter: BudgetMeter) {
    private val bridge = TikTokBridge()
    private var web: WebView? = null
    private var counter = 0

    suspend fun open() {
        meter.charge(3_000_000) // the page's own scripts are not counted byte by byte, so a flat amount is reserved
        val loaded = CompletableDeferred<Unit>()
        withContext(Dispatchers.Main) {
            web = WebView(activity).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = chromeUa(activity)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                addJavascriptInterface(bridge, "RB")
                if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) WebViewCompat.addDocumentStartJavaScript(this, WEB_POLYFILL, setOf("*"))
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) { view?.evaluateJavascript(WEB_POLYFILL, null) }
                    override fun onPageFinished(view: WebView?, url: String?) { loaded.complete(Unit) }
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        val u = request?.url?.toString().orEmpty().substringBefore('?').lowercase()
                        val heavy = listOf(".mp4", ".webm", ".m3u8", ".jpg", ".jpeg", ".png", ".webp", ".gif", ".woff", ".woff2", ".ttf", ".svg", ".ico")
                        return if (heavy.any { u.endsWith(it) }) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null
                    }
                }
                loadUrl("https://www.tiktok.com/", mapOf("X-Requested-With" to ""))
            }
        }
        withTimeout(30_000) { loaded.await() }
        delay(3_000)
    }

    private suspend fun get(path: String): String {
        val id = ++counter
        val reply = CompletableDeferred<String>()
        bridge.pending[id] = reply
        val js = "(function(){var x=new XMLHttpRequest();x.open('GET'," + JSONObject.quote(path) + ");x.withCredentials=true;" +
            "x.onload=function(){RB.done(" + id + ",x.responseText)};x.onerror=function(){RB.done(" + id + ",'')};x.send();})();"
        withContext(Dispatchers.Main) { web?.evaluateJavascript(js, null) }
        val text = withTimeout(20_000) { reply.await() }
        meter.charge(text.length + 1500L)
        return text
    }

    suspend fun page(source: String, cursor: String, query: String, photos: Boolean = true): Pair<List<Candidate>, String?> {
        val enc = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        val text = if (source == "TTSearch") get("/api/search/item/full/?aid=1988&keyword=$enc&offset=${cursor.ifEmpty { "0" }}&count=12")
        else get("/api/recommend/item_list/?aid=1988&count=12&from_page=fyp")
        val j = runCatching { JSONObject(text) }.getOrNull() ?: error("TikTok did not answer. Log in again and retry.")
        val found = ArrayList<JSONObject>()
        tiktokItems(j, found)
        val out = ArrayList<Candidate>()
        for (item in found) {
            val post = item.optJSONObject("imagePost")
            if (post != null) {
                if (!photos) continue
                val imgs = post.optJSONArray("images") ?: continue
                val sets = ArrayList<List<Variant>>()
                for (k in 0 until imgs.length()) {
                    val im = imgs.optJSONObject(k) ?: continue
                    val u = im.optJSONObject("imageURL")?.optJSONArray("urlList")?.optString(0).orEmpty()
                    if (u.isNotEmpty()) sets.add(listOf(Variant(u, im.optInt("imageWidth"), im.optInt("imageHeight"))))
                }
                val id0 = item.str("id")
                if (sets.isEmpty() || id0.isEmpty()) continue
                out.add(Candidate("tt_$id0", "tt_$id0.post", 0.0, emptyList(), sets, item.optJSONObject("music")?.str("playUrl").orEmpty()))
                continue
            }
            val v = item.optJSONObject("video") ?: continue
            val variants = ArrayList<Variant>()
            val infos = v.optJSONArray("bitrateInfo")
            if (infos != null) for (k in 0 until infos.length()) {
                val pa = infos.optJSONObject(k)?.optJSONObject("PlayAddr") ?: continue
                val url = pa.optJSONArray("UrlList")?.optString(0).orEmpty()
                if (url.isNotEmpty()) variants.add(Variant(url, pa.optInt("Width"), pa.optInt("Height"), pa.optLong("DataSize", -1)))
            }
            if (variants.isEmpty()) {
                val url = v.str("playAddr").ifEmpty { v.str("downloadAddr") }
                if (url.isNotEmpty()) variants.add(Variant(url, v.optInt("width"), v.optInt("height")))
            }
            val key = item.str("id")
            if (variants.isEmpty() || key.isEmpty()) continue
            out.add(Candidate("tt_$key", "tt_$key.mp4", v.optDouble("duration", 0.0), variants))
        }
        val next = if (source == "TTSearch") (if (j.optBoolean("has_more", false)) j.str("cursor").ifEmpty { null } else null) else "more"
        return out to next
    }

    fun close() { activity.runOnUiThread { web?.destroy(); web = null } }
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
    private var tt: TikTokSource? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun cancel() { job?.cancel() }

    fun start(plan: BudgetPlan, budget: Long, source: String, query: String = "") {
        if (running) return
        running = true; done = 0; total = plan.count; used = 0; limit = budget; status = "Starting"
        job = scope.launch {
            try { withContext(Dispatchers.IO) { run(plan, budget, source, query) } }
            catch (e: CancellationException) { status = "Stopped. $done videos kept." }
            catch (e: BudgetExceeded) { status = "Budget reached. $done videos saved." }
            catch (e: Exception) { status = e.message ?: "Download failed" }
            finally { running = false; tt?.close(); tt = null; activity.keepDownloadAlive(false) }
        }
    }

    private fun photoMime(url: String): Pair<String, String> {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".webp") -> "image/webp" to "webp"
            path.endsWith(".heic") -> "image/heic" to "heic"
            path.endsWith(".png") -> "image/png" to "png"
            else -> "image/jpeg" to "jpg"
        }
    }

    /* Every photo of a post is saved and kept together as one slide post, with the post's own song if it has one */
    private suspend fun savePost(c: Candidate, plan: BudgetPlan, ig: IgSource, meter: BudgetMeter, source: String): Video? {
        val resolver = activity.contentResolver
        val saved = ArrayList<Uri>()
        val base = c.name.removeSuffix(".post")
        var bytes = 0L
        var song = ""
        try {
            for ((i, variants) in c.photos.withIndex()) {
                currentCoroutineContext().ensureActive()
                val v = ig.pick(Candidate(c.id, base, 0.0, variants), plan.heightP) { meter.remaining - 150_000 }
                if (v == null) { saved.forEach { resolver.delete(it, null, null) }; return null }
                val (mime, ext) = photoMime(v.url)
                val values = ContentValues().apply { put("_display_name", "${base}_${i + 1}.$ext"); put("mime_type", mime); put("relative_path", "Pictures/Reelsbox") }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("No storage")
                saved.add(uri)
                bytes += resolver.openOutputStream(uri)!!.use { ig.copy(v.url, it) { used = meter.used } }
            }
            if (c.musicUrl.isNotEmpty()) runCatching {
                val values = ContentValues().apply { put("_display_name", "${base}_song.mp3"); put("mime_type", "audio/mpeg"); put("relative_path", "Music/Reelsbox") }
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: error("No storage")
                try {
                    bytes += resolver.openOutputStream(uri)!!.use { ig.copy(c.musicUrl, it) { used = meter.used } }
                    song = uri.toString()
                } catch (e: Throwable) { resolver.delete(uri, null, null); throw e }
            }.onFailure { if (it is BudgetExceeded || it is CancellationException) throw it }
        } catch (e: Throwable) {
            saved.forEach { resolver.delete(it, null, null) }
            throw e
        }
        val first = c.photos.first().first()
        val post = Video(store.linkId("post:" + c.id), c.name, bytes, System.currentTimeMillis(), source, 0, first.width, first.height, saved.first().toString(), saved.map { it.toString() })
        post.music = if (song.isNotEmpty()) song else activity.music.pick(post.images).orEmpty()
        return post
    }

    private suspend fun run(plan: BudgetPlan, budget: Long, source: String, query: String) {
        val meter = BudgetMeter(budget)
        val tiktok = source.startsWith("TT")
        val web = if (tiktok) TikTokSource(activity, meter).also { tt = it } else null
        val ig = IgSource(meter, if (tiktok) mapOf("Cookie" to siteCookie(true), "Referer" to "https://www.tiktok.com/") else emptyMap())
        if (web != null) { status = "Opening TikTok"; web.open() }
        val seen = HashSet<String>()
        val photos = store.get("bgPhotos", "true") == "true"
        var cursor = ""
        var pages = 0
        status = "Finding videos"
        while (done < plan.count && pages < 6) {
            currentCoroutineContext().ensureActive()
            val (list, next) = if (source == "Links") Pair<List<Candidate>, String?>(Links.fetch(query, photos, meter), null) else (web?.page(source, cursor, query, photos) ?: ig.page(source, cursor, query, photos))
            pages++; used = meter.used
            for (c in list) {
                if (done >= plan.count) break
                currentCoroutineContext().ensureActive()
                if (!seen.add(c.id)) continue
                val dl = if (c.headers.isNotEmpty()) IgSource(meter, c.headers) else ig
                if (c.photos.isNotEmpty()) {
                    if (store.videos.any { it.name == c.name }) continue
                    status = "Downloading ${done + 1} of ${plan.count}"
                    val post = savePost(c, plan, dl, meter, if (tiktok) "TikTok" else "Instagram") ?: continue
                    withContext(Dispatchers.Main) { store.add(listOf(post)) }
                    done++; used = meter.used
                    continue
                }
                if (c.durationSec <= 0.0 || c.durationSec > plan.maxSec) continue
                if (store.videos.any { it.name == c.name }) continue
                val variant = dl.pick(c, plan.heightP) { meter.remaining - 150_000 } ?: continue
                status = "Downloading ${done + 1} of ${plan.count}"
                val resolver = activity.contentResolver
                val values = ContentValues().apply {
                    put("_display_name", c.name); put("mime_type", "video/mp4"); put("relative_path", "Movies/Reelsbox")
                }
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("No storage")
                val copied = try {
                    resolver.openOutputStream(uri)!!.use { dl.copy(variant.url, it) { used = meter.used } }
                } catch (e: Throwable) { resolver.delete(uri, null, null); throw e }
                val video = Video(ContentUris.parseId(uri), c.name, copied, System.currentTimeMillis(), if (tiktok) "TikTok" else "Instagram",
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

/* A slider for quick picks and a text field for any exact number */
@Composable
private fun NumberPick(store: Store, title: String, key: String, default: Int, min: Int, max: Int, unit: String) {
    val value = store.get(key, default.toString()).toIntOrNull() ?: default
    var text by remember(value) { mutableStateOf(value.toString()) }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        OutlinedTextField(text, { t ->
            text = t.filter { it.isDigit() }.take(5)
            text.toIntOrNull()?.takeIf { it >= 1 }?.let { store.set(key, it.toString()) }
        }, Modifier.width(120.dp), singleLine = true, suffix = { if (unit.isNotEmpty()) Text(unit) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
    Slider(value.coerceIn(min, max).toFloat(), { store.set(key, it.roundToInt().toString()) }, valueRange = min.toFloat()..max.toFloat())
}

/* The browser identity WebView would send if it were Chrome: the same version, without the markers that give it away */
fun chromeUa(ctx: android.content.Context): String = WebSettings.getDefaultUserAgent(ctx).replace("; wv", "").replace(" Version/4.0", "")

@Composable
fun LoginDialog(title: String, url: String, done: () -> Unit) {
    var note by remember { mutableStateOf("Loading") }
    var web by remember { mutableStateOf<WebView?>(null) }
    var cookieBox by remember { mutableStateOf(false) }
    var cookie by remember { mutableStateOf("") }
    var scriptError by remember { mutableStateOf("") }
    val failed = remember { mutableStateListOf<String>() }
    val tiktok = url.contains("tiktok")
    var pageText by remember { mutableStateOf("") }
    LaunchedEffect(url) { delay(12_000); if (note == "Loading") note = "Still blank? Tap Reload" + (if (tiktok) ", or use Cookie to paste a session cookie." else ".") }
    LaunchedEffect(url) {
        val site = if (tiktok) "https://www.tiktok.com" else IG
        while (true) {
            delay(1000)
            if ("sessionid=" in CookieManager.getInstance().getCookie(site).orEmpty()) { note = "Logged in"; delay(500); done(); break }
        }
    }
    LaunchedEffect(url) {
        delay(8000)
        web?.evaluateJavascript("(function(){return document.body ? document.body.innerText.slice(0,160) : ''})()") { v -> pageText = v.orEmpty().removeSurrounding("\"").replace("\\n", " ") }
    }
    Dialog(done, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                    TextButton({ note = "Loading"; web?.reload() }) { Text("Reload") }
                    if (tiktok) TextButton({ cookieBox = !cookieBox }) { Text("Cookie") }
                    TextButton(done) { Text("Done") }
                }
                if (cookieBox) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(cookie, { cookie = it }, Modifier.weight(1f), singleLine = true, label = { Text("sessionid value") })
                    TextButton({
                        val v = cookie.trim()
                        if (v.isNotEmpty()) {
                            CookieManager.getInstance().setCookie("https://www.tiktok.com", "sessionid=$v; Domain=.tiktok.com; Path=/; Secure")
                            CookieManager.getInstance().flush()
                            note = "Cookie saved. Tap Done."
                        }
                    }) { Text("Save") }
                }
                if (note.isNotEmpty()) Text(note, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (failed.isNotEmpty()) Text("Could not reach: " + failed.take(3).joinToString(", ") + ". If these are the site's own servers, your network or VPN is blocking them and the page stays white. Use a VPN that covers Reelsbox, then tap Reload.",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (scriptError.isNotEmpty()) Text("Page error: $scriptError", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                if (pageText.isNotBlank() && note != "Logged in") Text("The page says: $pageText", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                AndroidView({ ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.setSupportMultipleWindows(false)
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.userAgentString = if (tiktok) chromeUa(ctx) else UA
                        settings.builtInZoomControls = true
                        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) WebViewCompat.addDocumentStartJavaScript(this, WEB_POLYFILL, setOf("*"))
                        settings.displayZoomControls = false
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(m: ConsoleMessage?): Boolean {
                                if (m?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) scriptError = m.message().take(120)
                                return true
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, u: String?, favicon: android.graphics.Bitmap?) { view?.evaluateJavascript(WEB_POLYFILL, null) }
                            override fun onPageFinished(view: WebView?, u: String?) { note = "" }
                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                if (request?.isForMainFrame == true) note = "Could not load the page (" + (error?.description ?: "error") + "). Check your connection and tap Reload."
                                else request?.url?.host?.let { h -> if (h.isNotEmpty() && h !in failed) failed.add(h) }
                            }
                            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                                if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) note = "The site answered with error " + errorResponse?.statusCode + ". Tap Reload in a minute."
                            }
                        }
                        loadUrl(url, mapOf("X-Requested-With" to ""))
                    }
                }, Modifier.fillMaxSize(), update = { web = it })
            }
        }
    }
}

@Composable
fun BudgetSheet(store: Store, activity: MainActivity, close: () -> Unit) {
    val run = activity.budget
    var login by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var ask by remember { mutableStateOf(false) }
    var keepAsk by remember { mutableStateOf(false) }
    var musicAsk by remember { mutableStateOf(false) }
    var confirmAsk by remember { mutableStateOf(false) }
    val photos = store.get("bgPhotos", "true") == "true"
    fun proceed() { if (photos && store.get("musicFolder", "").isEmpty()) musicAsk = true else keepAsk = true }
    val mb = store.get("bgMb", "100").toInt()
    val count = store.get("bgCount", "20").toInt()
    val quality = store.get("bgQuality", "720").toInt()
    val auto = store.get("bgAuto", "true") == "true"
    val plan = DataBudget.plan(BudgetRequest(mb * 1_048_576L, count, quality, store.get("bgSec", "30").toInt(), DataBudget.order(store.get("bgFirst", "Quality"))))
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val source = store.get("bgSource", "Reels")
    val query = store.get("bgQuery", "")
    val needsQuery = source == "Search" || source == "TTSearch"
    val links = store.get("bgLinks", "")
    val ready = if (source == "Links") Links.split(links).isNotEmpty() else (!needsQuery || query.isNotBlank())
    val tiktok = source.startsWith("TT")
    val site = if (tiktok) "TikTok" else "Instagram"
    val loggedIn = remember(tiktok, tick) { siteLoggedIn(tiktok) }
    fun start() = run.start(plan, mb * 1_048_576L, source, if (source == "Links") links else query)
    fun go(alive: Boolean) { keepAsk = false; if (alive) activity.keepDownloadAlive(true); start() }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { go(true) }

    GlassSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(4.dp)) {
            Text("Data budget", style = MaterialTheme.typography.titleLarge)
            Text("Download Instagram or TikTok videos without going over your data limit.", color = dim, style = MaterialTheme.typography.bodyMedium)
            ListItem({ Text(if (loggedIn) "$site connected" else "$site not connected") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = { Text(if (loggedIn) "Signed in inside this app" else if (tiktok) "Log in, or try without an account" else "Log in to use your own feed") },
                trailingContent = {
                    TextButton({
                        if (loggedIn) { CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush(); tick++ }
                        else login = true
                    }) { Text(if (loggedIn) "Log out" else "Log in") }
                })
            Choices(store, "From", "bgSource", listOf("Links", "Reels", "Saved", "Search", "TT", "TTSearch"), "Reels") { when (it) { "Links" -> "Paste links"; "Reels" -> "Instagram reels"; "Saved" -> "Instagram saved"; "Search" -> "Instagram hashtag"; "TT" -> "TikTok for you"; else -> "TikTok search" } }
            if (source == "Links") {
                Text("No login needed. Works with public TikTok and Instagram posts, including photo posts.", color = dim, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(links, { store.set("bgLinks", it) }, Modifier.fillMaxWidth().padding(top = 4.dp), minLines = 3, label = { Text("Links, one per line") })
                TextButton({
                    val clip = activity.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                    if (clip.isNotEmpty()) store.set("bgLinks", (links + "\n" + clip).trim())
                }) { Text("Paste from clipboard") }
            }
            if (tiktok && source != "Links") Text("TikTok loads its page first, which reserves about 3 MB of your limit.", color = dim, style = MaterialTheme.typography.bodySmall)
            if (needsQuery) OutlinedTextField(query, { store.set("bgQuery", it.take(40)) }, Modifier.fillMaxWidth().padding(top = 4.dp), singleLine = true, label = { Text(if (source == "Search") "Hashtag to search" else "Search TikTok") }, prefix = { if (source == "Search") Text("#") })
            NumberPick(store, "Data limit", "bgMb", 100, 10, 1000, "MB")
            NumberPick(store, "Videos", "bgCount", 20, 1, 100, "")
            Choices(store, "Quality", "bgQuality", listOf("240", "360", "480", "720", "1080"), "720") { "${it}p" }
            NumberPick(store, "Longest video", "bgSec", 30, 5, 180, "s")
            ListItem({ Text("Adjust automatically") }, Modifier.clickable { store.set("bgAuto", (!auto).toString()) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = { Text(if (auto) "Lowers quality, length or count to fit" else "Ask me first. Never goes over the limit.") },
                trailingContent = { Switch(auto, { store.set("bgAuto", it.toString()) }) })
            if (auto) Choices(store, "Lower this first", "bgFirst", listOf("Quality", "Length", "Count"), "Quality")
            ListItem({ Text("Include photo posts") }, Modifier.clickable { store.set("bgPhotos", (!photos).toString()) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = { Text("Photo carousels and slideshows stay together as one slide post with music") },
                trailingContent = { Switch(photos, { store.set("bgPhotos", it.toString()) }) })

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
                ThemedProgress(progress())
                Text("${"%.1f".format(run.used / 1048576.0)} of ${run.limit / 1_048_576} MB, ${run.done} of ${run.total} videos", color = dim, style = MaterialTheme.typography.labelMedium)
            }
            Cta(if (run.running) "Downloading" else "Download", { if (!auto && !plan.fitsAsRequested) ask = true else confirmAsk = true },
                Modifier.fillMaxWidth().padding(top = 8.dp), enabled = (loggedIn || tiktok || source == "Links") && ready && !run.running && plan.fitsBudget)
            if (run.running) OutlinedButton({ run.cancel() }, Modifier.fillMaxWidth()) { Text("Stop") }
        }
    }
    if (login) LoginDialog("Log in to $site", if (tiktok) "https://www.tiktok.com/login/phone-or-email/email" else "$IG/accounts/login/") { login = false; CookieManager.getInstance().flush(); tick++ }
    if (ask) AlertDialog({ ask = false }, title = { Text("Over the limit as set") },
        text = { Text("$mb MB is not enough for $count videos at ${quality}p. Use ${plan.count} videos at ${plan.heightP}p, up to ${plan.maxSec} s?") },
        confirmButton = { TextButton({ ask = false; confirmAsk = true }) { Text("Use this plan") } },
        dismissButton = { TextButton({ ask = false }) { Text("Change settings") } })
    if (confirmAsk) AlertDialog({ confirmAsk = false }, title = { Text("Start the download?") },
        text = { Text("Up to ${plan.count} ${if (photos) "videos or photo posts" else "videos"} at ${plan.heightP}p, about ${plan.estBytes / 1_048_576} MB of your $mb MB limit, from $site. It stops by itself at the limit.") },
        confirmButton = { TextButton({ confirmAsk = false; proceed() }) { Text("Download") } },
        dismissButton = { TextButton({ confirmAsk = false }) { Text("Cancel") } })
    if (musicAsk) AlertDialog({ musicAsk = false }, title = { Text("Music for photo posts") },
        text = { Text("Photo posts play as slides with a song. Choose a folder with your music and posts without music get a random song, matched to the photos by the AI.") },
        confirmButton = { TextButton({ musicAsk = false; activity.musicPicker.launch(null) }) { Text("Choose folder") } },
        dismissButton = { TextButton({ musicAsk = false; keepAsk = true }) { Text("Without music") } })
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
