package org.matrix.chromext.hook

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.matrix.chromext.BuildConfig
import org.matrix.chromext.utils.*
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.wrap.DexMethod
import org.json.JSONArray
import org.json.JSONObject

/** All new feature groups own their handles and fail independently of script injection. */
internal object EnhancementRuntime {
  private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "CX-Enhance").apply { isDaemon = true } }
  private val main = Handler(Looper.getMainLooper())
  private val states = ConcurrentHashMap<String, String>()
  private val groups = HashMap<String, Group>()
  @Volatile private var started = false
  private var lastScan = 0L
  private var lastConfig = emptyMap<String, Boolean>()
  private var lastHeartbeat = 0L
  private var nativeLoaded = false
  private var app: Application? = null
  private val watched = WeakHashMap<ScrollView, Boolean>()

  private class Group {
    private val handles = LinkedHashMap<Executable, Unhook>()
    private var closed = false
    @Synchronized fun add(member: Executable, install: () -> Unhook) {
      if (closed || handles.containsKey(member)) return
      member.isAccessible = true
      handles[member] = install()
    }
    @Synchronized fun close() {
      closed = true
      for (handle in handles.values.toList().asReversed()) runCatching { handle.unhook() }
      handles.clear()
    }
  }
  @Synchronized private fun install(name: String, task: (Group) -> Unit) {
    if (groups.containsKey(name)) return
    val group = Group()
    val start = SystemClock.elapsedRealtime()
    try {
      task(group); groups[name] = group
      states[name] = "已安装（待实际命中）"
      Log.i("[CX-ENHANCE] installed $name durationMs=" + (SystemClock.elapsedRealtime() - start))
    } catch (t: Throwable) {
      group.close()
      states[name] = "未适配：" + t.javaClass.simpleName
      Log.w("[CX-ENHANCE] unavailable $name " + t.javaClass.simpleName)
    }
  }
  @Synchronized private fun remove(name: String) {
    groups.remove(name)?.close()
    states[name] = "已关闭"
  }
  fun hit(name: String) {
    if (states.put(name, "已实际命中") != "已实际命中") Log.i("[CX-ENHANCE] hit $name")
  }
  private fun publish(context: Context) {
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    val summary = "夸克 " + version + " · " + android.os.Build.VERSION.RELEASE + "\n" +
        states.toSortedMap().entries.joinToString("\n") { it.key + "：" + it.value }
    EnhancementConfig.publish(context, summary)
  }

  fun initialize(application: Application) {
    if (started) return
    started = true
    app = application
    MslNetworkExtension.install(application.classLoader)
    // Install a verified or cached UC/U4 profile before browser initialization.
    FoxyDirectExtension.applySetting(EnhancementConfig.enabled("foxyDirect"))
    runCatching { FoxyDirectExtension.initialize(application) }
        .onFailure { Log.ex(it, "[WebUnlock] Foxy direct network initialization failed") }
    install("原生设置入口") { group -> nativeSettings(application.classLoader, group) }
    // Register non-DEX lifecycle hooks early for already-enabled features.
    if (EnhancementConfig.enabled("web")) install("网页推广弹窗") { group ->
      PromotionWeb.install(application.classLoader) { member, setup -> group.add(member, setup) }
    }
    if (EnhancementConfig.enabled("download")) install("下载增强") { group ->
      EnhancedDownloads.install(application.classLoader) { member, setup -> group.add(member, setup) }
    }
    if (EnhancementConfig.enabled("performance")) monitor()
    // Keep DEX scanning off Application.attach and the UI thread.
    worker.scheduleWithFixedDelay({
      runCatching {
        val config = EnhancementConfig.refresh(application)
        WebUnlockExtension.applySetting(EnhancementConfig.enabled("restriction"))
        FoxyDirectExtension.applySetting(EnhancementConfig.enabled("foxyDirect"))
        states["网址限制开关"] = if (WebUnlockExtension.isEnabled()) "已开启（不代表全部检测路径命中）" else "已恢复原生检测"
        states["网址检测诊断"] = WebUnlockExtension.diagnosticStatus()
        if (config != null) {
          val force = config.getLong("scan") > lastScan
          lastScan = config.getLong("scan")
          val flags = EnhancementConfig.snapshot()
          if (force || flags != lastConfig) {
            if (force) {
              clearCache(application)
              listOf("CMS 推广弹窗", "网页推广弹窗", "下载增强").forEach { remove(it) }
            }
            if (force || (flags["foxyDirect"] == true &&
                lastConfig["foxyDirect"] != true && !FoxyDirectExtension.isReady())) {
              FoxyDirectExtension.scan(application) { loadDex() }
            }
            reconcile(application, force)
            if (force || (flags["performance"] == true && lastConfig["performance"] != true)) monitor()
            lastConfig = flags
          }
        } else {
          listOf("CMS 推广弹窗", "网页推广弹窗", "下载增强").forEach { remove(it) }
          lastConfig = emptyMap()
        }
        states["网络直连（MSL）"] = MslNetworkExtension.status()
        states["网页直连（Foxy）"] = FoxyDirectExtension.status()
        if (SystemClock.elapsedRealtime() - lastHeartbeat >= 4000) {
          publish(application); lastHeartbeat = SystemClock.elapsedRealtime()
        }
      }.onFailure { Log.w("[CX-ENHANCE] worker: " + it.javaClass.simpleName) }
    }, 0, 2, TimeUnit.SECONDS)
  }

  private fun reconcile(context: Context, force: Boolean) {
    val loader = context.classLoader
    if (EnhancementConfig.enabled("cms")) install("CMS 推广弹窗") { group ->
      val method = resolveCms(context, loader)
      group.add(method) { method.hookAfter { p ->
        if (EnhancementConfig.enabled("cms") && p.args.firstOrNull() == "cms_cloud_drive_activity_window" && p.result is String) {
          val original = p.result as String
          val cleaned = stripMarketing(original)
          if (cleaned != original) { p.result = cleaned; hit("CMS 推广弹窗") }
        }
      } }
    } else remove("CMS 推广弹窗")
    if (EnhancementConfig.enabled("web")) install("网页推广弹窗") { group ->
      PromotionWeb.install(loader) { member, setup -> group.add(member, setup) }
    } else remove("网页推广弹窗")
    if (EnhancementConfig.enabled("download")) install("下载增强") { group ->
      EnhancedDownloads.install(loader) { member, setup -> group.add(member, setup) }
    } else remove("下载增强")
    if (force) {
      MslNetworkExtension.install(loader)
      structuralScan(loader)
      remove("原生设置入口")
      install("原生设置入口") { group -> nativeSettings(loader, group) }
    }
    if (force && !EnhancementConfig.enabled("cms")) {
      states["DexKit 扫描"] = runCatching { resolveCms(context, loader); "CMS 定位通过（仅扫描）" }
          .getOrElse { "CMS 未适配：" + it.javaClass.simpleName }
    }
  }

  // Read-only contract verification also works when all optional switches are disabled.
  private fun structuralScan(loader: ClassLoader) {
    fun checkTarget(name: String, block: () -> Boolean) {
      states["扫描 · " + name] = runCatching { if (block()) "签名校验通过" else "签名不匹配" }
          .getOrElse { "未定位：" + it.javaClass.simpleName }
    }
    checkTarget("夸克设置") {
      ScrollView::class.java.isAssignableFrom(Class.forName("com.ucpro.feature.setting.view.settingview.MainSettingView", false, loader))
    }
    checkTarget("UC/U4 网页") {
      val type = Class.forName("com.uc.webview.export.WebView", false, loader)
      type.methods.any { it.name == "loadUrl" && it.parameterTypes.contentEquals(arrayOf(String::class.java)) } &&
          type.methods.any { it.name == "evaluateJavascript" && it.parameterCount == 2 }
    }
    checkTarget("推广注入接口") {
      val ext = Class.forName("com.uc.webview.export.extension.UCExtension", false, loader)
      ext.methods.any { it.name == "setInjectJSProvider" && it.parameterCount == 2 }
    }
    checkTarget("下载接口") {
      val type = Class.forName("com.uc.webview.export.WebView", false, loader)
      type.methods.any { it.name == "setDownloadListener" && it.parameterCount == 1 &&
          it.parameterTypes[0].isInterface && it.parameterTypes[0].methods.any { callback ->
            callback.name == "onDownloadStart" && callback.parameterCount == 5
          } }
    }
  }

  private fun nativeSettings(loader: ClassLoader, group: Group) {
    val type = Class.forName("com.ucpro.feature.setting.view.settingview.MainSettingView", false, loader)
    require(ScrollView::class.java.isAssignableFrom(type))
    for (ctor in type.declaredConstructors) group.add(ctor) { ctor.hookAfter { p ->
      val scroll = p.thisObject as? ScrollView ?: return@hookAfter
      scroll.post { attachEntry(scroll) }
    } }
  }
  private fun attachEntry(scroll: ScrollView) {
    if (watched.put(scroll, true) != null) return
    fun ensure() {
      val body = scroll.getChildAt(0) as? LinearLayout ?: return
      if (body.orientation != LinearLayout.VERTICAL) return
      if (body.findViewWithTag<View>("scripthub.enhancement.entry") != null) return
      val row = TextView(scroll.context).apply {
        tag = "scripthub.enhancement.entry"
        text = "ScriptHub 浏览器增强  ›"
        textSize = 16f
        gravity = android.view.Gravity.CENTER_VERTICAL
        val pad = (16 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        isClickable = true
        isFocusable = true
        setOnClickListener { runCatching { EnhancementConfig.show(context) }.onFailure { Log.w("[CX-ENHANCE] settings unavailable") } }
      }
      body.addView(row, 0, ViewGroup.LayoutParams(-1, -2))
      hit("原生设置入口")
    }
    val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> ensure() }
    scroll.addOnLayoutChangeListener(listener)
    ensure()
  }

  private fun clearCache(ctx: Context) {
    ctx.getSharedPreferences("cx_dex_cache", 0).edit().clear().commit()
  }

  private fun fingerprint(ctx: Context): String {
    val paths = listOf(ctx.applicationInfo.sourceDir) + ctx.applicationInfo.splitSourceDirs.orEmpty()
    return BuildConfig.VERSION_CODE.toString() + "|" + paths.joinToString("|") { path ->
      val f = File(path); path + ":" + f.length() + ":" + f.lastModified()
    }
  }
  private fun loadDex() {
    if (nativeLoaded) return
    val info = checkNotNull(ModernHookRuntime.module).moduleApplicationInfo
    val extracted = File(info.nativeLibraryDir, "libdexkit.so")
    if (extracted.isFile) System.load(extracted.absolutePath)
    else {
      val abis = if (android.os.Process.is64Bit()) android.os.Build.SUPPORTED_64_BIT_ABIS else android.os.Build.SUPPORTED_32_BIT_ABIS
      var loaded = false
      for (abi in abis) {
        if (runCatching { System.load(info.sourceDir + "!/lib/" + abi + "/libdexkit.so") }.isSuccess) { loaded = true; break }
      }
      check(loaded) { "DexKit native library not available" }
    }
    nativeLoaded = true
  }
  private fun resolveCms(ctx: Context, loader: ClassLoader): Method {
    val prefs = ctx.getSharedPreferences("cx_dex_cache", 0)
    val fingerprint = fingerprint(ctx)
    fun valid(m: Method) = m.declaringClass.name.startsWith("com.ucpro.feature.navigation.cms.") &&
        m.returnType == String::class.java && m.parameterTypes.contentEquals(arrayOf(String::class.java)) &&
        !java.lang.reflect.Modifier.isStatic(m.modifiers)
    if (prefs.getString("fingerprint", "") == fingerprint) {
      val descriptor = prefs.getString("cms", null)
      if (descriptor != null) {
        val cached = runCatching { DexMethod(descriptor).getMethodInstance(loader) }.getOrNull()
        if (cached != null && valid(cached)) { states["DexKit 扫描"] = "缓存命中"; return cached }
      }
    } else clearCache(ctx)
    loadDex()
    val start = SystemClock.elapsedRealtime()
    val found = linkedMapOf<String, Method>()
    for (path in listOf(ctx.applicationInfo.sourceDir) + ctx.applicationInfo.splitSourceDirs.orEmpty()) {
      val hasDex = java.util.zip.ZipFile(path).use { zip -> zip.entries().asSequence().any { it.name.matches(Regex("classes[0-9]*\\.dex")) } }
      if (!hasDex) continue
      val bridge = DexKitBridge.create(path)
      try {
        bridge.setThreadNum(2)
        val callers = bridge.findMethod { matcher { usingStrings("cmsCode") } }
        for (call in callers) for (candidate in call.invokes) {
          if (!candidate.className.startsWith("com.ucpro.feature.navigation.cms.")) continue
          val method = runCatching { candidate.getMethodInstance(loader) }.getOrNull() ?: continue
          if (!valid(method)) continue
          val anchors = candidate.declaredClass?.methods?.flatMap { it.usingStrings }.orEmpty().toSet()
          if (!anchors.containsAll(listOf("pack_file_save_path", "is_whole", "_icon", "_icon_night"))) continue
          found[candidate.descriptor] = method
        }
      } finally { bridge.close() }
    }
    check(found.size == 1) { "CMS target not unique: " + found.size }
    val (descriptor, method) = found.entries.single()
    prefs.edit().putString("fingerprint", fingerprint).putString("cms", descriptor).apply()
    states["DexKit 扫描"] = "唯一匹配 · " + (SystemClock.elapsedRealtime() - start) + "ms"
    return method
  }

  private fun stripMarketing(raw: String): String = runCatching {
    if (raw.length > 2_000_000) return raw
    val root = JSONObject(raw)
    val items = root.optJSONArray("items") ?: return raw
    var removed = 0
    for (i in 0 until items.length()) {
      val entry = items.optJSONObject(i) ?: continue
      val content = entry.optJSONArray("content") ?: continue
      val next = JSONArray()
      for (j in 0 until content.length()) {
        val value = content.get(j)
        val obj = value as? JSONObject
        // Restrict to identified promotional cards in this single marketing resource.
        val id = obj?.optString("id", "").orEmpty()
        val marketing = id == "88vip" || id == "videostudy" ||
            (id.isNotEmpty() && obj?.opt("pack_icon") is String)
        if (marketing) removed++ else next.put(value)
      }
      if (next.length() != content.length()) entry.put("content", next)
    }
    if (removed == 0) raw else root.toString()
  }.getOrDefault(raw)

  private val monitoring = java.util.concurrent.atomic.AtomicBoolean(false)
  private fun monitor() {
    if (!monitoring.compareAndSet(false, true)) return
    val start = SystemClock.elapsedRealtime()
    var last = start
    main.post(object : Runnable {
      override fun run() {
        val now = SystemClock.elapsedRealtime()
        if (now - start > 20000 || !EnhancementConfig.enabled("performance")) { monitoring.set(false); return }
        val delay = now - last
        if (delay >= 1000) Log.w("[CX-ENHANCE] main thread delayMs=" + delay)
        last = now
        main.postDelayed(this, 250)
      }
    })
  }
}
