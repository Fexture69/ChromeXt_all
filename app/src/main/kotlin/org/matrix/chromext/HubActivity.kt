package org.matrix.chromext

import android.app.Activity
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*

/** Shared native controls for the two ScriptHub activities. Never applied to host apps. */
abstract class HubActivity : Activity() {
  protected val dark get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
  protected fun tone(light: String, night: String) = Color.parseColor(if (dark) night else light)
  protected val canvasColor get() = tone("#F2F2F7", "#000000")
  internal val surface get() = tone("#FFFFFF", "#1C1C1E")
  internal val soft get() = tone("#E4E4EA", "#2C2C2E")
  internal val ink get() = tone("#101012", "#F9F9FB")
  internal val muted get() = tone("#686870", "#AEAEB2")
  internal val accent get() = tone("#0068DC", "#409CFF")
  internal val primaryFill get() = tone("#0069DD", "#006BDF")
  protected val destructive get() = tone("#D92229", "#FF6961")
  internal fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
  internal fun panel(color: Int, radius: Int = 16) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
  }
  internal fun touch(color: Int, radius: Int = 14) =
      RippleDrawable(ColorStateList.valueOf(0x220A84FF), panel(color,radius), panel(Color.WHITE,radius))
  internal fun label(value: String, size: Float = 14f, strong: Boolean = false) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(if (strong) ink else muted)
    includeFontPadding = false
    if (strong) setTypeface(null, Typeface.BOLD)
  }
  internal fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
  internal fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
  internal fun weight() = LinearLayout.LayoutParams(0, -2, 1f)
  internal fun full(top: Int = 0, bottom: Int = 0) = LinearLayout.LayoutParams(-1,-2).apply {
    topMargin = dp(top)
    bottomMargin = dp(bottom)
  }
  protected fun rule(inset: Int = 0) = View(this).apply {
    setBackgroundColor(tone("#DADAE0", "#39393D"))
    layoutParams = LinearLayout.LayoutParams(-1, maxOf(1, dp(1)/2)).apply { marginStart = dp(inset) }
  }
  internal fun action(value: String, run: () -> Unit) = Button(this).apply {
    text = value
    textSize = 16f
    isAllCaps = false
    letterSpacing = 0f
    minWidth = 0
    minimumWidth = 0
    minHeight = dp(46)
    minimumHeight = dp(46)
    setTextColor(accent)
    stateListAnimator = null
    backgroundTintList = null
    background = touch(surface)
    setPadding(dp(8),dp(6),dp(8),dp(6))
    layoutParams = full(6,4)
    setOnClickListener { run() }
  }
  internal fun tool(icon: String, name: String, color: Int = accent, run: () -> Unit) =
      ImageButton(this).apply {
        contentDescription = name
        if (Build.VERSION.SDK_INT >= 26) tooltipText = name
        setImageDrawable(Glyph(icon, color))
        background = touch(Color.TRANSPARENT, 24)
        layoutParams = LinearLayout.LayoutParams(dp(46),dp(46))
        setOnClickListener { run() }
      }

  protected fun mount(root: LinearLayout) {
    actionBar?.hide()
    root.setBackgroundColor(canvasColor)
    window.statusBarColor = canvasColor
    window.navigationBarColor = canvasColor
    window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    if (Build.VERSION.SDK_INT >= 30) {
      window.setDecorFitsSystemWindows(false)
      val flags = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
          android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
      window.insetsController?.setSystemBarsAppearance(if (dark) 0 else flags, flags)
      root.setOnApplyWindowInsetsListener { v, insets ->
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or
            WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
        v.setPadding(bars.left,bars.top,bars.right,bars.bottom)
        insets
      }
    } else {
      window.decorView.systemUiVisibility = if (dark) 0 else
          View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }
    setContentView(root)
    root.requestApplyInsets()
  }

  protected inner class Glyph(private val kind: String, private val color: Int): android.graphics.drawable.Drawable() {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
      this.color=this@Glyph.color; style=android.graphics.Paint.Style.STROKE; strokeWidth=1.8f
      strokeCap=android.graphics.Paint.Cap.ROUND; strokeJoin=android.graphics.Paint.Join.ROUND
    }
    override fun getIntrinsicWidth()=dp(22)
    override fun getIntrinsicHeight()=dp(22)
    override fun setAlpha(alpha: Int) { paint.alpha=alpha; invalidateSelf() }
    override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter=filter; invalidateSelf() }
    override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    override fun draw(c: android.graphics.Canvas) {
      c.save(); c.translate(bounds.left.toFloat(),bounds.top.toFloat()); c.scale(bounds.width()/24f,bounds.height()/24f)
      fun line(x:Float,y:Float,a:Float,b:Float)=c.drawLine(x,y,a,b,paint)
      when(kind) {
        "plus" -> { line(5f,12f,19f,12f); line(12f,5f,12f,19f) }
        "back" -> { line(15f,3f,6f,12f); line(6f,12f,15f,21f) }
        "next" -> { line(9f,5f,16f,12f); line(16f,12f,9f,19f) }
        "clear" -> { line(7f,7f,17f,17f); line(7f,17f,17f,7f) }
        "sliders" -> {
          line(3f,7f,7f,7f); line(13f,7f,21f,7f); c.drawCircle(10f,7f,2.6f,paint)
          line(3f,17f,11f,17f); line(17f,17f,21f,17f); c.drawCircle(14f,17f,2.6f,paint)
        }
        "code" -> { line(7f,7f,2f,12f); line(2f,12f,7f,17f); line(17f,7f,22f,12f); line(22f,12f,17f,17f); line(14f,4f,10f,20f) }
        "search" -> { c.drawCircle(10f,10f,6f,paint); line(14.5f,14.5f,20f,20f) }
        "globe" -> { c.drawCircle(12f,12f,9f,paint); c.drawOval(8f,3f,16f,21f,paint); line(3f,12f,21f,12f) }
        "repository" -> {
          c.drawRoundRect(2f,4f,22f,9f,1.8f,1.8f,paint)
          line(4f,9f,4f,20f); line(4f,20f,20f,20f); line(20f,20f,20f,9f)
          line(10f,13f,14f,13f)
        }
        "refresh" -> { c.drawArc(4f,4f,20f,20f,35f,295f,false,paint); line(20f,4f,20f,10f); line(20f,10f,14f,10f) }
        "download","upload" -> {
          val down=kind=="download"; val y=if(down) 15f else 3f; val base=9f
          line(12f,3f,12f,15f); line(6f,base,12f,y); line(18f,base,12f,y)
          line(4f,16f,4f,21f); line(4f,21f,20f,21f); line(20f,21f,20f,16f)
        }
        else -> { c.drawRoundRect(5f,3f,19f,21f,2f,2f,paint)
          if(kind=="file") { line(10f,9f,7f,12f); line(7f,12f,10f,15f); line(14f,9f,17f,12f); line(17f,12f,14f,15f) }
          else { line(8f,8f,16f,8f); line(8f,12f,16f,12f); line(8f,16f,14f,16f) }
        }
      }; c.restore()
    }
  }

}
