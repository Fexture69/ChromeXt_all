package org.matrix.chromext

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.widget.*
import org.matrix.chromext.utils.LogRecorder

class DiagnosticsActivity : HubActivity() {
  private lateinit var status: TextView
  private lateinit var logText: TextView
  private var generation = 0

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    title = "ScriptHub diagnostics"
    val root = column()
    val body = column().apply { setPadding(dp(16),dp(4),dp(16),dp(10)) }
    val bar = row()
    bar.addView(tool("back","Back") { finish() })
    bar.addView(label("ScriptHub  " + BuildConfig.VERSION_NAME + " · " + BuildConfig.VERSION_CODE,14f),weight())
    bar.addView(tool("refresh","Refresh module log") { refreshLogs() })
    bar.addView(tool("upload","Share log") { shareLogs() })
    body.addView(bar,full())
    val compact = resources.configuration.screenHeightDp < 500
    val titleRow = row()
    titleRow.addView(label("Diagnostics",if (compact) 21f else 32f,true),weight())
    titleRow.addView(action("Delete") { deleteLogs() }.apply {
      setTextColor(destructive)
      background = touch(Color.TRANSPARENT)
    },LinearLayout.LayoutParams(-2,-2))
    body.addView(titleRow,full(if (compact) 0 else 6,4))
    status = label("",14f).apply { setTextColor(muted) }
    body.addView(status,full(0,if (compact) 6 else 14))
    val scroll = ScrollView(this).apply {
      background = panel(surface,18)
      clipToOutline = true
      isFillViewport = true
    }
    logText = TextView(this).apply {
      typeface = Typeface.MONOSPACE
      textSize = 13f
      setTextColor(ink)
      setTextIsSelectable(true)
      setLineSpacing(dp(3).toFloat(),1f)
      setPadding(dp(15),dp(14),dp(15),dp(14))
      hint = "No logs yet. Open a selected browser, then refresh."
      setHintTextColor(muted)
    }
    scroll.addView(logText)
    body.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
    val actions = row()
    actions.addView(action("Root read") { refreshLogs(true) },weight().apply { marginEnd = dp(5) })
    actions.addView(action("Copy compatibility log") { copyReport() }.apply {
      setTextColor(Color.WHITE)
      background = touch(primaryFill)
    },weight().apply { marginStart = dp(5) })
    body.addView(actions,full(if (compact) 6 else 12))
    root.addView(body,LinearLayout.LayoutParams(-1,-1))
    mount(root)
    refreshLogs()
  }

  private fun copyReport() {
    val report = "Android " + Build.VERSION.RELEASE + " / SDK " + Build.VERSION.SDK_INT +
        "\nModule " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ") " +
        BuildConfig.BUILD_TYPE + "\n" + logText.text
    val result = runCatching {
      getSystemService(android.content.ClipboardManager::class.java)
          .setPrimaryClip(android.content.ClipData.newPlainText("Browser compatibility log",report))
    }
    Toast.makeText(this, if (result.isSuccess) "Compatibility log copied" else "Copy failed; select part of the log",
        Toast.LENGTH_SHORT).show()
  }

  private fun refreshLogs(rootMode: Boolean = false) {
    val token=++generation
    status.text = if (rootMode) "Reading root log…" else "Reading module log…"
    Thread {
      val result = if (rootMode) LogRecorder.readRoot(this) else LogRecorder.read(this)
      runOnUiThread {
        if (token != generation || isDestroyed) return@runOnUiThread
        logText.text = result
        val source = if (rootMode) "Root read" else "Module log"
        val time = android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date())
        status.text = "$source  ·  $time  ·  " + (if (result.isBlank()) "No entries" else "Refreshed")
      }
    }.start()
  }

  private fun deleteLogs() {
    android.app.AlertDialog.Builder(this,R.style.ScriptHubDialog)
      .setTitle("Delete module log")
      .setMessage("Delete the log history stored by this module. New entries keep appearing. Other modules and system logs are untouched; Root read may still show older raw entries.")
      .setNegativeButton("Cancel", null)
      .setPositiveButton("Delete") { _, _ ->
        val token=++generation
        status.text = "Clearing log history…"
        Thread {
          val ok = LogRecorder.clear(this)
          runOnUiThread {
            if (token != generation || isDestroyed) return@runOnUiThread
            if (ok) logText.text = ""
            status.text = if (ok) "Log history cleared" else "Clear failed; try again"
          }
        }.start()
      }.show()
  }

  private fun shareLogs() {
    startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_SUBJECT, "ScriptHub browser compatibility log")
          putExtra(Intent.EXTRA_TEXT, logText.text.toString().takeLast(200000))
        },
        "Share diagnostics",
    ))
  }
}
