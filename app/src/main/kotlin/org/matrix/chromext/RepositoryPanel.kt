package org.matrix.chromext

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** One instance per manager. Local filters and remote queries never share an input field. */
internal class RepositoryPanel(
  private val host: HubActivity,
  state: Bundle?,
  private val download: (String) -> Unit
) {
  private val workers = Executors.newFixedThreadPool(5)
  private val jobs = mutableListOf<Future<*>>()
  private var generation = 0
  private var selected = CatalogSource.entries.find { it.name == state?.getString("catalogSource") }
  private var query = state?.getString("catalogQuery").orEmpty()
  private var page = state?.getInt("catalogPage", 1) ?: 1
  private val items = mutableListOf<CatalogItem>()
  private val errors = mutableListOf<String>()
  private val viewAdapter = Results()
  val view = host.column()
  private val input = EditText(host)
  private val filters = host.row()
  private val status = host.label("", 13f)
  private val results = ListView(host)
  private val previous = host.action("上一页") { load(page - 1) }
  private val next = host.action("下一页") { load(page + 1) }
  private val retry = host.action("重试") { load(page) }

  init {
    with(host) {
      view.isFocusableInTouchMode = true
      view.setPadding(dp(18), dp(8), dp(18), 0)
      val heading = row()
      heading.addView(label("仓库", 31f, true), weight())
      heading.addView(action("站点目录") { directory() }.apply {
        background = touch(Color.TRANSPARENT)
      }, LinearLayout.LayoutParams(-2, -2))
      heading.addView(tool("refresh", "刷新仓库") { load(page) })
      view.addView(heading, full(0, 10))

      val box = row().apply { background = panel(soft, 12) }
      input.apply {
        hint = "搜索脚本或仓库"
        setSingleLine(true)
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        this.filters = arrayOf(InputFilter.LengthFilter(120))
        textSize = 16f
        setTextColor(ink)
        setHintTextColor(muted)
        background = null
        setPadding(dp(13), dp(7), 0, dp(7))
        setText(query)
        setSelection(length())
        setOnEditorActionListener { _, action, event ->
          if (action == EditorInfo.IME_ACTION_SEARCH || (event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                  event.action == android.view.KeyEvent.ACTION_DOWN)) {
            submit()
            true
          } else false
        }
      }
      box.addView(input, weight())
      box.addView(tool("clear", "清空并浏览热门", muted) {
        input.setText("")
        submit()
      })
      box.addView(tool("search", "搜索仓库") { submit() })
      view.addView(box, full(0, 10))
      view.addView(HorizontalScrollView(host).apply {
        isHorizontalScrollBarEnabled = false
        addView(filters)
      }, full())
      view.addView(status, full(10, 10))
      status.setOnClickListener { if (errors.isNotEmpty()) showErrors() }

      results.apply {
        divider = null
        dividerHeight = dp(8)
        isVerticalScrollBarEnabled = false
        val pager = row()
        pager.addView(previous, weight())
        pager.addView(retry, weight())
        pager.addView(next, weight())
        addFooterView(pager, null, false)
        adapter = viewAdapter
        setOnItemClickListener { _, _, position, _ -> items.getOrNull(position)?.let { details(it) } }
      }
      view.addView(results, LinearLayout.LayoutParams(-1, 0, 1f))
      drawFilters()
      load(page)
    }
  }

  private fun drawFilters(): Unit = with(host) {
    filters.removeAllViews()
    val choices = listOf<CatalogSource?>(null) + CatalogSource.entries
    choices.forEach { source ->
      val active = selected == source
      val chip = label(source?.title ?: "综合", 14f, active).apply {
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        minHeight = dp(40)
        setTextColor(if (active) Color.WHITE else ink)
        background = touch(if (active) primaryFill else surface, 20)
        isSelected = active
        isFocusable = true
        setOnClickListener {
          selected = source
          submit()
          drawFilters()
        }
      }
      filters.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(7) })
      if (active) chip.post { chip.requestRectangleOnScreen(android.graphics.Rect(0,0,chip.width,chip.height)) }
    }
  }

  private fun submit() {
    host.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(input.windowToken, 0)
    view.requestFocus()
    query = input.text.toString().trim()
    load(1)
  }

  private fun load(number: Int) {
    val current = ++generation
    jobs.forEach { it.cancel(true) }
    jobs.clear()
    errors.clear()
    items.clear()
    viewAdapter.notifyDataSetChanged()
    results.setSelection(0)
    page = number.coerceAtLeast(1)
    val term = query
    val sources = selected?.let { listOf(it) } ?: CatalogSource.entries.filter { it != CatalogSource.SLEAZY }
    var pending = sources.size
    fun update() {
      val title = if (term.isBlank()) "热门" else "“${term.take(14)}”"
      val progress = when {
        pending > 0 -> "正在查询 $pending 个来源…"
        items.isEmpty() && errors.size == sources.size -> "加载失败"
        items.isEmpty() -> "暂无结果"
        else -> "${items.size} 条"
      }
      val warning = if (errors.isEmpty()) "" else " · ${errors.size} 个来源异常 ›"
      status.text = "$title · 第 $page 页 · $progress$warning"
      previous.visibility = if (page > 1) View.VISIBLE else View.GONE
      next.visibility = if (pending == 0 && items.isNotEmpty()) View.VISIBLE else View.GONE
      retry.visibility = if (pending == 0 && errors.isNotEmpty()) View.VISIBLE else View.GONE
    }
    update()
    for (source in sources) {
      jobs.add(workers.submit {
        val response = runCatching { ScriptCatalog.search(source, term, number) }
        host.runOnUiThread {
          if (current != generation || host.isDestroyed || host.isFinishing) return@runOnUiThread
          pending--
          response.onSuccess {
            items.addAll(it)
            viewAdapter.notifyDataSetChanged()
          }.onFailure {
            val reason = if (it is IllegalStateException) it.message else "网络或数据格式异常"
            errors.add("${source.title} · $reason")
          }
          update()
        }
      })
    }
  }

  private fun showErrors() {
    AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle("未加载的来源")
        .setMessage(errors.joinToString("\n")).setNegativeButton("关闭", null)
        .setNeutralButton("站点目录") { _, _ -> directory() }
        .setPositiveButton("重试") { _, _ -> load(page) }.show()
  }

  private fun open(url: String) {
    runCatching { host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { Toast.makeText(host, "没有可用浏览器", Toast.LENGTH_SHORT).show() }
  }

  private fun directory() {
    val term = input.text.toString().trim()
    val encoded = URLEncoder.encode(term, "UTF-8")
    val topics = listOf("userscripts", "tampermonkey", "violentmonkey", "greasemonkey").map {
      "GitHub · $it" to "https://github.com/search?type=repositories&q=topic%3A$it+$encoded"
    }
    val sites = CatalogSource.entries.map { it.title to it.pageUrl(term) } + topics + listOf(
        "GitHub Gist" to "https://gist.github.com/search?l=JavaScript&q=%22%3D%3DUserScript%3D%3D%22+$encoded",
        "Userscript.Zone" to "https://www.userscript.zone/search?q=$encoded",
        "X 浏览器 · 手机脚本" to "https://www.xbext.com/user-scripts/",
        "Awesome Userscripts" to "https://github.com/awesome-scripts/awesome-userscripts",
        "茂茂 · 油猴插件库" to "https://github.com/maomao1996/tampermonkey-scripts",
        "SharedBench · 用户脚本" to "https://github.com/SharedBench/userscripts"
    )
    AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle("用浏览器打开")
        .setItems(sites.map { it.first }.toTypedArray()) { _, i -> open(sites[i].second) }
        .setNegativeButton("取消", null).show()
  }

  private fun details(item: CatalogItem) {
    val url = item.download
    AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle(item.title)
        .setMessage(listOf(item.source.title, item.detail, item.page).filter { it.isNotBlank() }.joinToString("\n\n"))
        .setNegativeButton("取消", null)
        .setNeutralButton("原网页") { _, _ -> open(item.page) }
        .setPositiveButton(if (url == null) "查看脚本" else "预览导入") { _, _ ->
          if (url == null) browse(item) else download(url)
        }.show()
  }

  private fun browse(repo: CatalogItem) {
    val progress = AlertDialog.Builder(host, R.style.ScriptHubDialog).setMessage("正在查找 .user.js…")
        .setNegativeButton("取消", null).show()
    val job = workers.submit {
      val response = runCatching { ScriptCatalog.files(repo) }
      host.runOnUiThread {
        if (host.isDestroyed || host.isFinishing || !progress.isShowing) return@runOnUiThread
        progress.dismiss()
        val files = response.getOrNull().orEmpty()
        val dialog = AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle(repo.title)
            .setNegativeButton("关闭", null).setNeutralButton("原网页") { _, _ -> open(repo.page) }
        if (files.isEmpty()) {
          dialog.setMessage(if (response.isFailure) "无法读取目录，请打开原网页查看。"
              else "当前目录未找到 .user.js 文件，可打开原网页查看完整仓库。")
        } else {
          dialog.setItems(files.map { it.title }.toTypedArray()) { _, i -> details(files[i]) }
        }
        dialog.show()
      }
    }
    progress.setOnDismissListener { job.cancel(true) }
  }

  private inner class Results : BaseAdapter() {
    override fun getCount() = items.size
    override fun getItem(position: Int) = items[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = with(host) {
      val card = convertView as? LinearLayout ?: column().apply {
        background = panel(surface, 16)
        setPadding(dp(16), dp(13), dp(16), dp(14))
        addView(label("", 12f).apply { setTextColor(accent) })
        addView(label("", 16f, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, full(5))
        addView(label("", 13f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, full(5))
      }
      val item = items[position]
      (card.getChildAt(0) as TextView).text = item.source.title +
          if (item.download == null) "  ·  代码仓库" else "  ·  用户脚本"
      (card.getChildAt(1) as TextView).text = item.title
      (card.getChildAt(2) as TextView).apply {
        text = item.detail
        visibility = if (item.detail.isBlank()) View.GONE else View.VISIBLE
      }
      card
    }
  }

  fun save(state: Bundle) {
    state.putString("catalogSource", selected?.name)
    state.putString("catalogQuery", query)
    state.putInt("catalogPage", page)
  }

  fun close() {
    generation++
    workers.shutdownNow()
  }
}
