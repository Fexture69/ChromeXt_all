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
    title = "ScriptHub 诊断日志"
    val root = column()
    val body = column().apply { setPadding(dp(16),dp(4),dp(16),dp(10)) }
    val bar = row()
    bar.addView(tool("back","返回") { finish() })
    bar.addView(label("ScriptHub  " + BuildConfig.VERSION_NAME + " · " + BuildConfig.VERSION_CODE,14f),weight())
    bar.addView(tool("refresh","刷新模块日志") { refreshLogs() })
    bar.addView(tool("upload","分享日志") { shareLogs() })
    body.addView(bar,full())
    val compact = resources.configuration.screenHeightDp < 500
    val titleRow = row()
    titleRow.addView(label("诊断日志",if (compact) 21f else 32f,true),weight())
    titleRow.addView(action("删除") { deleteLogs() }.apply {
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
      hint = "暂无日志，打开已勾选的浏览器后刷新。"
      setHintTextColor(muted)
    }
    scroll.addView(logText)
    body.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
    val actions = row()
    actions.addView(action("Root 读取") { refreshLogs(true) },weight().apply { marginEnd = dp(5) })
    actions.addView(action("复制适配日志") { copyReport() }.apply {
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
          .setPrimaryClip(android.content.ClipData.newPlainText("浏览器适配日志",report))
    }
    Toast.makeText(this, if (result.isSuccess) "适配日志已复制" else "复制失败，请选择部分日志复制",
        Toast.LENGTH_SHORT).show()
  }

  private fun refreshLogs(rootMode: Boolean = false) {
    val token=++generation
    status.text = if (rootMode) "正在读取 Root 日志…" else "正在读取模块日志…"
    Thread {
      val result = if (rootMode) LogRecorder.readRoot(this) else LogRecorder.read(this)
      runOnUiThread {
        if (token != generation || isDestroyed) return@runOnUiThread
        logText.text = result
        val source = if (rootMode) "Root 读取" else "模块日志"
        val time = android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date())
        status.text = "$source  ·  $time  ·  " + (if (result.isBlank()) "暂无记录" else "已刷新")
      }
    }.start()
  }

  private fun deleteLogs() {
    android.app.AlertDialog.Builder(this,R.style.ScriptHubDialog)
      .setTitle("删除模块日志")
      .setMessage("删除本模块保存的历史日志，新日志仍会继续显示。不会删除其他模块或系统日志；Root 增强读取仍可能显示原始历史记录。")
      .setNegativeButton("取消", null)
      .setPositiveButton("删除") { _, _ ->
        val token=++generation
        status.text = "正在清除历史日志…"
        Thread {
          val ok = LogRecorder.clear(this)
          runOnUiThread {
            if (token != generation || isDestroyed) return@runOnUiThread
            if (ok) logText.text = ""
            status.text = if (ok) "历史日志已清除" else "清除失败，请重试"
          }
        }.start()
      }.show()
  }

  private fun shareLogs() {
    startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_SUBJECT, "ScriptHub 浏览器适配日志")
          putExtra(Intent.EXTRA_TEXT, logText.text.toString().takeLast(200000))
        },
        "分享诊断日志",
    ))
  }
}
