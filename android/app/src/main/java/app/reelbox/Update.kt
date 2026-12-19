package app.reelbox

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.net.URL

class UpdateInfo(val tag: String, val url: String, val megabytes: Long)

/* Looks for a newer release. Nothing is downloaded until the person says yes. */
fun checkUpdate(activity: Activity, quiet: Boolean, say: (String) -> Unit, found: (UpdateInfo) -> Unit) = Thread {
    try {
        val json = JSONObject(URL("https://api.github.com/repos/a2z05/reelbox/releases/latest").readText())
        val current = "v" + activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        if (json.getString("tag_name") == current) {
            if (!quiet) activity.runOnUiThread { say("You have the latest version") }
        } else {
            val asset = json.getJSONArray("assets").getJSONObject(0)
            val info = UpdateInfo(json.getString("tag_name"), asset.getString("browser_download_url"), asset.optLong("size") / 1_048_576)
            activity.runOnUiThread { found(info) }
        }
    } catch (e: Exception) {
        if (!quiet) activity.runOnUiThread { say("Update failed. Check your connection.") }
    }
}.start()

/* Downloads the release the person agreed to and hands it to Android to install */
fun installUpdate(activity: Activity, info: UpdateInfo, say: (String) -> Unit) = Thread {
    fun tell(m: String) = activity.runOnUiThread { say(m) }
    try {
        tell("Downloading update")
        val installer = activity.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        installer.openSession(installer.createSession(params)).use { session ->
            URL(info.url).openStream().use { input ->
                session.openWrite("apk", 0, -1).use { out -> input.copyTo(out); session.fsync(out) }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getActivity(activity, 0, Intent(activity, MainActivity::class.java), flags).intentSender)
        }
    } catch (e: Exception) {
        tell("Update failed. Check your connection.")
    }
}.start()
