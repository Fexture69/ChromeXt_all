package org.matrix.chromext.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.PopupMenu
import org.matrix.chromext.Chrome
import org.matrix.chromext.script.Local
import org.matrix.chromext.utils.Log
import org.matrix.chromext.utils.isUserScript
import org.matrix.chromext.proxy.UserScriptProxy
import java.lang.ref.WeakReference

/** One movable in-app entry per resumed Google Chrome tabbed activity. */
object ChromeFloatingEntry : Application.ActivityLifecycleCallbacks {
  private const val PREF = "chromext_floating_position"
  private const val ENABLED = "chrome_enabled"
  private var installed = false
  private var active: WeakReference<Activity>? = null
  private var generation = 0
  fun supports(pkg: String) = pkg in setOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary")
  fun enabled(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(ENABLED, true)
  fun setEnabled(ctx: Context, value: Boolean) {
    ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(ENABLED, value).apply()
    refresh()
  }
  fun resetPosition(ctx: Context) {
    ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove("x").remove("y").apply()
    refresh()
  }
  fun install(app: Application) {
    if (installed || !supports(app.packageName)) return
    app.registerActivityLifecycleCallbacks(this)
    installed = true
    Log.i("[CX-FLOAT] Chrome lifecycle registered")
  }
  internal fun foregroundActivity(): Activity? = active?.get()?.takeIf { !it.isFinishing && !it.isDestroyed && it.hasWindowFocus() }
  private fun eligible(a: Activity): Boolean =
      generateSequence<Class<*>>(a.javaClass) { it.superclass }
          .any { it.name == "org.chromium.chrome.browser.ChromeTabbedActivity" }
  private fun refresh() {
    val a = active?.get() ?: return
    val root = a.window.decorView
    root.post {
      if (active?.get() !== a) return@post
      FloatingEntryHook.dismiss(root)
      schedule(a)
    }
  }
  private fun schedule(a: Activity, attempt: Int = 0) {
    val token = generation
    val root = a.window.decorView
    root.postDelayed({
      if (generation != token || active?.get() !== a || a.isFinishing || a.isDestroyed || !enabled(a))
        return@postDelayed
      if (!root.isAttachedToWindow || root.width == 0 || root.height == 0) {
        if (attempt < 8) schedule(a, attempt + 1)
        return@postDelayed
      }
      runCatching { FloatingEntryHook.showEntry(root) { showMenu(a, it) } }
          .onFailure { Log.ex(it, "[CX-FLOAT] Chrome entry failed") }
    }, if (attempt == 0) 100L else 250L)
  }
  override fun onActivityResumed(a: Activity) {
    if (!eligible(a)) return
    active?.get()?.takeIf { it !== a }?.let { FloatingEntryHook.dismiss(it.window.decorView) }
    active = WeakReference(a)
    generation++
    schedule(a)
    a.window.decorView.postDelayed({ ChromeNativeSettings.applyGestureExclusion() }, 250L)
  }
  override fun onActivityPaused(a: Activity) {
    if (active?.get() === a) {
      generation++
      active = null
    }
    if (eligible(a)) FloatingEntryHook.dismiss(a.window.decorView)
  }
  override fun onActivityDestroyed(a: Activity) = onActivityPaused(a)
  override fun onActivityCreated(a: Activity, state: Bundle?) {}
  override fun onActivityStarted(a: Activity) {}
  override fun onActivityStopped(a: Activity) {}
  override fun onActivitySaveInstanceState(a: Activity, state: Bundle) {}

  // Resolve the foreground tab from this activity rather than a cached background tab.
  private fun currentTab(a: Activity): Any? {
    val methods = generateSequence<Class<*>>(a.javaClass) { it.superclass }
        .flatMap { it.declaredMethods.asSequence() }
        .filter { it.parameterCount == 0 }
    val direct = methods.firstOrNull { it.name == "getActivityTab" || it.name == "getCurrentTab" }
    val tab = runCatching { direct?.apply { isAccessible = true }?.invoke(a) }.getOrNull()
    if (tab != null && runCatching { Chrome.checkTab(tab) }.getOrDefault(false)) return tab
    val provider = runCatching {
      methods.firstOrNull { it.name == "getActivityTabProvider" }?.apply { isAccessible = true }?.invoke(a)
    }.getOrNull() ?: return null
    val provided = runCatching { provider.javaClass.getMethod("get").invoke(provider) }.getOrNull()
    return provided?.takeIf { runCatching { Chrome.checkTab(it) }.getOrDefault(false) }
  }
  private fun showMenu(a: Activity, anchor: View) {
    val menu = PopupMenu(a, anchor)
    menu.menu.add(0, 1, 0, "Script manager")
    menu.menu.add(0, 2, 1, "Install current script")
    menu.menu.add(0, 3, 2, "Developer console")
    menu.menu.add(0, 4, 3, "Reset floating entry position")
    menu.menu.add(0, 5, 4, "ChromeXt settings")
    menu.setOnMenuItemClickListener { item ->
      runCatching {
        when (item.itemId) {
          1 -> {
            // Open the existing web script manager in a browser tab, not the current page.
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://jing.matrix-transformation.dev/ChromeXt/"))
                .setPackage(a.packageName))
          }
          2, 3 -> {
            val tab = currentTab(a)
            if (tab == null || !UserScriptHook.isInit) {
              Log.toast(a, "Current tab unavailable; use the browser menu")
            } else {
              val url = Chrome.getUrl(tab)
              if (item.itemId == 2 && isUserScript(url)) {
                Chrome.evaluateJavascript(listOf("Symbol.installScript(true);"), tab)
              } else if (item.itemId == 3 && url != null &&
                  (url.startsWith("https://") || url.startsWith("http://"))) {
                UserScriptProxy.evaluateJavascript(Local.openEruda, tab)
              } else {
                Log.toast(a, if (item.itemId == 2) "Open a script source page first" else "This page does not support the console")
              }
            }
          }
          4 -> resetPosition(a)
          5 -> ChromeNativeSettings.show(a)
        }
      }.onFailure { Log.ex(it, "[CX-FLOAT] Menu action failed"); Log.toast(a, "Action failed; try the native menu") }
      true
    }
    menu.show()
  }
}
