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
  private val settings = host.getSharedPreferences("catalog_preferences", 0)
  private val custom = CustomSource.restore(settings.getString("sources", "[]").orEmpty()).toMutableList()
  private val choices: List<RepositorySource> get() = custom + CatalogSource.entries
  private var selected: RepositorySource? = choices.find { it.key == state?.getString("catalogSource") }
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
  private val previous = host.action("Previous") { load(page - 1) }
  private val next = host.action("Next") { load(page + 1) }
  private val retry = host.action("Retry") { load(page) }

  init {
    with(host) {
      view.isFocusableInTouchMode = true
      view.setPadding(dp(18), dp(8), dp(18), 0)
      val heading = row()
      heading.addView(label("Repository", 31f, true), weight())
      heading.addView(action("Custom") { manageSources() }.apply {
        background = touch(Color.TRANSPARENT)
        contentDescription = "Manage custom sources"
      }, LinearLayout.LayoutParams(-2, -2))
      heading.addView(action("Site directory") { directory() }.apply {
        background = touch(Color.TRANSPARENT)
      }, LinearLayout.LayoutParams(-2, -2))
      heading.addView(tool("refresh", "Refresh repository") { load(page) })
      view.addView(heading, full(0, 10))

      val box = row().apply { background = panel(soft, 12) }
      input.apply {
        hint = "Search scripts or repositories"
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
      box.addView(tool("clear", "Clear and browse popular", muted) {
        input.setText("")
        submit()
      })
      box.addView(tool("search", "Search repositories") { submit() })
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
    (listOf<RepositorySource?>(null) + choices).forEach { source ->
      val active = selected == source
      val chip = label(source?.title ?: "All", 14f, active).apply {
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        minHeight = dp(40)
        setTextColor(if (active) Color.WHITE else ink)
        background = touch(if (active) primaryFill else surface, 20)
        isSelected = active
        isFocusable = true
        if (source is CustomSource) setOnLongClickListener { editSource(source); true }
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
    val sources = selected?.let { listOf(it) } ?: choices.filter {
      it != CatalogSource.SLEAZY && (it !is CustomSource || it.combined)
    }
    var hasNext = false
    var pending = sources.size
    fun update() {
      val title = if (term.isBlank()) (if (selected is CustomSource) "All" else "Popular") else "“${term.take(14)}”"
      val progress = when {
        pending > 0 -> "Querying $pending sources…"
        items.isEmpty() && errors.size == sources.size -> "Load failed"
        items.isEmpty() -> "No results"
        else -> "${items.size} results"
      }
      val warning = if (errors.isEmpty()) "" else " · ${errors.size} sources failed ›"
      status.text = "$title · page $page · $progress$warning"
      previous.visibility = if (page > 1) View.VISIBLE else View.GONE
      next.visibility = if (pending == 0 && hasNext) View.VISIBLE else View.GONE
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
            if (it.isNotEmpty() && (source !is CustomSource || source.paged)) hasNext = true
            items.addAll(it)
            viewAdapter.notifyDataSetChanged()
          }.onFailure {
            val reason = if (it is IllegalStateException) it.message else "Network or data format error"
            errors.add("${source.title} · $reason")
          }
          update()
        }
      })
    }
  }

  private fun showErrors() {
    AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle("Sources not loaded")
        .setMessage(errors.joinToString("\n")).setNegativeButton("Close", null)
        .setNeutralButton("Site directory") { _, _ -> directory() }
        .setPositiveButton("Retry") { _, _ -> load(page) }.show()
  }

  private fun open(url: String) {
    runCatching { host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { Toast.makeText(host, "No browser available", Toast.LENGTH_SHORT).show() }
  }

  private fun manageSources() {
    if (custom.isEmpty()) { editSource(null); return }
    val rows = custom.map { it.title + if (it.combined) "  ·  in combined search" else "  ·  separate search" }
    AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle("Custom sources")
        .setItems(rows.toTypedArray()) { _, i -> editSource(custom[i]) }
        .setPositiveButton("Add source") { _, _ -> editSource(null) }
        .setNegativeButton("Close", null).show()
  }

  private fun editSource(original: CustomSource?) {
    val context = android.view.ContextThemeWrapper(host, R.style.ScriptHubDialog)
    fun field(placeholder: String, value: String?, limit: Int) = EditText(context).apply {
      setSingleLine(true)
      hint = placeholder
      setTextColor(host.ink)
      setHintTextColor(host.muted)
      background = host.panel(host.soft, 12)
      setPadding(host.dp(12), host.dp(12), host.dp(12), host.dp(12))
      this.filters = arrayOf(InputFilter.LengthFilter(limit))
      setText(value.orEmpty())
    }
    val name = field("Source name", original?.title, 32)
    val address = field("https://…", original?.address, 2048).apply {
      inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
    }
    val combined = CheckBox(context).apply {
      text = "Include in combined search"
      setTextColor(host.ink)
      isChecked = original?.combined == true
    }
    val form = host.column().apply {
      setPadding(host.dp(22), host.dp(8), host.dp(22), host.dp(8))
      addView(name, host.full(6))
      addView(address, host.full(10, 10))
      addView(host.label("Supports GitHub / GitLab repositories, JSON lists, pages with .user.js links, or direct script links.", 13f))
      addView(host.label("In search templates {q} is the keyword and {page} the page number. Without {q} results are filtered locally.", 13f), host.full(8))
      addView(combined, host.full(8))
      addView(host.label("Addresses containing {q} send the keyword to that source. Never put keys or passwords here.", 12f))
    }
    val builder = AlertDialog.Builder(host, R.style.ScriptHubDialog)
        .setTitle(if (original == null) "Add custom source" else "Edit custom source")
        .setView(ScrollView(context).apply { addView(form) })
        .setNegativeButton("Cancel", null).setPositiveButton("Save", null)
    if (original != null) builder.setNeutralButton("Delete", null)
    val dialog = builder.show()
    if (original != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
      AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle("Delete \"${original.title}\"?")
          .setMessage("Imported scripts are kept.").setNegativeButton("Cancel", null)
          .setPositiveButton("Delete") { _, _ ->
            dialog.dismiss()
            custom.remove(original)
            saveSources(if (selected == original) null else selected)
          }.show()
    }
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
      val title = name.text.toString().trim()
      val url = address.text.toString().trim()
      if (title.isEmpty() || title == "All" || choices.any { it != original && it.title.equals(title, true) }) {
        name.error = if (title.isEmpty()) "Enter a name" else "Name already in use"
        return@setOnClickListener
      }
      if (custom.any { it != original && it.address == url }) {
        address.error = "Address already added"
        return@setOnClickListener
      }
      val source = try {
        original?.copy(title = title, address = url, combined = combined.isChecked)
            ?: CustomSource(title, url, combined.isChecked)
      } catch (e: IllegalArgumentException) {
        address.error = e.message
        return@setOnClickListener
      }
      if (original == null) custom.add(0, source) else custom[custom.indexOf(original)] = source
      dialog.dismiss()
      saveSources(source)
    }
  }

  private fun saveSources(active: RepositorySource?) {
    settings.edit().putString("sources", CustomSource.serialize(custom)).apply()
    selected = active
    input.setText("")
    drawFilters()
    submit()
  }

  private fun directory() {
    val term = input.text.toString().trim()
    val encoded = URLEncoder.encode(term, "UTF-8")
    val topics = listOf("userscripts", "tampermonkey", "violentmonkey", "greasemonkey").map {
      "GitHub · $it" to "https://github.com/search?type=repositories&q=topic%3A$it+$encoded"
    }
    val sites = custom.map { it.title to it.url(term) } + CatalogSource.entries.map { it.title to it.pageUrl(term) } + topics + listOf(
        "GitHub Gist" to "https://gist.github.com/search?l=JavaScript&q=%22%3D%3DUserScript%3D%3D%22+$encoded",
        "Userscript.Zone" to "https://www.userscript.zone/search?q=$encoded",
        "X Browser · mobile scripts" to "https://www.xbext.com/user-scripts/",
        "Awesome Userscripts" to "https://github.com/awesome-scripts/awesome-userscripts",
        "Maomao · Tampermonkey scripts" to "https://github.com/maomao1996/tampermonkey-scripts",
        "SharedBench · userscripts" to "https://github.com/SharedBench/userscripts"
    )
    AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle("Open in a browser")
        .setItems(sites.map { it.first }.toTypedArray()) { _, i -> open(sites[i].second) }
        .setNegativeButton("Cancel", null).show()
  }

  private fun details(item: CatalogItem) {
    val url = item.download
    val target = if (item.source is CustomSource && url != null && url != item.page) "Download address\n$url" else ""
    AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle(item.title)
        .setMessage(listOf(item.source.title, item.detail, item.page, target).filter { it.isNotBlank() }.joinToString("\n\n"))
        .setNegativeButton("Cancel", null)
        .setNeutralButton("Original page") { _, _ -> open(item.page) }
        .setPositiveButton(if (url == null) "View scripts" else "Preview import") { _, _ ->
          if (url == null) browse(item) else download(url)
        }.show()
  }

  private fun browse(repo: CatalogItem) {
    val progress = AlertDialog.Builder(host, R.style.ScriptHubDialog).setMessage("Looking for .user.js…")
        .setNegativeButton("Cancel", null).show()
    val job = workers.submit {
      val response = runCatching { ScriptCatalog.files(repo) }
      host.runOnUiThread {
        if (host.isDestroyed || host.isFinishing || !progress.isShowing) return@runOnUiThread
        progress.dismiss()
        val files = response.getOrNull().orEmpty()
        val dialog = AlertDialog.Builder(host, R.style.ScriptHubDialog).setTitle(repo.title)
            .setNegativeButton("Close", null).setNeutralButton("Original page") { _, _ -> open(repo.page) }
        if (files.isEmpty()) {
          dialog.setMessage(if (response.isFailure) "Cannot read the directory; open the original page."
              else "No .user.js files in this directory; open the original page for the full repository.")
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
          if (item.download == null) "  ·  code repository" else "  ·  userscript"
      (card.getChildAt(1) as TextView).text = item.title
      (card.getChildAt(2) as TextView).apply {
        text = item.detail
        visibility = if (item.detail.isBlank()) View.GONE else View.VISIBLE
      }
      card
    }
  }

  fun save(state: Bundle) {
    state.putString("catalogSource", selected?.key)
    state.putString("catalogQuery", query)
    state.putInt("catalogPage", page)
  }

  fun close() {
    generation++
    workers.shutdownNow()
  }
}
