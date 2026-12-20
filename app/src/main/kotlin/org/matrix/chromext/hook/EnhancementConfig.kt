package org.matrix.chromext.hook

import android.app.AlertDialog
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.*
import org.json.JSONObject
import org.matrix.chromext.utils.Log

/** Separate from script policies; only explicit, allowlisted settings are exchanged. */
internal object EnhancementConfig {
  val keys = linkedMapOf(
      "restriction" to "关闭夸克网址限制检测（实验性）",
      MslNetworkExtension.KEY to "网络直连（关闭 MSL，实验性）",
      "foxyDirect" to "网页直连（关闭 UC/U4 内置代理，实验性）",
      "cms" to "CMS 推广弹窗过滤",
      "web" to "网页推广弹窗过滤",
      "download" to "下载增强",
      "performance" to "启动性能诊断")
  private val endpoint = Uri.parse("content://org.matrix.chromext.diagnostics")
  private val fallback = Uri.parse("content://org.matrix.chromext.scriptpolicy")
  internal const val PREF = "browser_enhancement_v1"
  internal const val REMOTE = "scripthub_enhancement_v1"
  private const val CACHE = "scripthub_enhancement_cache_v1"
  private const val APP = "org.matrix.chromext"
  private const val QUARK = "com.quark.browser"
  private const val REVISION = "revision:"
  private val guarded = setOf("restriction", "foxyDirect", MslNetworkExtension.KEY)

  @Volatile private var flags = emptyMap<String, Boolean>()
  @Volatile private var source = "未读取"
  @Volatile private var lastError = ""
  fun enabled(key: String) = flags[key] == true
  fun snapshot() = flags.toMap()
  private fun local(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
  private fun cache(ctx: Context) = ctx.getSharedPreferences(CACHE, Context.MODE_PRIVATE)
  private fun now() = System.currentTimeMillis()

  @Synchronized
  fun provider(ctx: Context, caller: String, method: String, request: Bundle?): Bundle {
    require(caller == APP || caller == QUARK)
    val prefs = local(ctx)
    return when (method) {
      "enhancement_read" -> Bundle().apply {
        for (key in keys.keys) {
          putBoolean(key, prefs.getBoolean(key, false))
          putLong(REVISION + key, prefs.getLong(REVISION + key, 0))
        }
        putLong("scan", prefs.getLong("scan", 0))
        putString("status", prefs.getString("status", "尚未收到夸克运行状态"))
        putLong("heartbeat", prefs.getLong("heartbeat", 0))
      }
      "enhancement_write" -> {
        val edit = prefs.edit()
        for (key in keys.keys) if (request?.containsKey(key) == true) {
          val previous = prefs.getLong(REVISION + key, 0)
          val submitted = request.getLong(REVISION + key, 0)
          // An offline edit may not overwrite a newer change from the module app.
          if (submitted == 0L || submitted >= previous) {
            edit.putBoolean(key, request.getBoolean(key))
            edit.putLong(REVISION + key, maxOf(now(), previous + 1))
          }
        }
        check(edit.commit())
        Bundle.EMPTY
      }
      "enhancement_scan" -> {
        check(prefs.edit().putLong("scan", now()).commit())
        Bundle.EMPTY
      }
      "enhancement_status" -> {
        require(caller == QUARK)
        val status = request?.getString("status").orEmpty().take(8192)
        prefs.edit().putString("status", status).putLong("heartbeat", now()).apply()
        Bundle.EMPTY
      }
      else -> error("Unknown enhancement operation")
    }
  }

  private fun call(ctx: Context, operation: String, request: Bundle? = null): Bundle {
    if (ctx.packageName == APP) return provider(ctx, APP, operation, request)
    val resolver = ctx.contentResolver
    val primary = resolver.acquireUnstableContentProviderClient(endpoint)
    val client = primary ?: requireNotNull(resolver.acquireUnstableContentProviderClient(fallback)) {
      "Enhancement provider unavailable"
    }
    try { return requireNotNull(client.call(operation, null, request)) }
    finally { client.close() }
  }

  // App -> browser shared preferences are owned by LSPosed, independent of Android
  // provider visibility and the module application's lifetime.
  private fun shared(): Bundle? {
    val module = org.matrix.chromext.utils.ModernHookRuntime.module ?: return null
    val prefs = module.getRemotePreferences(REMOTE)
    if (prefs.getInt("schema", 0) != 1) return null
    return Bundle().apply {
      for (key in keys.keys) {
        putBoolean(key, prefs.getBoolean(key, false))
        putLong(REVISION + key, prefs.getLong(REVISION + key, 0))
      }
      putLong("scan", prefs.getLong("scan", 0))
    }
  }

  private fun pending(ctx: Context): Bundle {
    val prefs = cache(ctx)
    return Bundle().apply {
      for (key in keys.keys) if (prefs.contains("pending:" + key)) {
        putBoolean(key, prefs.getBoolean("pending:" + key, false))
        putLong(REVISION + key, prefs.getLong("pendingTime:" + key, 0))
      }
    }
  }
  private fun remember(ctx: Context, data: Bundle) {
    if (ctx.packageName != QUARK) return
    val prefs = cache(ctx)
    val edit = prefs.edit().putBoolean("initialized", true)
    for (key in keys.keys) {
      val rev = data.getLong(REVISION + key, 0)
      if (rev >= prefs.getLong(REVISION + key, 0)) {
        edit.putBoolean(key, data.getBoolean(key, false))
        edit.putLong(REVISION + key, rev)
      }
    }
    if (data.containsKey("scan")) edit.putLong("scan", maxOf(prefs.getLong("scan", 0), data.getLong("scan")))
    if (data.containsKey("status")) edit.putString("status", data.getString("status"))
    if (data.containsKey("heartbeat")) edit.putLong("heartbeat", data.getLong("heartbeat"))
    check(edit.commit())
  }
  private fun cached(ctx: Context): Bundle {
    val prefs = cache(ctx)
    return Bundle().apply {
      for (key in keys.keys) {
        putBoolean(key, prefs.getBoolean(key, false))
        putLong(REVISION + key, prefs.getLong(REVISION + key, 0))
        if (prefs.contains("pending:" + key) && prefs.getLong("pendingTime:" + key, 0) >= getLong(REVISION + key)) {
          putBoolean(key, prefs.getBoolean("pending:" + key, false))
        }
      }
      putLong("scan", prefs.getLong("scan", 0))
      putString("status", prefs.getString("status", "尚未收到夸克运行状态"))
      putLong("heartbeat", prefs.getLong("heartbeat", 0))
    }
  }

  @Synchronized
  fun refresh(ctx: Context): Bundle? {
    val direct = runCatching {
      if (ctx.packageName == QUARK) {
        val edits = pending(ctx)
        if (!edits.isEmpty) {
          call(ctx, "enhancement_write", edits)
          val confirmed = call(ctx, "enhancement_read")
          remember(ctx, confirmed)
          val clear = cache(ctx).edit()
          for (key in keys.keys) if (edits.containsKey(key)) clear.remove("pending:" + key).remove("pendingTime:" + key)
          check(clear.commit())
          return@runCatching confirmed
        }
      }
      call(ctx, "enhancement_read")
    }.onFailure { lastError = it.javaClass.simpleName }.getOrNull()
    val remote = if (direct == null && ctx.packageName == QUARK)
        runCatching { shared() }.getOrNull() else null
    val data = if (direct != null) {
      source = "模块配置服务"
      remember(ctx, direct)
      direct
    } else if (ctx.packageName == QUARK) {
      if (remote != null) remember(ctx, remote)
      source = if (remote != null) "LSPosed 共享配置（写入待同步）" else "本地缓存（配置服务离线）"
      cached(ctx)
    } else {
      flags = emptyMap()
      return null
    }
    // Opt-ins affecting browsing behavior require provider or revision-confirmed
    // module settings. Pending local disables always take precedence.
    val pendingChanges = if (ctx.packageName == QUARK) pending(ctx) else Bundle.EMPTY
    fun confirmed(key: String): Boolean {
      val revision = REVISION + key
      return direct != null || (remote != null &&
          remote.getBoolean(key, false) &&
          remote.getLong(revision, 0) > 0L &&
          remote.getLong(revision, 0) == data.getLong(revision, 0) &&
          !pendingChanges.containsKey(key))
    }
    flags = keys.keys.associateWith { key ->
      data.getBoolean(key, false) && (key !in guarded || confirmed(key))
    }
    return data.apply {
      putString("source", source)
      putString("error", if (direct == null) lastError else "")
      putBoolean("pending", ctx.packageName == QUARK && !pending(ctx).isEmpty)
      for (key in guarded) putBoolean(key + "Effective", flags[key] == true)
      putBoolean("online", direct != null)
    }
  }

  @Synchronized
  fun set(ctx: Context, key: String, value: Boolean) {
    require(key in keys)
    write(ctx, Bundle().apply { putBoolean(key, value) })
  }
  @Synchronized
  private fun write(ctx: Context, request: Bundle) {
    if (ctx.packageName == APP) {
      call(ctx, "enhancement_write", request)
      org.matrix.chromext.PolicyPublisher.request()
      refresh(ctx)
      return
    }
    // Journal ordinary changes before IPC. Remove the journal only after a
    // confirmed readback so a process death or a failed second call loses nothing.
    val journal = cache(ctx).edit().putBoolean("initialized", true)
    val timestamp = now()
    for (key in keys.keys) if (request.containsKey(key) &&
        (key !in guarded || !request.getBoolean(key))) {
      journal.putBoolean("pending:" + key, request.getBoolean(key))
      journal.putLong("pendingTime:" + key, timestamp)
      request.putLong(REVISION + key, timestamp)
    }
    check(journal.commit())
    val confirmed = runCatching {
      call(ctx, "enhancement_write", request)
      call(ctx, "enhancement_read")
    }.getOrNull()
    if (confirmed != null) {
      remember(ctx, confirmed)
      val edit = cache(ctx).edit()
      for (key in keys.keys) if (request.containsKey(key)) edit.remove("pending:" + key).remove("pendingTime:" + key)
      check(edit.commit())
    } else if (guarded.any { request.getBoolean(it, false) }) {
      refresh(ctx)
      throw IllegalStateException("Configuration service offline")
    }
    refresh(ctx)
  }

  fun publish(ctx: Context, status: String) {
    if (ctx.packageName == QUARK) runCatching {
      // Always retain the host's own status for the in-browser settings screen.
      cache(ctx).edit().putString("status", status.take(8192)).putLong("heartbeat", now()).apply()
      call(ctx, "enhancement_status", Bundle().apply { putString("status", status) })
    }
  }
  fun show(ctx: Context) {
    val scroll = ScrollView(ctx)
    val body = LinearLayout(ctx).apply {
      orientation = LinearLayout.VERTICAL
      val padding = (20 * resources.displayMetrics.density).toInt()
      setPadding(padding, padding / 2, padding, padding / 2)
    }
    scroll.addView(body)
    val state = refresh(ctx)
    fun report(data: Bundle?): String {
      if (data == null) return "配置服务不可用"
      val time = data.getLong("heartbeat")
      val recent = time > 0 && System.currentTimeMillis() - time in 0..12000
      return (if (recent) "夸克运行中" else "夸克未报告近期心跳（以下为上次状态）") + "\n" +
          (data.getString("status") ?: "暂无状态")
    }
    val status = TextView(ctx)
    body.addView(status)
    val toggles = linkedMapOf<String, Switch>()
    fun render(data: Bundle?) {
      status.text = if (data == null) "配置读取失败，请重试" else
          "配置来源：" + data.getString("source") +
              (if (data.getBoolean("pending")) " · 有待同步的修改" else "") +
              (if (data.getString("error").isNullOrEmpty()) "" else "\n服务状态：" + data.getString("error"))
      for ((key, toggle) in toggles) {
        toggle.isChecked = data?.getBoolean(key, false) == true
        toggle.isEnabled = data != null && (key !in guarded || data.getBoolean("online") || toggle.isChecked)
      }
      for (key in guarded) if (data?.getBoolean(key) == true && !data.getBoolean(key + "Effective"))
        status.append("\n" + keys[key] + "已保存，但当前未确认生效。")
    }
    fun reload() { render(refresh(ctx)) }
    render(state)
    fun save(key: String, checked: Boolean) = runCatching {
      set(ctx, key, checked)
      if (ctx.packageName == QUARK) {
        if (key == "restriction") WebUnlockExtension.applySetting(enabled(key))
        if (key == "foxyDirect") FoxyDirectExtension.applySetting(enabled(key))
      }
      true
    }.getOrElse { Log.toast(ctx, "配置保存失败"); false }
    for ((key, title) in keys) {
      val toggle = Switch(ctx).apply { text = title; isChecked = state?.getBoolean(key) == true }
      toggles[key] = toggle
      body.addView(toggle)
      toggle.setOnClickListener {
        val value = toggle.isChecked
        if (key in guarded && value) {
          toggle.isChecked = false

          val direct = key == "foxyDirect"
          val msl = key == MslNetworkExtension.KEY
          AlertDialog.Builder(ctx).setTitle(when {
            msl -> "确认关闭夸克 MSL 网络功能？"
            direct -> "确认开启网页直连？"
            else -> "确认开启网址限制绕过？"
          }).setMessage(if (msl)
                "使用夸克自己的网络初始化选项关闭 MSL，可能影响加速、连通性和风险提示。仅在可信网站测试。建议先关闭 Foxy 直连和网址限制选项。更改后请强制停止并重新打开夸克，关闭本选项并重启即可恢复。"
              else if (direct)
                "仅使用 UC/U4 内置的代理开关，独立于网址风险检测。可能影响夸克网页加速、流量或连通性。开启或关闭后请强制停止并重启夸克。建议先保持网址限制检测开关关闭，单独测试直连。"
              else "实验性功能可能降低夸克自身的风险提示。仅用于你信任的网站。关闭后恢复夸克原生检测；建议重新加载网页或重启夸克。系统安全浏览及 TLS 证书验证不由本开关关闭。")
              .setNegativeButton("取消", null)
              .setPositiveButton("开启") { _, _ -> save(key, true); reload() }.show()
        } else { save(key, value); reload() }
      }
    }
    fun button(title: String, run: () -> Unit) {
      body.addView(Button(ctx).apply {
        text = title; isAllCaps = false
        setOnClickListener { runCatching(run).onFailure { Log.toast(ctx, "操作失败") } }
      })
    }
    body.addView(TextView(ctx).apply {
      text = "新增增强默认关闭。切换 MSL 或 Foxy 后，请强制停止并重新打开夸克。可在适配状态中查看本次启动的设置调用和初始化参数。重新扫描需要夸克运行；开启网页推广过滤或下载增强后也建议重新启动。已加载网页、已显示弹窗或下载任务不自动恢复。"
    })
    render(state)
    button("刷新配置") { reload() }
    button("查看适配状态") {
      var summary = report(refresh(ctx))
      val dialog = AlertDialog.Builder(ctx).setTitle("适配与运行状态").setMessage(summary)
          .setNeutralButton("复制状态") { _, _ ->
            val service = ctx.getSystemService(android.content.ClipboardManager::class.java)
            service.setPrimaryClip(android.content.ClipData.newPlainText("ScriptHub 适配状态", summary))
            Log.toast(ctx, "已复制适配状态")
          }.setNegativeButton("刷新", null).setPositiveButton("完成", null).show()
      dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).setOnClickListener {
        summary = report(refresh(ctx))
        dialog.setMessage(summary)
      }
    }
    button("重新扫描适配目标") { call(ctx, "enhancement_scan"); Log.toast(ctx, "已请求扫描，请打开夸克"); reload() }
    val clipboard = ctx.getSystemService(android.content.ClipboardManager::class.java)
    button("复制增强配置") {
      val data = requireNotNull(refresh(ctx))
      val json = JSONObject().put("format", "scripthub-enhancement-v1")
      for (key in keys.keys) json.put(key, data.getBoolean(key))
      clipboard.setPrimaryClip(android.content.ClipData.newPlainText("ScriptHub 增强配置", json.toString()))
      Log.toast(ctx, "已复制配置")
    }
    button("恢复增强配置") {
      val input = EditText(ctx).apply { hint = "粘贴配置 JSON" }
      AlertDialog.Builder(ctx).setTitle("恢复配置").setView(input).setNegativeButton("取消", null)
          .setPositiveButton("恢复") { _, _ ->
            runCatching {
              val json = JSONObject(input.text.toString().also { require(it.length <= 4096) })
              require(json.getString("format") == "scripthub-enhancement-v1")
              val data = Bundle()
              for (key in keys.keys) {
                val value = if (json.has(key)) json.get(key) else false
                require(value is Boolean)
                // Old backups omit newer settings; guarded modes require explicit opt-in.
                data.putBoolean(key, if (key in guarded) false else value)
              }
              write(ctx, data); refresh(ctx)
              for ((key, toggle) in toggles) toggle.isChecked = enabled(key)
              if (ctx.packageName == QUARK) {
                WebUnlockExtension.applySetting(false)
                FoxyDirectExtension.applySetting(false)
              }
              reload()
              Log.toast(ctx, "已恢复，网址限制和两项直连需手动开启")
            }.onFailure { Log.toast(ctx, "无效配置") }
          }.show()
    }
    button("关闭全部增强") {
      write(ctx, Bundle().apply { for (key in keys.keys) putBoolean(key, false) })
      refresh(ctx)
      if (ctx.packageName == QUARK) {
        WebUnlockExtension.applySetting(false)
        FoxyDirectExtension.applySetting(false)
      }
      for (toggle in toggles.values) toggle.isChecked = false
      reload()
    }
    AlertDialog.Builder(ctx).setTitle("ScriptHub 浏览器增强 · 夸克")
        .setView(scroll).setPositiveButton("完成", null).show()
  }
}
