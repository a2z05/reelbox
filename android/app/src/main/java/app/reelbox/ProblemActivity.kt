package app.reelbox

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/* Plain-Android screen that replaces the black window after a crash or a stalled start. Runs in its own process. */
class ProblemActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val kind = intent.getStringExtra(Guard.KIND) ?: Guard.CRASH
        val trace = intent.getStringExtra(Guard.TRACE)
            ?: runCatching { File(filesDir, if (kind == Guard.STALL) "stall.txt" else "last-problem.txt").readText() }
                .getOrDefault("No details were saved.")
        runCatching { File(filesDir, "last-problem.txt").delete(); File(filesDir, "stall.txt").delete() }

        val pad = dp(20)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(11, 11, 13))
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = if (kind == Guard.STALL) "Reelsbox didn't start properly" else "Reelsbox hit a problem"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "This screen replaces the black window so you can see what went wrong. Your videos stay in your library."
            setTextColor(Color.rgb(170, 170, 178))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(8), 0, dp(12))
        })
        root.addView(ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            setBackgroundColor(Color.rgb(20, 20, 24))
            addView(TextView(this@ProblemActivity).apply {
                text = trace
                setTextColor(Color.rgb(220, 220, 226))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
                setPadding(dp(12), dp(12), dp(12), dp(12))
            })
        })
        fun button(label: String, click: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { click() }
        }
        val buttons = listOf(
            button("Copy details") {
                runCatching {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Reelsbox problem", trace))
                }
                Toast.makeText(this, "Details copied", Toast.LENGTH_SHORT).show()
            },
            button("Restart Reelsbox") { start(false) },
            button("Reset look and start") { start(true) },
        )
        buttons.forEach { b ->
            root.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        }
        setContentView(root)
    }

    private fun start(reset: Boolean) {
        if (reset) Guard.resetLookFile(this)
        Guard.clear(this)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
