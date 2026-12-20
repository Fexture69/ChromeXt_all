package org.matrix.chromext.hook

import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicInteger
import org.matrix.chromext.utils.Log
import org.matrix.chromext.utils.Unhook
import org.matrix.chromext.utils.hookAfter
import org.matrix.chromext.utils.hookBefore

/** Quark main process only. Use the Java builder, never call JNI or edit verdicts. */
internal object MslNetworkExtension {
  const val KEY = "mslDirect"
  private const val BUILDER = "com.uc.base.net.unet.impl.UnetEngineFactory\$Builder"
  private const val SETTINGS = "com.alibaba.mbg.unet.internal.UNetSettingsJni"
  private val bool = Boolean::class.javaPrimitiveType!!
  private val handles = mutableListOf<Unhook>()
  private val requests = AtomicInteger()
  private val changed = AtomicInteger()
  private val completed = AtomicInteger()
  @Volatile private var installed = false
  @Volatile private var phase = "待校验"
  @Volatile private var initialization = "未观察到初始化"
  @Volatile private var contracts = "未检查"

  private data class Profile(val setter: Method, val getter: Method, val init: Method)

  private fun resolve(loader: ClassLoader): Profile {
    val builder = Class.forName(BUILDER, false, loader)
    val settings = Class.forName(SETTINGS, false, loader)
    fun hasNative(name: String, result: Class<*>, vararg args: Class<*>): Boolean =
        runCatching {
          val method = settings.getDeclaredMethod(name, *args)
          Modifier.isStatic(method.modifiers) && Modifier.isNative(method.modifiers) &&
              method.returnType == result
        }.getOrDefault(false)
    // Presence only. Obfuscated config handlers change meaning across host builds.
    val count = listOf(
        hasNative("native_set_missile_direct_verify_policy", Void.TYPE, Long::class.javaPrimitiveType!!),
        hasNative("native_set_missile_direct_verify_forbid_config", Void.TYPE, String::class.java),
        hasNative("native_set_missile_forbid_page_url", Void.TYPE, String::class.java)
    ).count { it }
    contracts = "策略接口 $count/3（仅检查签名）"
    check(hasNative("native_set_missile_enable", Void.TYPE, bool) &&
        hasNative("native_missile_enable", bool))
    fun instance(name: String, result: Class<*>, vararg args: Class<*>): Method {
      val m = builder.getDeclaredMethod(name, *args)
      check(m.returnType == result && !Modifier.isStatic(m.modifiers) &&
          !Modifier.isAbstract(m.modifiers) && !Modifier.isNative(m.modifiers))
      m.isAccessible = true
      return m
    }
    return Profile(instance("enableMissile", builder, bool),
        instance("isEnableMissile", bool), instance("nativeInit", Void.TYPE, Runnable::class.java))
  }

  @Synchronized
  fun install(loader: ClassLoader) {
    runCatching {
      val profile = resolve(loader)
      if (installed) {
        phase = "已安装，签名复核通过"
        return
      }
      handles += profile.init.hookAfter { param ->
        if (param.throwable != null) {
          initialization = "初始化异常"
        } else {
          completed.incrementAndGet()
          val value = runCatching { profile.getter.invoke(param.thisObject) as? Boolean }.getOrNull()
          initialization = when (value) {
            true -> "初始化参数为开启"
            false -> "初始化参数为关闭"
            null -> "初始化参数读取失败"
          }
        }
        Log.i("[WebUnlock] MSL $initialization")
      }
      handles += profile.setter.hookBefore { param ->
        if (requests.incrementAndGet() == 1) Log.i("[WebUnlock] MSL builder observed")
        if (installed && EnhancementConfig.enabled(KEY) && param.args.firstOrNull() == true) {
          param.args[0] = false
          if (changed.incrementAndGet() == 1) Log.i("[WebUnlock] MSL builder direct option applied")
        }
      }
      phase = "已安装"
      installed = true
      Log.i("[WebUnlock] MSL builder profile verified")
    }.onFailure { error ->
      installed = false
      handles.asReversed().forEach { runCatching { it.unhook() } }
      handles.clear()
      phase = "未适配，保留原设置（" + error.javaClass.simpleName + "）"
      Log.w("[WebUnlock] MSL profile unavailable: " + error.javaClass.simpleName)
    }
  }

  fun status(): String {
    val enabled = EnhancementConfig.enabled(KEY)
    val hint = when {
      !installed -> "未干预"
      !enabled && changed.get() > 0 -> "重启夸克恢复"
      enabled && changed.get() == 0 -> "本进程未改写，请冷启动复测"
      enabled && completed.get() == 0 -> "等待初始化完成"
      else -> "仅反映本进程，访问结果请实测"
    }
    return (if (enabled) "直连选项已开" else "直连选项已关") + " · $phase · $contracts" +
        "\n设置调用 ${requests.get()} 次，改写 ${changed.get()} 次，初始化完成 ${completed.get()} 次" +
        "\n$initialization · $hint"
  }
}
