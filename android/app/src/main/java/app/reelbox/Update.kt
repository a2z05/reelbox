package app.reelbox

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class UpdateInfo(val tag: String, val url: String, val megabytes: Long, val notes: String = "")

/* One update, from the question to the install button */
class UpdateUi(val info: UpdateInfo) {
    var phase by mutableIntStateOf(0) // 0 ask, 1 downloading, 2 ready to install, 3 failed
    var done by mutableLongStateOf(0L)
    var total by mutableLongStateOf(info.megabytes * 1_048_576L)
    @Volatile var cancelled = false
    var file: File? = null
    val progress: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/* Looks for a newer release. Nothing is downloaded until the person says yes. */
fun checkUpdate(activity: Activity, quiet: Boolean, say: (String) -> Unit, found: (UpdateInfo) -> Unit) = Thread {
    try {
        val json = JSONObject(URL("https://api.github.com/repos/a2z05/reelbox/releases/latest").readText())
        val current = "v" + activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        if (json.getString("tag_name") == current) {
            if (!quiet) activity.runOnUiThread { say("You have the latest version") }
        } else {
            val asset = json.getJSONArray("assets").getJSONObject(0)
            val info = UpdateInfo(json.getString("tag_name"), asset.getString("browser_download_url"), asset.optLong("size") / 1_048_576, json.optString("body").take(300))
            activity.runOnUiThread { found(info) }
        }
    } catch (e: Exception) {
        if (!quiet) activity.runOnUiThread { say("Update failed. Check your connection.") }
    }
}.start()

fun downloadUpdate(activity: Activity, ui: UpdateUi) {
    ui.phase = 1
    ui.done = 0
    ui.cancelled = false
    Thread {
        try {
            val file = File(activity.cacheDir, "reelbox-update.apk")
            val c = URL(ui.info.url).openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 20000
            if (c.contentLengthLong > 0) ui.total = c.contentLengthLong
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        if (ui.cancelled) throw java.io.IOException("cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        ui.done += n
                    }
                }
            }
            ui.file = file
            ui.phase = 2
        } catch (e: Exception) {
            ui.phase = if (ui.cancelled) 0 else 3
        }
    }.start()
}

/* Hands the downloaded file to Android to install over the current app */
fun installUpdate(activity: Activity, file: File, say: (String) -> Unit) = Thread {
    try {
        val installer = activity.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        installer.openSession(installer.createSession(params)).use { session ->
            file.inputStream().use { input -> session.openWrite("apk", 0, file.length()).use { out -> input.copyTo(out); session.fsync(out) } }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getActivity(activity, 0, Intent(activity, MainActivity::class.java), flags).intentSender)
        }
    } catch (e: Exception) {
        activity.runOnUiThread { say("Install failed") }
    }
}.start()

/* A progress bar that takes the look of the current design: wavy, dotted, gradient or plain */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThemedProgress(progress: Float, modifier: Modifier = Modifier) {
    val d = LocalDesign.current
    val p = progress.coerceIn(0f, 1f)
    val ink = MaterialTheme.colorScheme.onSurface
    when {
        d.dots -> Canvas(modifier.fillMaxWidth().height(14.dp)) {
            val step = 8.dp.toPx()
            val n = (size.width / step).toInt().coerceAtLeast(1)
            for (i in 0 until n) {
                val x = (i + .5f) * step
                drawCircle(ink.copy(alpha = if (x <= size.width * p) 1f else .25f), 3.dp.toPx(), Offset(x, size.height / 2f))
            }
            val head = (size.width * p).coerceIn(5.dp.toPx(), size.width - 5.dp.toPx())
            drawCircle(Color(0xFFD71921), 5.dp.toPx(), Offset(head, size.height / 2f))
        }
        d.expressive -> LinearWavyProgressIndicator(progress = { p }, modifier = modifier.fillMaxWidth())
        d.feed == FeedStyle.Instagram || d.feed == FeedStyle.TikTok -> {
            val colors = if (d.feed == FeedStyle.Instagram) listOf(Color(0xFFFEDA75), Color(0xFFD62976), Color(0xFF4F5BD5)) else listOf(Color(0xFF25F4EE), Color(0xFFFE2C55))
            Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(ink.copy(alpha = .15f))) {
                Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(Brush.horizontalGradient(colors)))
            }
        }
        else -> LinearProgressIndicator(progress = { p }, modifier = modifier.fillMaxWidth())
    }
}

@Composable
fun UpdateDialog(ui: UpdateUi, activity: MainActivity, close: () -> Unit) {
    fun mb(v: Long) = "%.1f".format(v / 1048576.0)
    when (ui.phase) {
        0 -> AlertDialog(close, title = { Text("Update " + ui.info.tag) },
            text = { Text((if (ui.info.megabytes > 0) ui.info.megabytes.toString() + " MB. " else "") + ui.info.notes.ifBlank { "A new version is ready." }) },
            confirmButton = { TextButton({ downloadUpdate(activity, ui) }) { Text("Download") } },
            dismissButton = { TextButton(close) { Text("Not now") } })
        1 -> AlertDialog({}, title = { Text("Downloading " + ui.info.tag) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemedProgress(ui.progress)
                    Text(mb(ui.done) + " of " + mb(ui.total) + " MB", style = MaterialTheme.typography.labelMedium)
                }
            },
            confirmButton = { TextButton({ ui.cancelled = true }) { Text("Cancel") } })
        2 -> AlertDialog(close, title = { Text("Ready to install") },
            text = { Text("Version " + ui.info.tag + " is downloaded. Installing keeps your library.") },
            confirmButton = { TextButton({ ui.file?.let { installUpdate(activity, it, activity::say) }; close() }) { Text("Install") } },
            dismissButton = { TextButton(close) { Text("Later") } })
        else -> AlertDialog(close, title = { Text("Download failed") }, text = { Text("Check your connection and try again.") },
            confirmButton = { TextButton({ downloadUpdate(activity, ui) }) { Text("Retry") } },
            dismissButton = { TextButton(close) { Text("Close") } })
    }
}
