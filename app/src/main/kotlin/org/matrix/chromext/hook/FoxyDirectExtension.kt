package org.matrix.chromext.hook

import android.content.Context
import android.os.SystemClock
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.wrap.DexMethod
import org.matrix.chromext.BuildConfig
import org.matrix.chromext.utils.Log
import org.matrix.chromext.utils.Unhook
import org.matrix.chromext.utils.hookAfter
import org.matrix.chromext.utils.hookBefore

/**
 * Opt-in use of the vendor's own UC/U4 direct-network mode. The forum anchor
 * key_not_wifi_foxy_address is a proxy server address, not a URL-security gate.
 * Never clear WebCore initialization or alter URLs, DNS, TLS or security verdicts.
 */
internal object FoxyDirectExtension {
  private const val PREF = "cx_foxy_direct_targets"
  private const val SETTING = "setting_webcore_network_proxy"
  private const val UNET = "com.ucpro.base.unet.UNetSettings"
  private val proxyKeys = setOf("UCProxyWifi", "UCProxyMobileNetwork")
  private val hits = ConcurrentHashMap.newKeySet<String>()
  private val handles = linkedMapOf<Method, Unhook>()
  @Volatile private var enabled = false
  @Volatile private var phase = "未定位"
  @Volatile private var ready = false

  private data class Targets(val unet: Method, val webCore: Method)

  fun isReady() = ready

  fun applySetting(value: Boolean) {
    if (value == enabled) return
    enabled = value
    hits.clear()
    Log.i("[WebUnlock] Foxy direct network enabled=$value; restart Quark to apply or restore native networking")
  }

  fun status(): String = (if (enabled) "已开启" else "已关闭") +
      " · " + phase + " · 当前开关命中 " + hits.size +
      "（需重启夸克；命中不等于实际直连）"

  private fun hit(label: String) {
    if (hits.add(label)) Log.i("[WebUnlock] Foxy direct network hit: $label")
  }

  private fun validUnet(method: Method) =
      method.declaringClass.name == UNET &&
          method.parameterCount == 0 &&
          method.returnType == Boolean::class.javaObjectType &&
          !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers)

  private fun validSetter(method: Method) =
      method.returnType == Void.TYPE &&
          method.parameterTypes.contentEquals(arrayOf(String::class.java, Boolean::class.javaPrimitiveType!!)) &&
          Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers)

  @Synchronized
  private fun install(targets: Targets) {
    require(validUnet(targets.unet) && validSetter(targets.webCore))
    if (ready) {
      check(handles.keys == setOf(targets.unet, targets.webCore)) { "Profile changed; restart required" }
      return
    }
    try {
      targets.unet.isAccessible = true
      handles[targets.unet] = targets.unet.hookAfter { param ->
        if (enabled && param.throwable == null && param.result is Boolean) {
          param.result = false
          hit("UNet NetworkFoxyEnable")
        }
      }
      targets.webCore.isAccessible = true
      handles[targets.webCore] = targets.webCore.hookBefore { param ->
        val key = param.args.getOrNull(0) as? String
        if (enabled && key != null && key in proxyKeys && param.args.getOrNull(1) is Boolean) {
          param.args[1] = false
          hit("WebCore " + key)
        }
      }
      ready = true
      phase = "已安装双层配置 Hook"
      Log.i("[WebUnlock] Foxy direct network installed: " +
          targets.unet.declaringClass.name + "#" + targets.unet.name + ", " +
          targets.webCore.declaringClass.name + "#" + targets.webCore.name)
    } catch (error: Throwable) {
      handles.values.toList().asReversed().forEach { runCatching { it.unhook() } }
      handles.clear()
      ready = false
      throw error
    }
  }

  private fun apkPaths(context: Context) =
      (listOf(context.applicationInfo.sourceDir) + context.applicationInfo.splitSourceDirs.orEmpty()).distinct()

  private fun fingerprint(context: Context) = BuildConfig.VERSION_CODE.toString() + "|" +
      apkPaths(context).joinToString("|") { path ->
        val file = File(path)
        path + ":" + file.length() + ":" + file.lastModified()
      }

  /**
   * Only a fingerprint-bound, previously verified DexKit result is installed early.
   * For unknown APKs, the worker scans on opt-in; restart is needed after discovery.
   */
  fun initialize(context: Context) {
    if (ready) return
    val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    val loader = context.classLoader
    if (prefs.getString("fingerprint", "") == fingerprint(context)) {
      val unet = prefs.getString("unet", null)
      val webCore = prefs.getString("webCore", null)
      if (unet != null && webCore != null) {
        runCatching {
          install(Targets(DexMethod(unet).getMethodInstance(loader),
              DexMethod(webCore).getMethodInstance(loader)))
        }.onFailure {
          phase = "缓存校验失败"
          Log.w("[WebUnlock] Foxy direct network cached profile invalid")
        }
        if (ready) return
      }
    }
    // This exact profile was verified against the user's 10.15.0.1125 DEX:
    // UNetSettings.n() is the Boolean provider for both NetworkFoxyEnable and
    // NetworkWifiFoxyEnable; op3.b.e(String, boolean) commits UCProxy* settings.
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    if (version != "10.15.0.1125") return
    runCatching {
      val unet = Class.forName(UNET, false, loader).getDeclaredMethod("n")
      val webCore = Class.forName("op3.b", false, loader).getDeclaredMethod(
          "e", String::class.java, Boolean::class.javaPrimitiveType!!)
      install(Targets(unet, webCore))
    }.onFailure {
      phase = "静态签名不匹配"
      Log.w("[WebUnlock] Foxy direct network verified-version profile unavailable")
    }
  }

  /**
   * Scan APKs only on the existing background worker, validate both paths, and
   * reject ambiguous matches. Never pick the first occurrence of an address key.
   */
  @Synchronized
  fun scan(context: Context, loadDex: () -> Unit) {
    phase = "DexKit 正在定位"
    val start = SystemClock.elapsedRealtime()
    runCatching {
      loadDex()
      val loader = context.classLoader
      val unet = linkedMapOf<String, Method>()
      val wifi = linkedMapOf<String, Method>()
      val mobile = linkedMapOf<String, Method>()
      var addressAnchor = false
      val paths = apkPaths(context)
      for (path in paths) {
        val hasDex = ZipFile(path).use { zip ->
          zip.entries().asSequence().any { it.name.matches(Regex("classes[0-9]*\\.dex")) }
        }
        if (!hasDex) continue
        val bridge = DexKitBridge.create(path)
        try {
          bridge.setThreadNum(2)
          if (bridge.findMethod { matcher { usingStrings("key_not_wifi_foxy_address") } }
                  .any { "key_not_wifi_foxy_address" in it.usingStrings }) addressAnchor = true
          for (candidate in bridge.findMethod { matcher { usingStrings(SETTING) } }) {
            if (SETTING !in candidate.usingStrings || candidate.className != UNET) continue
            val method = runCatching { candidate.getMethodInstance(loader) }.getOrNull() ?: continue
            if (validUnet(method)) unet[candidate.descriptor] = method
          }
          for ((key, destination) in listOf("UCProxyWifi" to wifi, "UCProxyMobileNetwork" to mobile)) {
            for (wrapper in bridge.findMethod { matcher { usingStrings(key) } }) {
              if (key !in wrapper.usingStrings) continue
              val method = runCatching { wrapper.getMethodInstance(loader) }.getOrNull() ?: continue
              if (method.returnType != Void.TYPE ||
                  !method.parameterTypes.contentEquals(arrayOf(Boolean::class.javaPrimitiveType!!)) ||
                  Modifier.isStatic(method.modifiers)) continue
              for (candidate in wrapper.invokes) {
                val setter = runCatching { candidate.getMethodInstance(loader) }.getOrNull() ?: continue
                if (validSetter(setter)) destination[candidate.descriptor] = setter
              }
            }
          }
        } finally {
          bridge.close()
        }
      }
      val common = wifi.keys.intersect(mobile.keys)
      check(addressAnchor && unet.size == 1 && common.size == 1) {
        "address=$addressAnchor UNet=${unet.size} sharedSetter=${common.size}"
      }
      val (unetDescriptor, getter) = unet.entries.single()
      val setterDescriptor = common.single()
      install(Targets(getter, wifi.getValue(setterDescriptor)))
      context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
          .putString("fingerprint", fingerprint(context))
          .putString("unet", unetDescriptor)
          .putString("webCore", setterDescriptor).apply()
      phase = "双层唯一匹配（" + (SystemClock.elapsedRealtime() - start) + "ms）"
      Log.i("[WebUnlock] Foxy direct network DexKit verified unique profile")
    }.onFailure {
      // Existing known-good hooks can continue; ambiguity never adds new hooks.
      phase = if (ready) "保留已安装配置 Hook；重新扫描未通过" else "未适配（扫描未通过）"
      Log.w("[WebUnlock] Foxy direct network scan unavailable: " + (it.message ?: it.javaClass.simpleName))
    }
  }
}
