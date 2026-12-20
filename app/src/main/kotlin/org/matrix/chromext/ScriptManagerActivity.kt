package org.matrix.chromext

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray

class ScriptManagerActivity : HubActivity() {
  private val prefs by lazy { getSharedPreferences("script_policy", 0) }
  private var browserTab = false
  private var filterIndex = 0
  private var expandedScript: String? = null
  private var expandedBrowser: String? = null
  private lateinit var list: LinearLayout
  private lateinit var search: EditText
  private lateinit var heading: TextView
  private lateinit var summary: TextView
  private lateinit var segments: LinearLayout
  private lateinit var scroll: ScrollView
  private val navButtons = mutableListOf<LinearLayout>()
  private val icons = listOf("file", "globe", "log", "repository")

  private var repository: RepositoryPanel? = null
  private var inRepository = false

  override fun onCreate(state: Bundle?) {
    super.onCreate(state)
    browserTab = state?.getBoolean("browsers") == true
    filterIndex = (state?.getInt("filter") ?: 0).coerceIn(0,2)
    expandedScript = state?.getString("expandedScript")
    expandedBrowser = state?.getString("expandedBrowser")
    val root = column()
    root.isFocusableInTouchMode = true
    val body = column().apply { setPadding(dp(18),dp(6),dp(18),dp(22)) }
    val tools = row()
    val brand = row().apply {
      minimumHeight = dp(46)
      background = touch(Color.TRANSPARENT)
      contentDescription = "ScriptHub shared policy state"
      isFocusable = true
      addView(ImageView(context).apply { setImageResource(R.mipmap.ic_launcher) },
          LinearLayout.LayoutParams(dp(30),dp(30)).apply { marginEnd = dp(7) })
      addView(label("ScriptHub",16f,true).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END },weight())
      setOnClickListener {
        PolicyPublisher.request()
        refresh()
        Toast.makeText(context, "v" + BuildConfig.VERSION_NAME + " · " + PolicyPublisher.status,
            Toast.LENGTH_LONG).show()
      }
    }
    tools.addView(brand, weight())
    tools.addView(tool("sliders","Gesture settings") { gestureSettings() })
    tools.addView(tool("upload","Export scripts") { selectExport() })
    tools.addView(tool("plus","Import scripts", Color.WHITE) { chooseImport() }.apply {
      background = android.graphics.drawable.InsetDrawable(touch(primaryFill,18),dp(5))
    })
    body.addView(tools, full(0,8))
    heading = label("",33f,true).apply { letterSpacing = -0.025f }
    body.addView(heading)
    summary = label("",14f)
    body.addView(summary,full(4,15))
    val searchBox = row().apply {
      background = panel(soft,12)
      setPadding(dp(10),0,0,0)
      addView(ImageView(context).apply { setImageDrawable(Glyph("search",muted)) })
    }
    search = EditText(this).apply {
      setSingleLine(true)
      textSize = 16f
      setTextColor(ink)
      setHintTextColor(muted)
      background = null
      setPadding(dp(6),dp(7),0,dp(7))
      minHeight = dp(44)
      imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
      setText(state?.getString("query").orEmpty())
    }
    searchBox.addView(search,weight())
    val clear = tool("clear","Clear search",muted) { search.setText("") }
    clear.visibility = if (search.text.isEmpty()) View.INVISIBLE else View.VISIBLE
    searchBox.addView(clear)
    body.addView(searchBox,full(0,13))
    segments = row().apply {
      background = panel(soft,12)
      setPadding(dp(3),dp(3),dp(3),dp(3))
    }
    listOf("All","Enabled","Disabled").forEachIndexed { index, name ->
      segments.addView(label(name,14f).apply {
        gravity = Gravity.CENTER
        minHeight = dp(38)
        isFocusable = true
        setOnClickListener { filterIndex = index; refresh() }
      },weight())
    }
    body.addView(segments,full(0,16))
    list = column()
    body.addView(list,full())
    scroll = ScrollView(this).apply {
      isVerticalScrollBarEnabled = false
      isFocusableInTouchMode = true
      addView(body)
    }
    val pages = FrameLayout(this)
    pages.addView(scroll)
    root.addView(pages,LinearLayout.LayoutParams(-1,0,1f))
    root.addView(rule())
    val nav = row().apply {
      setBackgroundColor(surface)
      setPadding(dp(4),dp(5),dp(4),dp(5))
    }
    fun tab(name: String, run: () -> Unit) {
      val item = column().apply {
        gravity = Gravity.CENTER
        minimumHeight = dp(52)
        isFocusable = true
        contentDescription = name
        background = touch(surface)
        addView(ImageView(context),LinearLayout.LayoutParams(dp(24),dp(24)))
        addView(label(name,11f).apply { gravity = Gravity.CENTER },full(3))
        setOnClickListener { run() }
      }
      navButtons.add(item)
      nav.addView(item,weight())
    }
    fun selectTab(browsers: Boolean) {
      leaveRepository()
      browserTab = browsers
      if (search.text.isNotEmpty()) search.setText("") else refresh()
      scroll.scrollTo(0,0)
    }
    tab("Scripts") { selectTab(false) }
    tab("Browsers") { selectTab(true) }
    tab("Logs") { openLogs() }
    fun showRepository(saved: Bundle?) {
      if (inRepository) return
      inRepository = true
      scroll.visibility = View.GONE
      val panel = repository ?: RepositoryPanel(this, saved, ::downloadScript).also {
        repository = it
        pages.addView(it.view)
      }
      panel.view.visibility = View.VISIBLE
      panel.view.requestFocus()
      refresh()
    }
    tab("Repository") { showRepository(null) }
    root.addView(nav, full())
    search.addTextChangedListener(object : android.text.TextWatcher {
      override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
      override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        clear.visibility = if (s.isNullOrEmpty()) View.INVISIBLE else View.VISIBLE
        refresh()
      }
      override fun afterTextChanged(s: android.text.Editable?) {}
    })
    mount(root)
    if (state?.getBoolean("repository") == true) showRepository(state) else scroll.requestFocus()
  }

  private fun leaveRepository() {
    if (!inRepository) return
    inRepository = false
    repository?.view?.visibility = View.GONE
    scroll.visibility = View.VISIBLE
    scroll.requestFocus()
  }

  @Deprecated("Legacy Activity back handling")
  override fun onBackPressed() {
    if (!inRepository) { super.onBackPressed(); return }
    leaveRepository()
    refresh()
  }

  override fun onDestroy() {
    repository?.close()
    super.onDestroy()
  }

  private fun openLogs() = startActivity(Intent(this,DiagnosticsActivity::class.java))
  override fun onResume() { super.onResume(); PolicyPublisher.request(); refresh() }


  private var exportData: String? = null
  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    // Keep large backup contents out of the Activity state Binder transaction.
    outState.putBoolean("repository",inRepository)
    if (inRepository) repository?.save(outState)
    outState.putBoolean("browsers",browserTab)
    outState.putInt("filter",filterIndex)
    outState.putString("expandedBrowser",expandedBrowser)
    outState.putString("expandedScript",expandedScript)
    outState.putString("query",search.text.toString())
    outState.putBoolean("exportPending", exportData != null)
  }
  private fun chooseImport() {
    AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Import scripts")
      .setItems(arrayOf("From URL","Local files (multi-select)")) { _,i ->
        if (i == 0) importDialog() else startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
          addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
        }, 701)
      }.show()
  }
  private fun selectExport() {
    val items = ids()
    if (items.isEmpty()) { Toast.makeText(this,"No scripts to export",Toast.LENGTH_SHORT).show(); return }
    val selected = BooleanArray(items.size)
    val dialog = AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Select scripts to export")
      .setMultiChoiceItems(items.map { it.substringAfterLast(':') }.toTypedArray(),selected) { _,i,v -> selected[i]=v }
      .setNeutralButton("Select all",null).setNegativeButton("Cancel",null)
      .setPositiveButton("Export",null).create()
    dialog.setOnShowListener {
      dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
        val value = !selected.all { it }
        selected.indices.forEach { selected[it]=value; dialog.listView.setItemChecked(it,value) }
      }
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val sources = items.filterIndexed { i,_ -> selected[i] }.mapNotNull { prefs.getString("source:$it",null) }
        if (sources.isEmpty()) { Toast.makeText(this,"Select at least one script",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
        val single = sources.size == 1
        val data = if (single) sources.first() else org.json.JSONObject().put("format","ScriptHub-scripts-v1").put("scripts",JSONArray(sources)).toString()
        if (data.toByteArray(Charsets.UTF_8).size > 16*1024*1024) { Toast.makeText(this,"Backup too large; export it in batches",Toast.LENGTH_LONG).show(); return@setOnClickListener }
        exportData = data
        dialog.dismiss()
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
          addCategory(Intent.CATEGORY_OPENABLE); type = if(single) "application/javascript" else "application/json"
          putExtra(Intent.EXTRA_TITLE,if(single) "script.user.js" else "ScriptHub-backup.json")
        },702)
      }
    }
    dialog.show()
  }
  private fun backupId(source: String): String? {
    if (source.toByteArray(Charsets.UTF_8).size > ScriptPolicyProvider.MAX_SOURCE) return null
    val header = Regex("""// ==UserScript==\r?\n([\s\S]*?)\r?\n// ==/UserScript==\s+""").find(source) ?: return null
    val fields = header.groupValues[1].lineSequence().mapNotNull {
      Regex("""^//\s+@([\w-]+)\s+(.+)""").matchEntire(it)?.let { m -> m.groupValues[1] to m.groupValues[2] }
    }.toList()
    if (fields.none { it.first == "match" || it.first == "include" }) return null
    return (fields.lastOrNull { it.first == "namespace" }?.second ?: "ChromeXt")+":"+
      (fields.lastOrNull { it.first == "name" }?.second ?: "sample").replace(":","")
  }
  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    super.onActivityResult(requestCode,resultCode,data)
    if (requestCode == 702) {
      val payload = exportData; exportData = null
      val uri = data?.data
      if (resultCode != RESULT_OK || uri == null) return
      if (payload == null) { Toast.makeText(this,"Export session expired; try again",Toast.LENGTH_LONG).show(); return }
      Thread {
        val result = runCatching { requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { it.write(payload.toByteArray(Charsets.UTF_8)) } }
        runOnUiThread { Toast.makeText(this,if(result.isSuccess) "Exported" else "Export failed",Toast.LENGTH_LONG).show() }
      }.start()
    }
    if (requestCode != 701 || resultCode != RESULT_OK || data == null) return
    val uris = mutableListOf<android.net.Uri>()
    data.clipData?.let { clip -> for(i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri) }
    data.data?.let { if(it !in uris) uris.add(it) }
    Thread {
      val candidates = linkedMapOf<String,String>()
      var skipped = 0
      var total = 0
      for (uri in uris.take(200)) {
        runCatching {
          val bytes = requireNotNull(contentResolver.openInputStream(uri)).use { stream ->
            val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
            while(true) {
              val n = stream.read(buffer); if(n < 0) break
              require(total+n <= 16*1024*1024) { "Backup size limit exceeded" }
              total += n; out.write(buffer,0,n)
            }; out.toByteArray()
          }
          val raw = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
          val sources = if(raw.trimStart().startsWith("{")) {
            val obj = org.json.JSONObject(raw)
            require(obj.getString("format") == "ScriptHub-scripts-v1")
            val array = obj.getJSONArray("scripts")
            require(array.length() <= 5000)
            (0 until array.length()).map { array.getString(it) }
          } else listOf(raw)
          for(source in sources) {
            val id = backupId(source)
            if(id == null || prefs.contains("source:$id") || candidates.containsKey(id)) skipped++
            else candidates[id]=source
          }
        }.onFailure { skipped++ }
      }
      runOnUiThread {
        if(isFinishing || isDestroyed) return@runOnUiThread
        val items = candidates.keys.toList()
        if(items.isEmpty()) { Toast.makeText(this,"No new scripts to import; $skipped skipped",Toast.LENGTH_LONG).show(); return@runOnUiThread }
        val selected = BooleanArray(items.size) { true }
        AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Select scripts to import ($skipped skipped)")
          .setMultiChoiceItems(items.toTypedArray(),selected) { _,i,v -> selected[i]=v }
          .setNegativeButton("Cancel",null).setPositiveButton("Import (disabled by default)") { _,_ ->
            val edit = prefs.edit(); var count = 0
            items.forEachIndexed { i,id ->
              if(selected[i] && !prefs.contains("source:$id")) { edit.putString("source:$id",candidates.getValue(id)); count++ }
            }
            edit.apply()
            org.matrix.chromext.utils.LogRecorder.writeLocal(this,"INFO","[CX-IMPORT] local backup imported $count scripts")
            leaveRepository(); browserTab=false; filterIndex=0; search.setText(""); refresh(); scroll.scrollTo(0,0)
            Toast.makeText(this,"Imported $count scripts; pick the browsers to use",Toast.LENGTH_LONG).show()
          }.show()
      }
    }.start()
  }

  private fun importDialog() {
    val input = EditText(android.view.ContextThemeWrapper(this,R.style.ScriptHubDialog)).apply { background=panel(soft,14); setTextColor(ink); setHintTextColor(muted); setPadding(dp(14),dp(12),dp(14),dp(12)); hint = "Script URL or target website"; setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI }
    AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Import from URL").setView(column().apply { setPadding(dp(24),dp(12),dp(24),dp(8)); addView(input,LinearLayout.LayoutParams(-1,-2)) })
      .setMessage("Supports .user.js links, Greasy Fork, Sleazy Fork, ScriptCat, GitHub, GitLab, Gist and custom HTTPS source links. For a normal website you can search for matching scripts.")
      .setNegativeButton("Cancel",null).setNeutralButton("Paste source") { _,_ ->
        val source=EditText(this).apply { minLines=5; hint="// ==UserScript=="; inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE }
        AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Paste script source").setView(source).setNegativeButton("Cancel",null).setPositiveButton("Import") { _,_ ->
          val value=source.text.toString().removePrefix("\uFEFF")
          if(value.toByteArray(Charsets.UTF_8).size<=ScriptPolicyProvider.MAX_SOURCE) previewImport(value) else Toast.makeText(this,"Script exceeds 5 MiB",Toast.LENGTH_LONG).show()
        }.show()
      }
      .setPositiveButton("Parse and import") { _,_ -> downloadScript(input.text.toString()) }.show()
  }
  private fun searchSite(value: String) {
    val site = android.net.Uri.parse(if (value.contains("://")) value else "https://$value").host.orEmpty()
    if (site.isBlank()) { Toast.makeText(this,"Enter a valid website",Toast.LENGTH_SHORT).show(); return }
    val url = "https://greasyfork.org/zh-CN/scripts/by-site/" + android.net.Uri.encode(site)
    runCatching { startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url))) }
      .onFailure { Toast.makeText(this,"Cannot open the script search",Toast.LENGTH_SHORT).show() }
  }
  private fun downloadScript(value: String) {
    val raw = value.trim()
    if(raw.startsWith("// ==UserScript==")) { previewImport(raw); return }
    val uri = android.net.Uri.parse(if (raw.contains("://")) raw else "https://$raw")
    val host = uri.host.orEmpty().lowercase()
    val parts = uri.pathSegments
    val targets = linkedSetOf<String>()
    val fork = listOf("greasyfork.org","sleazyfork.org").firstOrNull { host==it || host=="www.$it" || host=="update.$it" }
    val direct=uri.path.orEmpty().endsWith(".js",true)
    if(direct) targets.add(uri.toString())
    if(fork!=null) {
      val i=parts.indexOf("scripts")
      val id=parts.getOrNull(i+1)?.substringBefore('-')?.takeIf { i>=0 && it.isNotEmpty() && it.all(Char::isDigit) }
      if(id!=null) {
        targets.add("https://$fork/scripts/$id/code/script.user.js")
        targets.add("https://update.$fork/scripts/$id/script.user.js")
      }
    } else if(host=="scriptcat.org" || host=="www.scriptcat.org") {
      val i=parts.indexOfFirst { it == "script" || it == "script-show-page" }
      val id=parts.getOrNull(i+1)?.takeIf { i>=0 && it.isNotEmpty() && it.all(Char::isDigit) }
      if(id!=null) targets.add("https://scriptcat.org/scripts/code/$id/script.user.js")
    } else if(host=="github.com" && parts.size>=5 && parts[2] in listOf("blob","raw")) {
      targets.clear()
      targets.add("https://raw.githubusercontent.com/"+(parts.take(2)+parts.drop(3)).joinToString("/") { android.net.Uri.encode(it) })
    } else if(host=="gitlab.com" && parts.contains("blob")) {
      targets.clear()
      targets.add(uri.toString().replace("/-/blob/","/-/raw/"))
    } else if(host=="gist.github.com" && parts.size>=2 && !direct) {
      targets.add("https://gist.githubusercontent.com/"+parts.take(2).joinToString("/") { android.net.Uri.encode(it) }+"/raw")
    }
    if(targets.isEmpty()) targets.add(uri.toString())
    val progress = AlertDialog.Builder(this,R.style.ScriptHubDialog).setMessage("Downloading script…").setCancelable(false).show()
    Thread {
      fun fetch(target:String):String {
        var url=java.net.URL(java.net.URI(target.replace(" ","%20")).toASCIIString())
        repeat(8) {
          require(url.protocol=="https" && url.userInfo==null) { "HTTPS downloads only" }
          val conn=url.openConnection() as java.net.HttpURLConnection
          try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=20000; conn.readTimeout=30000
            conn.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            conn.setRequestProperty("Accept","application/javascript, text/javascript, text/plain, */*;q=0.5")
            conn.setRequestProperty("Connection","close")
            val status=conn.responseCode
            if(status in listOf(301,302,303,307,308)) {
              url=java.net.URL(url,requireNotNull(conn.getHeaderField("Location")))
            } else {
              if(status==429 || status>=500) throw java.io.IOException("HTTP $status")
              require(status in 200..299) { "HTTP $status" }
              val out=java.io.ByteArrayOutputStream()
              conn.inputStream.use { stream ->
                val buffer=ByteArray(8192)
                while(true) {
                  val n=stream.read(buffer)
                  if(n<0) break
                  require(out.size()+n<=ScriptPolicyProvider.MAX_SOURCE) { "Script exceeds 5 MiB" }
                  out.write(buffer,0,n)
                }
              }
              val source=out.toString("UTF-8").removePrefix("\uFEFF")
              require(source.contains("// ==UserScript==")) { "Response is not a userscript (page or challenge?)" }
              return source
            }
          } finally { conn.disconnect() }
        }
        error("Too many redirects")
      }
      val result=runCatching {
        var last:Exception?=null
        var source:String?=null
        for(target in targets) {
          for(attempt in 0..1) {
            try { source=fetch(target); break }
            catch(e:Exception) {
              last=e
              org.matrix.chromext.utils.LogRecorder.writeLocal(this,"WARN","[CX-IMPORT] "+java.net.URL(target).host+" attempt="+(attempt+1)+" "+e.javaClass.simpleName+": "+e.message)
              if(e !is java.io.IOException || e is javax.net.ssl.SSLHandshakeException) break
              if(attempt==0) Thread.sleep(600)
            }
          }
          if(source!=null) break
        }
        source ?: throw (last ?: java.io.IOException("Download failed"))
      }
      runOnUiThread {
        if (isFinishing || isDestroyed) return@runOnUiThread
        progress.dismiss()
        result.onSuccess { previewImport(it) }.onFailure {
          org.matrix.chromext.utils.LogRecorder.writeLocal(this,"ERROR","[CX-IMPORT] "+it.javaClass.simpleName+": "+it.message)
          AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Import failed").setMessage((it.message ?: "Unknown error")+"\n\nYou can retry, or download the file in a browser and import it locally.").setNeutralButton("Open in browser") { _,_ -> runCatching { startActivity(Intent(Intent.ACTION_VIEW,uri)) } }.setNegativeButton("Close",null).setPositiveButton("Retry") { _,_ -> downloadScript(raw) }.show()
        }
      }
    }.start()
  }

  private fun showSource(title: String, source: String, back: (() -> Unit)? = null) {
    val pageSize=24000
    val pages=mutableListOf<Int>(0)
    while(pages.last()<source.length) {
      var end=minOf(pages.last()+pageSize,source.length)
      if(end<source.length && Character.isHighSurrogate(source[end-1])) end--
      pages.add(end)
    }
    if(pages.size==1) pages.add(0)
    var page=0
    val body=column().apply { setPadding(dp(16),dp(8),dp(16),dp(12)) }
    val info=label("",12f)
    body.addView(info)
    val editor=EditText(this).apply {
      setTextColor(ink); textSize=12f; typeface=Typeface.MONOSPACE
      background=panel(soft,12); setPadding(dp(12),dp(12),dp(12),dp(12))
      gravity=android.view.Gravity.TOP or android.view.Gravity.START
      inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
      keyListener=null; setTextIsSelectable(true); isFocusable=true; isFocusableInTouchMode=true
      showSoftInputOnFocus=false; isCursorVisible=false
      setHorizontallyScrolling(false)
    }
    body.addView(editor,LinearLayout.LayoutParams(-1, minOf(dp(420),resources.displayMetrics.heightPixels/2)))
    fun copy(value:String) {
      if(value.toByteArray(Charsets.UTF_8).size>256*1024) {
        Toast.makeText(this,"Source too large; use Export scripts to save the full file",Toast.LENGTH_LONG).show(); return
      }
      runCatching {
        getSystemService(android.content.ClipboardManager::class.java)
          .setPrimaryClip(android.content.ClipData.newPlainText("Script source",value))
      }.onSuccess { Toast.makeText(this,"Copied",Toast.LENGTH_SHORT).show() }
       .onFailure { Toast.makeText(this,"Copy failed; use Export scripts",Toast.LENGTH_LONG).show() }
    }
    fun render() {
      editor.setText(source.substring(pages[page],pages[page+1]))
      editor.scrollTo(0,0)
      info.text="Page ${page+1} / ${pages.size-1} · long-press to select text"
    }
    body.addView(LinearLayout(this).apply {
      addView(action("Previous") { if(page>0) { page--; render() } },LinearLayout.LayoutParams(0,-2,1f))
      addView(action("Next") { if(page<pages.size-2) { page++; render() } },LinearLayout.LayoutParams(0,-2,1f))
    })
    body.addView(action("Copy selection") {
      val a=editor.selectionStart; val b=editor.selectionEnd
      if(a>=0 && b>=0 && a!=b) copy(editor.text.substring(minOf(a,b),maxOf(a,b)))
      else Toast.makeText(this,"Long-press to select text first",Toast.LENGTH_SHORT).show()
    })
    body.addView(action("Copy all") { copy(source) })
    render()
    AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle(title).setView(body)
      .setPositiveButton(if(back==null) "Close" else "Back") { _,_ -> back?.invoke() }
      .show().window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
  }

  private fun previewImport(source: String) {
    val header = Regex("""// ==UserScript==\r?\n([\s\S]*?)\r?\n// ==/UserScript==\s+""").find(source)
    val metadata = header?.groupValues?.get(1)?.lineSequence()?.mapNotNull {
      Regex("""^//\s+@([\w-]+)\s+(.+)""").matchEntire(it)?.let { m -> m.groupValues[1] to m.groupValues[2] }
    }?.toList().orEmpty()
    fun field(key: String, fallback: String) = metadata.lastOrNull { it.first == key }?.second ?: fallback
    val matches = metadata.filter { it.first == "match" || it.first == "include" }.map { it.second }
    if (header == null || matches.isEmpty()) {
      AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Invalid script").setMessage("Missing userscript metadata or match rules").setPositiveButton("Close",null).show(); return
    }
    val name = field("name","sample").replace(":","")
    val id = field("namespace","ChromeXt")+":"+name
    if (prefs.contains("source:$id")) {
      AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Update existing script")
        .setMessage("Overwrite the source with version "+field("version","unknown")+"? Browser assignment and enabled state are kept.")
        .setNeutralButton("View source") { _,_ -> showSource("New source",source) { previewImport(source) } }
        .setNegativeButton("Cancel",null).setPositiveButton("Update") { _,_ ->
          prefs.edit().putString("source:$id",source).putString("revision:$id",java.util.UUID.randomUUID().toString()).apply()
          refresh()
        }.show(); return
    }
    val targets = browsers()
    val selected = BooleanArray(targets.size)
    val grants = metadata.filter { it.first == "grant" }.joinToString("\n") { it.second }
    AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle(name+" · "+field("version","unknown"))
      .setMessage("Matches:\n"+matches.joinToString("\n")+"\n\nRequested permissions:\n"+grants.ifBlank { "none" }+"\n\nOnly import scripts you trust.")
      .setNeutralButton("View source") { _,_ ->
        showSource("Script source",source) { previewImport(source) }
      }.setNegativeButton("Cancel",null).setPositiveButton("Choose browsers") { _,_ ->
        AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Assign browsers (can change later)")
          .setMultiChoiceItems(targets.map { browserName(it) }.toTypedArray(),selected) { _,i,checked -> selected[i]=checked }
          .setNegativeButton("Cancel",null).setPositiveButton("Import") { _,_ ->
            val edit = prefs.edit().putString("source:$id",source).remove("deleted:$id").putString("revision:$id",java.util.UUID.randomUUID().toString())
            targets.forEachIndexed { i,pkg -> if (selected[i]) edit.putBoolean("assigned:$pkg:$id",true).putBoolean("enabled:$pkg:$id",true) }
            edit.apply()
            org.matrix.chromext.utils.LogRecorder.writeLocal(this,"INFO","[CX-IMPORT] saved script: $id")
            leaveRepository(); browserTab=false; filterIndex=0; search.setText(""); refresh(); scroll.scrollTo(0,0)
          }.show()
      }.show()
  }

  private fun browsers(): List<String> {
    val detected = packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),0).map { it.activityInfo.packageName }
    return (resources.getStringArray(R.array.xposedscope).toList()+detected).distinct().filter {
      packageManager.getLaunchIntentForPackage(it)!=null || prefs.contains("inventory:$it")
    }.sortedBy { browserName(it) }
  }
  private fun browserName(pkg: String) = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg,0)).toString() }.getOrDefault(pkg)
  private val inventory = mutableMapOf<String, Set<String>>()
  private fun installed(pkg: String, id: String) = id in inventory.getOrPut(pkg) {
    runCatching {
      val data = JSONArray(prefs.getString("inventory:$pkg","[]"))
      (0 until data.length()).map { data.optString(it) }.toSet()
    }.getOrDefault(emptySet())
  }
  private fun enabled(pkg: String,id: String) = prefs.getBoolean("enabled:$pkg:$id",true) &&
      (installed(pkg,id) || prefs.getBoolean("assigned:$pkg:$id",false))

  private fun switchFor(pkg: String, id: String, name: String) = Switch(this).apply {
    text = name
    textSize = 15f
    setTextColor(ink)
    minHeight = dp(52)
    setPadding(dp(16),dp(6),dp(16),dp(6))
    showText = false
    switchPadding = dp(10)
    switchMinWidth = dp(50)
    setSplitTrack(false)
    thumbTintList = null
    trackTintList = null
    thumbDrawable = android.graphics.drawable.InsetDrawable(
        panel(Color.WHITE,14).apply { setSize(dp(26),dp(26)) }, dp(2))
    trackDrawable = android.graphics.drawable.StateListDrawable().apply {
      addState(intArrayOf(android.R.attr.state_checked),panel(Color.parseColor("#34C759"),16).apply {
        setSize(dp(50),dp(30))
      })
      addState(intArrayOf(),panel(tone("#D1D1D6","#48484A"),16).apply { setSize(dp(50),dp(30)) })
    }
    isChecked = this@ScriptManagerActivity.enabled(pkg,id)
    setOnCheckedChangeListener { _,checked ->
      prefs.edit().putBoolean("assigned:$pkg:$id",checked).putBoolean("enabled:$pkg:$id",checked).apply()
      this@ScriptManagerActivity.scroll.post { if (!isFinishing && !isDestroyed) refresh() }
    }
  }
  private fun ids() = prefs.all.keys.filter { it.startsWith("source:") }.map { it.removePrefix("source:") }.sorted()
  private fun deleteScript(id:String) {
    AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Delete script")
      .setMessage("Delete "+id.substringAfterLast(':')+" from ScriptHub and synced browsers?")
      .setNegativeButton("Cancel",null).setPositiveButton("Delete") { _,_ ->
        val edit=prefs.edit().remove("source:$id").remove("revision:$id").putBoolean("deleted:$id",true)
        for(key in prefs.all.keys) if((key.startsWith("assigned:") || key.startsWith("enabled:")) && key.substringAfter(':').substringAfter(':')==id) edit.remove(key)
        edit.apply(); refresh()
      }.show()
  }
  private fun editScript(id:String) {
    val original=prefs.getString("source:$id",null) ?: return
    val pages=mutableListOf<String>()
    var offset=0
    while(offset<original.length) {
      var end=minOf(offset+24000,original.length)
      if(end<original.length && Character.isHighSurrogate(original[end-1])) end--
      pages.add(original.substring(offset,end)); offset=end
    }
    if(pages.isEmpty()) pages.add("")
    var page=0
    val body=column().apply { setPadding(dp(16),dp(8),dp(16),dp(8)) }
    val info=label("",12f)
    body.addView(info)
    val editor=EditText(this).apply {
      textSize=12f; typeface=android.graphics.Typeface.MONOSPACE; setTextColor(ink)
      background=panel(soft,12)
      setPadding(dp(12),dp(12),dp(12),dp(12))
      gravity=android.view.Gravity.TOP or android.view.Gravity.START
      inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
      setHorizontallyScrolling(false)
    }
    body.addView(editor,LinearLayout.LayoutParams(-1,minOf(dp(380),resources.displayMetrics.heightPixels/2)))
    fun render() { info.text="Page ${page+1} / ${pages.size}"; editor.setText(pages[page]); editor.setSelection(0) }
    fun move(delta:Int) { val next=page+delta; if(next in pages.indices) { pages[page]=editor.text.toString(); page=next; render() } }
    body.addView(LinearLayout(this).apply {
      addView(action("Previous") { move(-1) },LinearLayout.LayoutParams(0,-2,1f))
      addView(action("Next") { move(1) },LinearLayout.LayoutParams(0,-2,1f))
    })
    render()
    val dialog=AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Edit script").setView(body)
      .setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
    dialog.setOnShowListener {
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        pages[page]=editor.text.toString()
        val source=pages.joinToString("")
        if(backupId(source)!=id) {
          Toast.makeText(this,"Script is invalid, too large, or its identity changed",Toast.LENGTH_LONG).show()
        } else if(prefs.getString("source:$id",null)!=original) {
          Toast.makeText(this,"Script changed; reopen the editor",Toast.LENGTH_LONG).show()
        } else {
          prefs.edit().putString("source:$id",source).putString("revision:$id",java.util.UUID.randomUUID().toString()).apply()
          dialog.dismiss(); refresh()
        }
      }
    }
    dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    dialog.show()
  }
  private val gesturePrefs by lazy { getSharedPreferences("scripthub_ui",0) }
  private fun gestureSettings() {
    val options=arrayOf("Edit script","Delete script","No gesture")
    val values=arrayOf("edit","delete","none")
    val body=column().apply { setPadding(dp(20),dp(8),dp(20),dp(8)) }
    fun picker(title:String,key:String,fallback:String):Spinner {
      body.addView(label(title,14f,true))
      return Spinner(this).apply {
        adapter=ArrayAdapter(this@ScriptManagerActivity,android.R.layout.simple_spinner_dropdown_item,options)
        setSelection(values.indexOf(gesturePrefs.getString(key,fallback)).coerceAtLeast(0))
        body.addView(this,LinearLayout.LayoutParams(-1,dp(52)))
      }
    }
    val left=picker("Swipe left","swipe_left","edit")
    val right=picker("Swipe right","swipe_right","delete")
    AlertDialog.Builder(this,R.style.ScriptHubDialog).setTitle("Gesture settings").setView(body)
      .setNeutralButton("Restore defaults") { _,_ -> gesturePrefs.edit().remove("swipe_left").remove("swipe_right").apply(); refresh() }
      .setNegativeButton("Cancel",null).setPositiveButton("Save") { _,_ ->
        gesturePrefs.edit().putString("swipe_left",values[left.selectedItemPosition]).putString("swipe_right",values[right.selectedItemPosition]).apply()
        refresh()
      }.show()
  }
  private fun swipeCard(id:String, content:View):View {
    val ctx=this
    val width=dp(88)
    val left=gesturePrefs.getString("swipe_left","edit") ?: "edit"
    val right=gesturePrefs.getString("swipe_right","delete") ?: "delete"
    if(left=="none" && right=="none") return content
    var rightAction:View?=null
    var leftAction:View?=null
    fun reveal(value:Float) {
      content.translationX=value
      rightAction?.visibility=if(value>0f) View.VISIBLE else View.INVISIBLE
      leftAction?.visibility=if(value<0f) View.VISIBLE else View.INVISIBLE
    }
    val frame=object:FrameLayout(ctx) {
      var touchStartX=0f; var touchStartY=0f; var initial=0f; var dragging=false
      override fun onInterceptTouchEvent(e:android.view.MotionEvent):Boolean {
        when(e.actionMasked) {
          0 -> { touchStartX=e.x; touchStartY=e.y; content.animate().cancel(); initial=content.translationX; dragging=false }
          2 -> if((initial!=0f || (e.x>touchStartX && right!="none") || (e.x<touchStartX && left!="none")) && kotlin.math.abs(e.x-touchStartX)>dp(16) && kotlin.math.abs(e.x-touchStartX)>kotlin.math.abs(e.y-touchStartY)*1.5f) {
            dragging=true; parent.requestDisallowInterceptTouchEvent(true); return true
          }
        }
        return false
      }
      override fun onTouchEvent(e:android.view.MotionEvent):Boolean {
        when(e.actionMasked) {
          2 -> reveal((initial+e.x-touchStartX).coerceIn(if(left=="none") 0f else -width.toFloat(),if(right=="none") 0f else width.toFloat()))
          1,3 -> { reveal(if(e.actionMasked==3) 0f else when { content.translationX>width/2 -> width.toFloat(); content.translationX< -width/2 -> -width.toFloat(); else -> 0f }); parent.requestDisallowInterceptTouchEvent(false); dragging=false }
        }
        return true
      }
    }
    fun addGesture(kind:String,gravity:Int) {
      if(kind=="none") return
      val button=Button(this).apply {
        visibility=View.INVISIBLE; stateListAnimator=null; elevation=0f; translationZ=0f
        text=if(kind=="delete") "Delete" else "Edit"
        setTextColor(Color.WHITE)
        backgroundTintList=null
        background=touch(if(kind=="delete") destructive else accent,0)
        setOnClickListener { if(kind=="delete") deleteScript(id) else editScript(id) }
      }
      frame.addView(button,FrameLayout.LayoutParams(width,-1,gravity))
      if(gravity==android.view.Gravity.LEFT) rightAction=button else leftAction=button
    }
    addGesture(right,android.view.Gravity.LEFT)
    addGesture(left,android.view.Gravity.RIGHT)
    content.elevation=0f; content.translationZ=0f
    frame.clipChildren=true
    frame.addView(content,FrameLayout.LayoutParams(-1,-2))
    reveal(0f)
    return frame
  }
  private fun entry(name: String, detail: String, icon: ImageView, expanded: Boolean,
      select: () -> Unit, contents: LinearLayout.() -> Unit): LinearLayout {
    val item = column().apply { setBackgroundColor(surface) }
    val header = row().apply {
      minimumHeight = dp(76)
      setPadding(dp(14),dp(12),dp(14),dp(12))
      isFocusable = true
      background = touch(surface,0)
      addView(icon,LinearLayout.LayoutParams(dp(40),dp(40)).apply { marginEnd = dp(12) })
      val labels = column()
      labels.addView(label(name,17f,true).apply {
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
      })
      labels.addView(label(detail,13f).apply {
        setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
      },full(4))
      addView(labels,weight())
      addView(ImageView(context).apply {
        setImageDrawable(Glyph("next",muted))
        rotation = if (expanded) 90f else 0f
      },LinearLayout.LayoutParams(dp(16),dp(16)).apply { marginStart = dp(8) })
      setOnClickListener { select(); refresh() }
    }
    item.addView(header, full())
    if (expanded) {
      item.addView(rule(14))
      item.contents()
    }
    return item
  }

  private fun scriptIcon(id: String) = ImageView(this).apply {
    val colors = listOf("#007AFF","#5856D6","#0A9574","#E56B13","#AF52DE","#D94269")
    background = panel(Color.parseColor(colors[Math.floorMod(id.hashCode(),colors.size)]),11)
    setImageDrawable(Glyph("code",Color.WHITE))
    scaleType = ImageView.ScaleType.CENTER
  }

  private fun refresh() {
    if (!::list.isInitialized) return
    navButtons.forEachIndexed { i, button ->
      val active = i == (if (inRepository) 3 else if (browserTab) 1 else 0)
      val color = if (active) accent else muted
      (button.getChildAt(0) as ImageView).setImageDrawable(Glyph(icons[i],color))
      (button.getChildAt(1) as TextView).setTextColor(color)
      button.isSelected = active
    }
    if (inRepository) return
    list.removeAllViews()
    inventory.clear()
    heading.text = if (browserTab) "Browsers" else "Scripts"
    search.hint = if (browserTab) "Search name or package" else "Search script or namespace"
    segments.visibility = if (browserTab) View.GONE else View.VISIBLE
    for (i in 0 until segments.childCount) {
      val selected = i == filterIndex
      (segments.getChildAt(i) as TextView).apply {
        isSelected = selected
        setTextColor(ink)
        setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        background = panel(if (selected) tone("#FFFFFF","#636366") else Color.TRANSPARENT,9)
        elevation = if (selected) dp(1).toFloat() else 0f
      }
    }
    val browsers = browsers()
    val ids = ids()
    val active = ids.filter { id -> browsers.any { enabled(it,id) } }.toSet()
    summary.text = if (browserTab)
        "${browsers.size} total  ·  ${browsers.count { prefs.contains("inventory:$it") }} synced"
        else "${ids.size} scripts  ·  ${active.size} enabled  ·  ${browsers.size} browsers"
    val q = search.text.toString().trim()
    val group = column().apply {
      background = panel(surface,18)
      clipToOutline = true
    }
    fun addItem(view: View) {
      if (group.childCount != 0) group.addView(rule(66))
      group.addView(view,full())
    }
    if (browserTab) {
      for (pkg in browsers) {
        val name = browserName(pkg)
        if (!name.contains(q,true) && !pkg.contains(q,true)) continue
        val icon = ImageView(this).apply {
          setImageDrawable(runCatching { packageManager.getApplicationIcon(pkg) }
              .getOrElse { Glyph("globe",accent) })
        }
        val synced = prefs.contains("inventory:$pkg")
        val detail = "${ids.count { enabled(pkg,it) }} scripts enabled  ·  " + if (synced) "Synced" else "Not synced"
        val open = expandedBrowser == pkg
        addItem(entry(name,detail,icon,open,{ expandedBrowser = if (open) null else pkg }) {
          addView(label(pkg + if (synced) "" else "\nCheck the LSPosed scope",13f).apply {
            setPadding(dp(16),dp(12),dp(16),dp(8))
          })
          for (id in ids) addView(switchFor(pkg,id,id.substringAfterLast(':')),full())
          addView(rule(14))
          val actions = row()
          packageManager.getLaunchIntentForPackage(pkg)?.let { launch ->
            actions.addView(action("Open browser") { startActivity(launch) },weight())
          }
          actions.addView(action("Compat log") { openLogs() },weight())
          addView(actions,full())
        })
      }
    } else {
      for (id in ids) {
        if (!id.contains(q,true) || (filterIndex == 1 && id !in active) ||
            (filterIndex == 2 && id in active)) continue
        val source = prefs.getString("source:$id","").orEmpty()
        val version = source.lineSequence().take(120).firstOrNull { it.trimStart().startsWith("// @version ") }
            ?.substringAfter("@version")?.trim()
        val name = id.substringAfterLast(':')
        val count = browsers.count { enabled(it,id) }
        val detail = (if (count == 0) "Disabled" else "Enabled in $count browsers") +
            "  ·  " + (version?.let { "v$it" } ?: id.substringBeforeLast(':'))
        val open = expandedScript == id
        val item = entry(name,detail,scriptIcon(id),open,{ expandedScript = if (open) null else id }) {
          addView(label(id.substringBeforeLast(':'),13f).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(16),dp(12),dp(16),dp(4))
          })
          if (browsers.isEmpty()) addView(label("No browsers available to assign").apply {
            setPadding(dp(16),dp(12),dp(16),dp(12))
          })
          for (pkg in browsers) addView(switchFor(pkg,id,browserName(pkg) +
              if (installed(pkg,id)) " · installed" else " · assigned"),full())
          addView(rule(14))
          val actions = row()
          actions.addView(action("View source") { showSource(name,source) },weight())
          actions.addView(action("Edit") { editScript(id) },weight())
          actions.addView(action("Delete") { deleteScript(id) }.apply { setTextColor(destructive) },weight())
          addView(actions,full())
        }
        addItem(swipeCard(id,item))
      }
    }
    if (group.childCount == 0) {
      val empty = column().apply {
        gravity = Gravity.CENTER
        setPadding(dp(18),dp(32),dp(18),dp(30))
      }
      val filtered = q.isNotEmpty() || (!browserTab && filterIndex != 0)
      empty.addView(ImageView(this).apply {
        setImageDrawable(Glyph(if (filtered) "search" else if (browserTab) "globe" else "file",accent))
        background = panel(soft,20)
        scaleType = ImageView.ScaleType.CENTER
      },LinearLayout.LayoutParams(dp(60),dp(60)))
      empty.addView(label(when {
        filtered -> "No matches"
        browserTab -> "No browsers found"
        else -> "No scripts yet"
      },19f,true).apply { gravity = Gravity.CENTER },full(15,5))
      empty.addView(label(when {
        filtered -> "Try another keyword or clear the filter"
        browserTab -> "Install a browser, then check the LSPosed scope"
        else -> "Add your first script from a link or local file"
      }).apply { gravity = Gravity.CENTER },full(0,12))
      empty.addView(action(when {
        filtered -> "Clear filter"
        browserTab -> "View logs"
        else -> "Import scripts"
      }) {
        when {
          filtered -> { filterIndex = 0; search.setText(""); refresh() }
          browserTab -> openLogs()
          else -> chooseImport()
        }
      }.apply {
        background = touch(primaryFill,24)
        setTextColor(Color.WHITE)
        setPadding(dp(28),dp(8),dp(28),dp(8))
      },LinearLayout.LayoutParams(-2,-2))
      group.addView(empty,full())
    }
    list.addView(group,full())
  }
}
