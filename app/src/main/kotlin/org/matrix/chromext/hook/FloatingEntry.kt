package org.matrix.chromext.hook

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.View
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.ImageView
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt
import org.matrix.chromext.Chrome
import org.matrix.chromext.R
import org.matrix.chromext.Resource
import org.matrix.chromext.utils.findMethod
import org.matrix.chromext.utils.hookAfter
import org.matrix.chromext.utils.invokeMethod
import org.matrix.chromext.utils.isUserScript
import org.matrix.chromext.utils.Log
import org.matrix.chromext.utils.shouldBypassSandbox

/**
 * A browser-independent ChromeXt entry point for Quark.
 *
 * The Quark entry is a single native floating button for the active UC/U4 WebView. It does not
 * depend on Quark's text-selection toolbar or Chromium's WindowAndroid app-menu classes.
 */
object FloatingEntryHook : BaseHook() {
  private const val FRONT_END_URL = "https://jing.matrix-transformation.dev/ChromeXt/"
  private const val MENU_MANAGE = 1
  private const val MENU_INSTALL = 2
  private const val MENU_CONSOLE = 3
  private const val MENU_TEST = 4
  private const val MENU_WEB_MANAGE = 5

  private val entries = WeakHashMap<Any, PopupWindow>()

  // Quark can keep several UC/U4 views attached at once (tabs and native pages).
  // Keep one owner across the browser process, not one popup per attached WebView.
  private val mainHandler = Handler(Looper.getMainLooper())
  private val quarkCandidates = WeakHashMap<View, QuarkCandidate>()
  private var quarkOwner: WeakReference<View>? = null
  private var attachOrder = 0L
  private var reconcilePending = false
  private data class QuarkCandidate(
      val order: Long,
      val observer: ViewTreeObserver,
      val layout: ViewTreeObserver.OnGlobalLayoutListener,
      val focus: ViewTreeObserver.OnWindowFocusChangeListener,
  )

  private fun visibleQuarkView(view: View): Boolean =
      view.isAttachedToWindow && view.isShown && view.windowVisibility == View.VISIBLE &&
          view.width > 0 && view.height > 0 && view.getGlobalVisibleRect(Rect())

  private fun scheduleQuarkReconcile() {
    if (reconcilePending) return
    reconcilePending = true
    mainHandler.post {
      reconcilePending = false
      reconcileQuarkEntry()
    }
  }

  private fun reconcileQuarkEntry() {
    val previous = quarkOwner?.get()
    val visible = quarkCandidates.entries.filter { visibleQuarkView(it.key) }
    val focused = visible.filter { it.key.hasWindowFocus() }
    // A temporary focus loss (e.g. our own menu) should not recreate the entry.
    // Never choose a hidden/background window as a new owner.
    val next = focused.maxWithOrNull(compareBy<Map.Entry<View, QuarkCandidate>>(
        { it.key.hasFocus() }, { it.value.order }))?.key
        ?: previous?.takeIf { visibleQuarkView(it) && quarkCandidates.containsKey(it) }
    if (previous !== next) {
      quarkOwner = null
      previous?.let { dismiss(it) }
    }
    if (next == null) return
    quarkOwner = WeakReference(next)
    if (entries[next]?.isShowing == true) return
    Chrome.updateTab(next)
    showEntry(next) { anchor ->
      // Resolve again at click time so a delayed layout/attach callback cannot
      // send a menu action to a hidden or detached WebView.
      val owner = quarkOwner?.get()
      if (owner != null && owner === next && visibleQuarkView(owner)) {
        Chrome.updateTab(owner)
        showMenu(anchor, owner)
      } else {
        scheduleQuarkReconcile()
      }
    }
  }

  private fun trackQuarkView(view: View) {
    if (!view.isAttachedToWindow || quarkCandidates.containsKey(view)) return
    val observer = view.viewTreeObserver
    if (!observer.isAlive) return
    val layout = ViewTreeObserver.OnGlobalLayoutListener { scheduleQuarkReconcile() }
    val focus = ViewTreeObserver.OnWindowFocusChangeListener { scheduleQuarkReconcile() }
    observer.addOnGlobalLayoutListener(layout)
    observer.addOnWindowFocusChangeListener(focus)
    quarkCandidates[view] = QuarkCandidate(++attachOrder, observer, layout, focus)
    scheduleQuarkReconcile()
  }

  private fun untrackQuarkView(view: View) {
    quarkCandidates.remove(view)?.let { candidate ->
      if (candidate.observer.isAlive) {
        candidate.observer.removeOnGlobalLayoutListener(candidate.layout)
        candidate.observer.removeOnWindowFocusChangeListener(candidate.focus)
      }
    }
    if (quarkOwner?.get() === view) {
      quarkOwner = null
      dismiss(view)
    }
    scheduleQuarkReconcile()
  }

  private fun dp(view: View, value: Int): Int =
      (value * view.resources.displayMetrics.density + 0.5f).toInt()

  internal fun dismiss(view: Any) {
    entries.remove(view)?.dismiss()
  }

  internal fun showEntry(webView: View, onClick: ((View) -> Unit)? = null) {
    if (!webView.isAttachedToWindow || entries[webView]?.isShowing == true) return
    entries.remove(webView)?.dismiss()
    val context = webView.context
    Log.d("CX floating entry: attaching to ${webView.javaClass.name}")
    // Resolve the module's launcher icon from its own APK, never the host browser's resources.
    val icon = runCatching {
      Resource.moduleResources(context).getDrawable(R.mipmap.ic_launcher, null)
    }.recoverCatching {
      context.createPackageContext("org.matrix.chromext", 0).resources
          .getDrawable(R.mipmap.ic_launcher, null)
    }.getOrElse {
      Log.ex(it, "[CX-FLOAT] Launcher icon unavailable; using text fallback")
      null
    }
    val button: View = if (icon != null) {
      ImageView(context).apply {
        setImageDrawable(icon.mutate())
        scaleType = ImageView.ScaleType.FIT_CENTER
      }
    } else {
      TextView(context).apply {
        text = "CX"
        textSize = 13f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
          shape = GradientDrawable.OVAL
          setColor(Color.rgb(94, 70, 190))
          setStroke(dp(webView, 1), Color.WHITE)
        }
      }
    }
    button.apply {
      contentDescription = "ScriptHub menu, long-press to drag"
      elevation = dp(webView, 8).toFloat()
      setOnClickListener { if (onClick != null) onClick(this) else showMenu(this, webView) }
    }
    val size = dp(webView, 46)
    val popup = PopupWindow(button, size, size, false).apply {
      isTouchable = true
      isOutsideTouchable = false
      isFocusable = false
      setBackgroundDrawable(GradientDrawable().apply { setColor(Color.TRANSPARENT) })
      elevation = dp(webView, 8).toFloat()
    }
    val position = FloatingPosition(webView, button, popup, size)
    try {
      position.show()
      entries[webView] = popup
    } catch (error: Throwable) {
      position.dispose()
      popup.dismiss()
      Log.ex(error, "Unable to show ChromeXt floating entry")
    }
  }

  /** Coordinates are stored as fractions of the available window, not physical screen pixels. */
  private class FloatingPosition(
      private val webView: View,
      private val button: View,
      private val popup: PopupWindow,
      private val size: Int,
  ) {
    private val root = webView.rootView
    private val prefs = webView.context.applicationContext.getSharedPreferences(
        "chromext_floating_position", Context.MODE_PRIVATE)
    private val margin = dp(webView, 10)
    private val slop = ViewConfiguration.get(webView.context).scaledTouchSlop
    private val location = IntArray(2)
    private var fractionX = prefs.getFloat("x", 1f).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
    private var fractionY = prefs.getFloat("y", 0.5f).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
    private var bounds = Rect()
    private var requestedX = 0
    private var requestedY = 0
    private var originX = 0
    private var originY = 0
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var tracking = false
    private var dragging = false
    private var disposed = false
    private var observer: ViewTreeObserver? = null
    private val longPress = Runnable {
      if (tracking && popup.isShowing && !disposed) {
        dragging = true
        button.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        button.alpha = 0.82f
        button.isPressed = false
      }
    }
    private val layoutListener = ViewTreeObserver.OnGlobalLayoutListener {
      if (!disposed && popup.isShowing) {
        val next = availableBounds()
        if (!next.isEmpty && next != bounds) {
          if (tracking) finishGesture(false)
          bounds = next
          calibrate()
          restore()
        }
      }
    }

    // Return a rectangle of allowed top-left positions in screen coordinates.
    private fun availableBounds(): Rect {
      val visible = Rect()
      root.getWindowVisibleDisplayFrame(visible)
      root.getLocationOnScreen(location)
      val frame = Rect(location[0], location[1], location[0] + root.width,
          location[1] + root.height)
      if (!frame.intersect(visible)) return Rect()
      val mx = margin.coerceAtMost((frame.width() - size).coerceAtLeast(0) / 2)
      val my = margin.coerceAtMost((frame.height() - size).coerceAtLeast(0) / 2)
      val left = frame.left + mx
      val top = frame.top + my
      // Rect uses exclusive right/bottom; +1 allows a single legal position.
      return Rect(left, top, maxOf(left, frame.right - size - mx) + 1,
          maxOf(top, frame.bottom - size - my) + 1)
    }

    private fun targetX(): Int = bounds.left + ((bounds.width() - 1) * fractionX).roundToInt()
    private fun targetY(): Int = bounds.top + ((bounds.height() - 1) * fractionY).roundToInt()

    fun show() {
      bounds = availableBounds()
      if (bounds.isEmpty) {
        root.getLocationOnScreen(location)
        bounds = Rect(location[0], location[1], location[0] + 1, location[1] + 1)
      }
      root.getLocationOnScreen(location)
      originX = location[0]
      originY = location[1]
      requestedX = targetX() - originX
      requestedY = targetY() - originY
      popup.setOnDismissListener {
        dispose()
        if (entries[webView] === popup) entries.remove(webView)
      }
      button.setOnTouchListener { _, event -> handleTouch(event) }
      popup.showAtLocation(root, Gravity.TOP or Gravity.LEFT, requestedX, requestedY)
      observer = root.viewTreeObserver.also { it.addOnGlobalLayoutListener(layoutListener) }
      // Popup window insets can differ from the host root. Calibrate against the actual
      // displayed button before restoring coordinates, including status/navigation bars.
      button.post {
        if (!disposed && popup.isShowing && !tracking) {
          calibrate()
          val next = availableBounds()
          if (!next.isEmpty) bounds = next
          restore()
        }
      }
    }

    private fun calibrate() {
      if (!button.isLaidOut || !button.isAttachedToWindow) return
      button.getLocationOnScreen(location)
      originX = location[0] - requestedX
      originY = location[1] - requestedY
    }

    private fun place(x: Int, y: Int) {
      if (bounds.isEmpty || !popup.isShowing || disposed) return
      val nextX = x.coerceIn(bounds.left, bounds.right - 1) - originX
      val nextY = y.coerceIn(bounds.top, bounds.bottom - 1) - originY
      if (nextX == requestedX && nextY == requestedY) return
      popup.update(nextX, nextY, -1, -1)
      requestedX = nextX
      requestedY = nextY
    }

    private fun restore() {
      if (!bounds.isEmpty) place(targetX(), targetY())
    }

    private fun move(event: MotionEvent) {
      val x = (startX + event.rawX - downX).roundToInt().coerceIn(bounds.left, bounds.right - 1)
      val y = (startY + event.rawY - downY).roundToInt().coerceIn(bounds.top, bounds.bottom - 1)
      if (bounds.width() > 1) fractionX = (x - bounds.left).toFloat() / (bounds.width() - 1)
      if (bounds.height() > 1) fractionY = (y - bounds.top).toFloat() / (bounds.height() - 1)
      place(x, y)
    }

    private fun finishGesture(save: Boolean) {
      button.removeCallbacks(longPress)
      if (dragging && save) {
        prefs.edit().putFloat("x", fractionX).putFloat("y", fractionY).apply()
      }
      tracking = false
      dragging = false
      button.isPressed = false
      button.alpha = 1f
    }

    private fun handleTouch(event: MotionEvent): Boolean {
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          finishGesture(false)
          val next = availableBounds()
          if (!next.isEmpty) bounds = next
          calibrate()
          button.getLocationOnScreen(location)
          startX = location[0]
          startY = location[1]
          downX = event.rawX
          downY = event.rawY
          tracking = true
          button.isPressed = true
          button.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
        }
        MotionEvent.ACTION_MOVE -> {
          if (tracking && dragging) {
            if (!bounds.isEmpty) move(event)
          } else if (tracking &&
              (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop)) {
            // Moving before a long press cancels the gesture instead of opening the menu.
            finishGesture(false)
          }
        }
        MotionEvent.ACTION_UP -> {
          val click = tracking && !dragging &&
              abs(event.rawX - downX) <= slop && abs(event.rawY - downY) <= slop
          if (tracking && dragging && !bounds.isEmpty) move(event)
          finishGesture(true)
          if (click) button.performClick()
        }
        MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> finishGesture(true)
      }
      return true
    }

    fun dispose() {
      if (disposed) return
      disposed = true
      finishGesture(true)
      button.setOnTouchListener(null)
      observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layoutListener)
      observer = null
    }
  }

  private fun showMenu(anchor: View, webView: View) {
    val url = runCatching { Chrome.getUrl(webView) }.getOrNull()
    val safeUrl = url?.substringBefore("?")?.substringBefore("#")
    Log.d("Quark floating menu opened; url=$safeUrl; userscript=${isUserScript(url)}")
    val menu = PopupMenu(anchor.context, anchor)
    menu.menu.add(0, MENU_MANAGE, 0, "Script manager")
    menu.menu.add(0, MENU_INSTALL, 1, "Install current script")
    menu.menu.add(0, MENU_CONSOLE, 2, "Developer console")
    menu.menu.add(0, MENU_TEST, 3, "JavaScript execution test")
    menu.menu.add(0, MENU_WEB_MANAGE, 4, "Web script manager")
    menu.setOnMenuItemClickListener { item ->
      Log.i("Quark floating menu action clicked: ${item.title}; url=$safeUrl")
      when (item.itemId) {
        MENU_MANAGE -> {
          QuarkBridge.showManager(webView)
          true
        }
        MENU_WEB_MANAGE -> {
          runCatching {
            val result = webView.invokeMethod(FRONT_END_URL) {
              name == "loadUrl" && parameterTypes.size == 1 &&
                  parameterTypes[0] == String::class.java
            }
            Log.i("Quark script manager loadUrl dispatched; result=$result")
            QuarkBridge.checkWebManager(webView)
          }.onFailure {
            org.matrix.chromext.utils.Log.ex(it, "Unable to open ChromeXt script manager")
          }
          true
        }
        MENU_INSTALL -> {
          if (url != null) {
            Log.i("Quark install requested; url=$safeUrl; bypassSandbox=${shouldBypassSandbox(url)}")
            runCatching {
              QuarkBridge.installCurrent(webView, url)
            }.onFailure { Log.ex(it, "Quark install JavaScript dispatch failed") }
          } else {
            Log.e("Quark install requested but current URL is null")
          }
          true
        }
        MENU_CONSOLE -> {
          Log.i("Quark Eruda console requested; url=$safeUrl")
          runCatching { QuarkBridge.openEruda(webView) }
              .onFailure { Log.ex(it, "Quark Eruda JavaScript dispatch failed") }
          true
        }
        MENU_TEST -> {
          runCatching {
            QuarkBridge.probe(webView)
          }.onFailure { Log.ex(it, "VM probe dispatch failed") }
          true
        }
        else -> false
      }
    }
    menu.show()
  }

  override fun init() {
    findMethod(WebViewHook.WebView!!) { name == "onAttachedToWindow" }
        .hookAfter {
          val webView = it.thisObject as View
          Chrome.updateTab(webView)
          trackQuarkView(webView)
        }

    findMethod(WebViewHook.WebView!!) { name == "onDetachedFromWindow" }
        .hookAfter { untrackQuarkView(it.thisObject as View) }

    isInit = true
  }
}
