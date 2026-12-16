package app.reelbox

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.ViewTreeObserver
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

/*
 * Startup guard. A crash or a stalled first frame becomes a readable screen instead of a black window.
 * Everything here is plain Android so it keeps working when Compose cannot draw.
 */
object Guard {
    const val KIND = "kind"
    const val TRACE = "trace"
    const val CRASH = "crash"
    const val STALL = "stall"
    const val RESET_KEYS = listOf("design", "mode", "textSize", "color", "reduceMotion", "lock", "secure", "orientation", "background")
    private const val BOOT = "boot.txt"
    private const val LAST = "last-problem.txt"
    private const val STALL_FILE = "stall.txt"
    private var armed = false
    @Volatile private var frameCallback: (() -> Unit)? = null

    /* Called once the first Compose content is live; the draw listener is the primary signal, this backs it up */
    fun frame() { frameCallback?.invoke() }

    private fun header(context: Context): String = buildString {
        append(Date()).append('\n')
        runCatching { append("Reelsbox ").append(context.packageManager.getPackageInfo(context.packageName, 0).versionName).append('\n') }
        append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(") ")
        append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
    }

    /* Any uncaught error is written down and shown on a plain screen in a separate process */
    fun install(context: Context) {
        if (armed) return
        armed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            var shown = false
            runCatching {
                val trace = header(app) + Log.getStackTraceString(error)
                runCatching { File(app.filesDir, LAST).writeText(trace) }
                app.startActivity(Intent(app, ProblemActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra(KIND, CRASH).putExtra(TRACE, trace.take(200_000)))
                shown = true
            }
            if (!shown) previous?.uncaughtException(thread, error)
            runCatching { Process.killProcess(Process.myPid()) }
            Runtime.getRuntime().halt(10)
        }
    }

    /* Remembers that a start began; the first drawn frame clears it. If no frame comes, the main-thread stack is kept. */
    fun watch(activity: MainActivity) {
        val dir = activity.filesDir
        val boot = File(dir, BOOT)
        val stall = File(dir, STALL_FILE)
        runCatching { boot.writeText(header(activity)) }
        val drawn = AtomicBoolean(false)
        val main = Handler(Looper.getMainLooper())
        var note: AlertDialog? = null
        fun ready() {
            if (!drawn.compareAndSet(false, true)) return
            runCatching { boot.delete(); stall.delete() }
            runCatching { note?.dismiss() }
        }
        frameCallback = { ready() }
        runCatching {
            val observer = activity.window.decorView.viewTreeObserver
            val listener = object : ViewTreeObserver.OnDrawListener {
                override fun onDraw() {
                    if (drawn.get()) return
                    ready()
                    main.post { runCatching { observer.removeOnDrawListener(this) } }
                }
            }
            observer.addOnDrawListener(listener)
        }
        Thread {
            runCatching { Thread.sleep(7000) }
            if (drawn.get()) return@Thread
            val writer = StringWriter()
            PrintWriter(writer).use { out -> Looper.getMainLooper().thread.stackTrace.forEach { out.println(it) } }
            val stack = writer.toString()
            runCatching { stall.writeText(header(activity) + "Main thread after 7 seconds without a frame:\n" + stack) }
            /* if the main thread still answers, say what happened instead of leaving a black screen */
            main.post {
                if (drawn.get()) return@post
                runCatching {
                    note = AlertDialog.Builder(activity)
                        .setTitle("Reelsbox is taking too long to start")
                        .setMessage("The screen stayed black. Something in the interface is stuck. Your videos are safe in your library.")
                        .setPositiveButton("Wait") { _, _ -> }
                        .setNeutralButton("Reset look") { _, _ -> activity.resetLook() }
                        .setNegativeButton("Details") { _, _ -> open(activity, STALL, stack) }
                        .show()
                }
            }
        }.apply { isDaemon = true; name = "reelsbox-watch"; start() }
    }

    /* A problem saved by a run that died before it could show anything is offered on the next start */
    fun check(activity: MainActivity) {
        val dir = activity.filesDir
        val last = File(dir, LAST)
        val stall = File(dir, STALL_FILE)
        val boot = File(dir, BOOT)
        runCatching { if (boot.exists()) boot.delete() }
        val report = when {
            stall.exists() -> stall to STALL
            last.exists() -> last to CRASH
            else -> return
        }
        val trace = runCatching { report.first.readText() }.getOrDefault("")
        activity.window.decorView.post {
            if (activity.isFinishing || activity.isDestroyed) return@post
            runCatching {
                AlertDialog.Builder(activity)
                    .setTitle(if (report.second == CRASH) "Reelsbox stopped unexpectedly last time" else "Reelsbox did not start properly last time")
                    .setMessage("You can read the details, copy them, or reset the look. Your videos stay in your library.")
                    .setPositiveButton("Details") { _, _ -> open(activity, report.second, trace) }
                    .setNeutralButton("Reset look") { _, _ -> activity.resetLook() }
                    .setNegativeButton("Close") { _, _ -> runCatching { report.first.delete() } }
                    .show()
            }
        }
    }

    fun open(context: Context, kind: String, trace: String) {
        runCatching {
            context.startActivity(Intent(context, ProblemActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(KIND, kind).putExtra(TRACE, trace.take(200_000)))
        }
    }

    fun clear(context: Context) {
        listOf(BOOT, LAST, STALL_FILE).forEach { runCatching { File(context.filesDir, it).delete() } }
    }

    /* Used from the crash screen, where the app process is already gone: edits the saved settings directly */
    fun resetLookFile(context: Context) {
        runCatching {
            val file = File(context.filesDir, "library.json")
            if (!file.exists()) return@runCatching
            val data = JSONObject(file.readText())
            val settings = data.optJSONObject("settings") ?: JSONObject()
            RESET_KEYS.forEach { settings.remove(it) }
            settings.put("setup", "done")
            data.put("settings", settings)
            file.writeText(data.toString())
        }
    }
}
