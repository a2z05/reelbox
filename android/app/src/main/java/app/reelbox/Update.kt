package app.reelbox

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.net.URL

/* Downloads the newest GitHub release and hands it to Android to install */
fun update(activity: Activity, quiet: Boolean, say: (String) -> Unit) = Thread {
    fun tell(m: String) = activity.runOnUiThread { say(m) }
    try {
        val json = JSONObject(URL("https://api.github.com/repos/a2z05/reelbox/releases/latest").readText())
        val tag = json.getString("tag_name")
        /* v6.N maps to versionCode N. Only a strictly newer release is installed, so a renamed or
           mismatched tag can never make every launch download and reinstall in a loop. */
        val latest = tag.removePrefix("v").substringAfterLast('.').toLongOrNull()
        val current = activity.packageManager.getPackageInfo(activity.packageName, 0).longVersionCode
        if (latest == null || latest <= current) {
            if (!quiet) tell("You have the latest version")
        } else {
            tell("Downloading update")
            val url = json.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
            val installer = activity.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            installer.openSession(installer.createSession(params)).use { session ->
                URL(url).openStream().use { input ->
                    session.openWrite("apk", 0, -1).use { out -> input.copyTo(out); session.fsync(out) }
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getActivity(activity, 0, Intent(activity, MainActivity::class.java), flags).intentSender)
            }
        }
    } catch (e: Exception) {
        if (!quiet) tell("Update failed. Check your connection.")
    }
}.start()
