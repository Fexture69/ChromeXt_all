package org.matrix.chromext.hook

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.io.File
import org.matrix.chromext.Listener
import org.matrix.chromext.script.Local
import org.matrix.chromext.script.ScriptDbManager
import org.matrix.chromext.utils.Log

/** Preserve Chromium's developer fragment and use only Android framework widgets for our UI. */
object ChromeNativeSettings {
  private fun dp(ctx: Context, n: Int) = (ctx.resources.displayMetrics.density * n + 0.5f).toInt()
  private fun prefs(ctx: Context) = ctx.getSharedPreferences("ChromeXt", Context.MODE_PRIVATE)

  fun install() {
    Log.i("[CX-SETTINGS] Chrome developer options left untouched")
  }

  fun show(a: Activity) {
    if (a.isFinishing || a.isDestroyed) return
    runCatching {
      val scroll = ScrollView(a)
      val body = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(a, 20), dp(a, 8), dp(a, 20), dp(a, 12))
      }
      scroll.addView(body)
      fun section(label: String) {
        body.addView(TextView(a).apply {
          text = label; textSize = 16f
          setTypeface(null, android.graphics.Typeface.BOLD)
          setPadding(0, dp(a, 14), 0, dp(a, 6))
        })
      }
      fun toggle(label: String, value: Boolean, action: (Boolean) -> Unit) {
        body.addView(Switch(a).apply {
          text = label; isChecked = value
          minHeight = dp(a, 52)
          setOnCheckedChangeListener { _, checked ->
            runCatching { action(checked) }.onFailure { Log.ex(it, "[CX-SETTINGS] Toggle failed"); Log.toast(a, "Failed to save the setting") }
          }
        })
      }
      fun action(label: String, callback: () -> Unit) {
        body.addView(Button(a).apply {
          text = label; isAllCaps = false
          setOnClickListener {
            runCatching { callback() }.onFailure { Log.ex(it, "[CX-SETTINGS] Action failed"); Log.toast(a, "Action failed") }
          }
        })
      }
      section("Floating entry")
      toggle("Show CX floating entry", ChromeFloatingEntry.enabled(a)) { ChromeFloatingEntry.setEnabled(a, it) }
      action("Reset position") { ChromeFloatingEntry.resetPosition(a); Log.toast(a, "Position reset") }
      body.addView(TextView(a).apply { text = "Tap for the menu, long-press to drag; the position is saved." })
      section("Scripts and dev tools")
      toggle("Keep script storage", prefs(a).getBoolean("keep_storage", true)) {
        prefs(a).edit().putBoolean("keep_storage", it).apply()
        ScriptDbManager.keepStorage = it
      }
      action("Update Eruda console") { Listener.on("updateEruda") }
      section("Data and maintenance")
      action("Export bookmarks") { exportBookmarks(a) }
      action("Reset ChromeXt data") {
        AlertDialog.Builder(a).setTitle("Reset everything?")
            .setMessage("Deletes ChromeXt scripts, console files and extension settings. Chrome browsing data is untouched. Back up your scripts first.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset") { _, _ ->
              runCatching {
                arrayOf("ChromeXt", "CosmeticFilter", "UserAgent", "CSPRule", "chromext_floating_position").forEach {
                  a.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().apply()
                }
                File(a.filesDir, "Eruda.js").delete()
                Local.eruda_version = null
                a.deleteDatabase("userscript")
                Log.toast(a, "Reset done; restart the browser")
              }.onFailure { Log.ex(it, "[CX-SETTINGS] Reset failed"); Log.toast(a, "Reset failed") }
            }.show()
      }
      AlertDialog.Builder(a).setTitle("ChromeXt settings").setView(scroll)
          .setPositiveButton("Done", null).show()
    }.onFailure { Log.ex(it, "[CX-SETTINGS] Dialog failed"); Log.toast(a, "Extension settings unavailable") }
  }

  // Retained for the existing activity callback; no gesture override during crash isolation.
  internal fun applyGestureExclusion() = Unit

  private fun exportBookmarks(a: Activity) {
    val file = File(a.filesDir, "../app_chrome/Default/Bookmarks")
    if (!file.isFile) { Log.toast(a, "Bookmark file not found"); return }
    fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;")
    val roots = org.json.JSONObject(file.readText()).getJSONObject("roots")
    val html = StringBuilder("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
    fun append(node: org.json.JSONObject) {
      val name = escape(node.optString("name"))
      if (node.optString("type") == "folder") {
        html.append("<DT><H3>").append(name).append("</H3>\n<DL><p>\n")
        val children = node.optJSONArray("children")
        if (children != null) for (i in 0 until children.length()) children.optJSONObject(i)?.let { append(it) }
        html.append("</DL><p>\n")
      } else if (node.optString("type") == "url") {
        html.append("<DT><A HREF=\"").append(escape(node.optString("url"))).append("\">").append(name).append("</A>\n")
      }
    }
    val keys = roots.keys()
    while (keys.hasNext()) roots.optJSONObject(keys.next())?.let { append(it) }
    html.append("</DL><p>\n")
    if (Build.VERSION.SDK_INT >= 29) {
      val resolver = a.contentResolver
      val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "Bookmarks.html")
        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/html")
        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
      }
      val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
          ?: error("Unable to create export")
      try {
        requireNotNull(resolver.openOutputStream(uri)).use { it.write(html.toString().toByteArray(Charsets.UTF_8)) }
        resolver.update(uri, android.content.ContentValues().apply {
          put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
        }, null, null)
      } catch (e: Throwable) { resolver.delete(uri, null, null); throw e }
    } else {
      @Suppress("DEPRECATION")
      File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
          "Bookmarks.html").writeText(html.toString())
    }
    Log.toast(a, "Bookmarks exported to Download")
  }
}
