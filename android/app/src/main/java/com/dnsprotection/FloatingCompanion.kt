package com.dnsprotection

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

internal class FloatingCompanion(
  private val context: Context,
  private val onAllowDangerous: (String) -> Unit,
  private val onLeave: (String) -> Unit,
) {
  private val main = Handler(Looper.getMainLooper())
  private val windows = context.getSystemService(WindowManager::class.java)
  private val density = context.resources.displayMetrics.density
  private val arabicFont by lazy {
    try { Typeface.createFromAsset(context.assets, "fonts/IBMPlexSansArabic.ttf") }
    catch (_: Exception) { Typeface.DEFAULT }
  }
  private val arabicBoldFont by lazy {
    try { Typeface.createFromAsset(context.assets, "fonts/IBMPlexSansArabic_bold.ttf") }
    catch (_: Exception) { Typeface.DEFAULT_BOLD }
  }
  private var root: LinearLayout? = null
  private var params: WindowManager.LayoutParams? = null
  private var currentDomain = ""
  private var currentRisk = Risk.UNKNOWN
  private var lastEventAt = 0L
  private var expanded = false
  private var preview = false
  private var settings = CompanionPrefs.read(context)
  private var rightEdge = settings.position == "right"
  private val collapse = Runnable { collapseCard() }
  private val expire = Runnable { hideNow() }

  fun showRisk(domain: String, risk: Risk, isPreview: Boolean = false) {
    main.post {
      if (!Settings.canDrawOverlays(context)) { hideNow(); return@post }
      val now = SystemClock.elapsedRealtime()
      if (!isPreview && domain == currentDomain && risk == currentRisk && now - lastEventAt < 8_000L) {
        lastEventAt = now
        scheduleExpiry()
        return@post
      }
      currentDomain = domain
      currentRisk = risk
      lastEventAt = now
      preview = isPreview
      expanded = true
      render()
      scheduleExpiry()
    }
  }

  fun isVisible() = root != null

  fun close() { main.post { hideNow() } }

  fun refreshSettings() {
    main.post {
      settings = CompanionPrefs.read(context)
      rightEdge = settings.position == "right"
      if (root != null) render()
    }
  }

  private fun scheduleExpiry() {
    main.removeCallbacks(collapse)
    main.removeCallbacks(expire)
    main.postDelayed(collapse, 12_000L)
    main.postDelayed(expire, 40_000L)
  }

  private fun collapseCard() {
    if (root != null && expanded) { expanded = false; render() }
  }

  private fun hideNow() {
    main.removeCallbacks(collapse)
    main.removeCallbacks(expire)
    root?.let {
      try { windows.removeView(it) } catch (_: Exception) { }
    }
    root = null
    params = null
    currentDomain = ""
    currentRisk = Risk.UNKNOWN
  }

  private fun render() {
    val oldY = params?.y ?: dp(130)
    hideViewOnly()
    val container = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(5), dp(5), dp(5), dp(5))
    }
    val face = CompanionFace(context).apply {
      risk = currentRisk
      character = settings.character
      imagePath = settings.imagePath
      setOnTouchListener(DragListener())
      contentDescription = if (LanguagePrefs.read(context) == "ar") "رفيق الحماية العائم" else "Floating protection companion"
    }
    val faceSize = when (settings.size) {
      "small" -> 52
      "large" -> 80
      else -> 64
    }
    val faceLayout = LinearLayout.LayoutParams(dp(faceSize), dp(faceSize + 8))
    val card = if (expanded) makeCard() else null
    if (rightEdge) {
      card?.let { container.addView(it) }
      container.addView(face, faceLayout)
    } else {
      container.addView(face, faceLayout)
      card?.let { container.addView(it) }
    }
    val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
      WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
      WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      else WindowManager.LayoutParams.TYPE_PHONE
    val layout = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      type, flags, PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = 0
      y = oldY
    }
    try {
      windows.addView(container, layout)
      root = container
      params = layout
      container.post { snapToEdge() }
      if (settings.animations) {
        face.scaleX = 0.88f
        face.scaleY = 0.88f
        face.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
      }
    } catch (_: Exception) {
      root = null
      params = null
    }
  }

  private fun hideViewOnly() {
    root?.let { try { windows.removeView(it) } catch (_: Exception) { } }
    root = null
    params = null
  }

  private fun makeCard(): LinearLayout {
    val arabic = LanguagePrefs.read(context) == "ar"
    val color = when (currentRisk) {
      Risk.ADULT -> Color.rgb(189, 40, 59)
      Risk.PHISHING, Risk.MALWARE -> Color.rgb(201, 91, 30)
      else -> Color.rgb(175, 123, 18)
    }
    val card = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      layoutDirection = if (arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
      setPadding(dp(15), dp(12), dp(15), dp(12))
      background = GradientDrawable().apply {
        setColor(Color.rgb(24, 34, 49))
        cornerRadius = dp(16).toFloat()
        setStroke(dp(2), color)
      }
      elevation = dp(8).toFloat()
    }
    val width = minOf(dp(255), context.resources.displayMetrics.widthPixels - dp(95))
    card.layoutParams = LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT)
    val title = when (currentRisk) {
      Risk.ADULT -> if (arabic) "حُجب المحتوى" else "Content blocked"
      Risk.PHISHING -> if (arabic) "حُجب موقع تصيّد" else "Phishing site blocked"
      Risk.MALWARE -> if (arabic) "حُجب موقع ضار" else "Malware site blocked"
      Risk.SUSPICIOUS -> if (arabic) "موقع مشبوه" else "Suspicious website"
      else -> if (arabic) "حماية DNS" else "DNS Protection"
    }
    card.addView(label(if (preview) "${if (arabic) "معاينة" else "Preview"} · $title" else title, 16f, true, Color.WHITE))
    card.addView(label(currentDomain, 13f, false, Color.rgb(207, 222, 237), true))
    val message = when (currentRisk) {
      Risk.ADULT -> if (arabic) "حُجب هذا المحتوى." else "This content has been blocked."
      Risk.PHISHING, Risk.MALWARE -> if (arabic) "توقف! قد يضر هذا الموقع بجهازك." else "Stop! This website may harm your device."
      Risk.SUSPICIOUS -> if (arabic) "انتبه، يبدو هذا الموقع مشبوهاً." else "Be careful, this website looks suspicious."
      else -> ""
    }
    card.addView(label(message, 14f, false, Color.WHITE))
    val buttons = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      layoutDirection = if (arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
      gravity = Gravity.END
      setPadding(0, dp(9), 0, 0)
    }
    if (currentRisk == Risk.SUSPICIOUS) {
      buttons.addView(button(if (arabic) "إغلاق" else "Dismiss", color) { collapseCard() })
    } else {
      buttons.addView(button(if (arabic) "مغادرة الموقع" else "Leave website", color) { leaveWebsite() })
      if (currentRisk.canBypass) {
        buttons.addView(button(if (arabic) "المتابعة رغم الخطر" else "Continue anyway", color) {
          if (!preview) {
            onAllowDangerous(currentDomain)
            Toast.makeText(context, if (arabic) "سُمح بالموقع لمدة 10 دقائق. أعد تحميل الصفحة."
              else "Allowed for 10 minutes. Reload the page.", Toast.LENGTH_LONG).show()
          }
          hideNow()
        })
      }
    }
    card.addView(buttons)
    return card
  }

  private fun label(value: String, size: Float, bold: Boolean, color: Int, domain: Boolean = false): TextView =
    TextView(context).apply {
      val arabic = LanguagePrefs.read(context) == "ar" && !domain
      text = value
      textSize = size
      setTextColor(color)
      typeface = if (arabic) { if (bold) arabicBoldFont else arabicFont }
        else if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
      textDirection = if (arabic) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
      gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT
      maxLines = if (size == 13f) 2 else 3
      setPadding(0, 0, 0, dp(4))
    }

  private fun button(value: String, color: Int, action: () -> Unit): TextView =
    TextView(context).apply {
      if (LanguagePrefs.read(context) == "ar") {
        typeface = arabicBoldFont
        textDirection = View.TEXT_DIRECTION_RTL
      }
      text = value
      textSize = 12f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(9), dp(8), dp(9), dp(8))
      background = GradientDrawable().apply { setColor(color); cornerRadius = dp(8).toFloat() }
      val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      lp.marginStart = dp(4)
      layoutParams = lp
      setOnClickListener { action() }
    }

  private fun leaveWebsite() {
    if (!preview) onLeave(currentDomain)
    hideNow()
    try {
      context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) { }
  }

  private fun snapToEdge() {
    val view = root ?: return
    val layout = params ?: return
    val screenWidth = context.resources.displayMetrics.widthPixels
    layout.x = if (rightEdge) (screenWidth - view.width).coerceAtLeast(0) else 0
    layout.y = layout.y.coerceIn(dp(48),
      maxOf(dp(48), context.resources.displayMetrics.heightPixels - view.height - dp(55)))
    try { windows.updateViewLayout(view, layout) } catch (_: Exception) { }
  }

  private inner class DragListener : View.OnTouchListener {
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragged = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    override fun onTouch(view: View, event: MotionEvent): Boolean {
      val layout = params ?: return false
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downX = event.rawX; downY = event.rawY
          startX = layout.x; startY = layout.y
          dragged = false
          return true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = event.rawX - downX
          val dy = event.rawY - downY
          if (abs(dx) > slop || abs(dy) > slop) dragged = true
          if (dragged) {
            layout.x = (startX + dx).toInt()
            layout.y = (startY + dy).toInt()
            root?.let { try { windows.updateViewLayout(it, layout) } catch (_: Exception) { } }
          }
          return true
        }
        MotionEvent.ACTION_UP -> {
          if (dragged) {
            val middle = layout.x + (root?.width ?: 0) / 2
            rightEdge = middle >= context.resources.displayMetrics.widthPixels / 2
            settings = settings.copy(position = if (rightEdge) "right" else "left")
            try { CompanionPrefs.save(context, settings) } catch (_: Exception) { }
            snapToEdge()
          } else {
            expanded = !expanded
            render()
            scheduleExpiry()
          }
          return true
        }
      }
      return false
    }
  }

  private fun dp(value: Int) = (value * density).toInt()
}

private class CompanionFace(context: Context) : View(context) {
  var risk: Risk = Risk.SUSPICIOUS
    set(value) { field = value; invalidate() }
  var character: String = "shield"
    set(value) { field = value; invalidate() }
  var imagePath: String = ""
    set(value) {
      field = value
      image = decodeImage(value)
      invalidate()
    }
  private var image: Bitmap? = null
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val path = Path()

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (width == 0) return
    canvas.save()
    canvas.scale(width / 64f, width / 64f)
    val accent = when (risk) {
      Risk.ADULT -> Color.rgb(230, 71, 91)
      Risk.PHISHING, Risk.MALWARE -> Color.rgb(247, 144, 64)
      else -> Color.rgb(246, 193, 68)
    }
    paint.style = Paint.Style.FILL
    when (character) {
      "bear" -> {
        paint.color = Color.rgb(145, 93, 59)
        canvas.drawCircle(15f, 17f, 10f, paint)
        canvas.drawCircle(49f, 17f, 10f, paint)
        canvas.drawCircle(32f, 35f, 25f, paint)
        paint.color = Color.rgb(229, 188, 142)
        canvas.drawCircle(32f, 45f, 11f, paint)
        drawFace(canvas, Color.WHITE)
      }
      "robot" -> {
        paint.color = Color.rgb(122, 192, 211)
        canvas.drawRoundRect(7f, 13f, 57f, 61f, 12f, 12f, paint)
        paint.color = Color.rgb(54, 83, 105)
        canvas.drawRoundRect(13f, 22f, 51f, 50f, 8f, 8f, paint)
        paint.strokeWidth = 3f
        canvas.drawLine(32f, 13f, 32f, 7f, paint)
        canvas.drawCircle(32f, 6f, 4f, paint)
        drawFace(canvas, Color.WHITE)
      }
      "cat" -> {
        paint.color = Color.rgb(234, 145, 89)
        path.reset()
        path.moveTo(8f, 35f); path.lineTo(12f, 7f); path.lineTo(26f, 18f)
        path.lineTo(38f, 18f); path.lineTo(52f, 7f); path.lineTo(56f, 35f)
        path.quadTo(55f, 61f, 32f, 62f); path.quadTo(9f, 61f, 8f, 35f)
        path.close()
        canvas.drawPath(path, paint)
        drawFace(canvas, Color.WHITE)
        paint.color = Color.WHITE
        paint.strokeWidth = 2f
        canvas.drawLine(8f, 42f, 21f, 44f, paint)
        canvas.drawLine(43f, 44f, 56f, 42f, paint)
      }
      "ghost" -> {
        paint.color = Color.rgb(240, 243, 250)
        path.reset()
        path.moveTo(8f, 54f); path.lineTo(8f, 30f)
        path.quadTo(8f, 8f, 32f, 8f); path.quadTo(56f, 8f, 56f, 30f)
        path.lineTo(56f, 54f); path.lineTo(47f, 61f); path.lineTo(39f, 55f)
        path.lineTo(32f, 61f); path.lineTo(24f, 55f); path.lineTo(16f, 61f)
        path.close()
        canvas.drawPath(path, paint)
        drawFace(canvas, Color.rgb(31, 45, 62))
      }
      "custom" -> {
        if (image != null) drawCustom(canvas, accent)
        else drawShield(canvas, accent)
      }
      else -> drawShield(canvas, accent)
    }
    paint.shader = null
    paint.style = Paint.Style.FILL
    paint.color = accent
    canvas.drawCircle(51f, 55f, 6f, paint)
    canvas.restore()
  }

  private fun drawShield(canvas: Canvas, fill: Int) {
    paint.color = fill
    path.reset()
    path.moveTo(32f, 5f); path.lineTo(55f, 14f); path.lineTo(53f, 43f)
    path.quadTo(49f, 56f, 32f, 65f); path.quadTo(15f, 56f, 11f, 43f)
    path.lineTo(9f, 14f); path.close()
    canvas.drawPath(path, paint)
    drawFace(canvas, Color.WHITE)
  }

  private fun drawFace(canvas: Canvas, ink: Int) {
    paint.color = ink
    paint.strokeWidth = 4f
    paint.strokeCap = Paint.Cap.ROUND
    canvas.drawLine(23f, 28f, 23f, 33f, paint)
    canvas.drawLine(41f, 28f, 41f, 33f, paint)
    if (risk == Risk.PHISHING || risk == Risk.MALWARE) {
      canvas.drawLine(17f, 23f, 27f, 26f, paint)
      canvas.drawLine(37f, 26f, 47f, 23f, paint)
    }
    paint.style = Paint.Style.STROKE
    path.reset()
    when (risk) {
      Risk.SUSPICIOUS -> canvas.drawCircle(32f, 46f, 4f, paint)
      Risk.ADULT -> canvas.drawLine(25f, 47f, 39f, 47f, paint)
      else -> {
        path.moveTo(24f, 49f); path.quadTo(32f, 40f, 40f, 49f)
        canvas.drawPath(path, paint)
      }
    }
    paint.style = Paint.Style.FILL
  }

  private fun drawCustom(canvas: Canvas, accent: Int) {
    val bitmap = image ?: return
    val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    val scale = maxOf(48f / bitmap.width, 48f / bitmap.height)
    val matrix = Matrix()
    matrix.setScale(scale, scale)
    matrix.postTranslate(32f - bitmap.width * scale / 2, 32f - bitmap.height * scale / 2)
    shader.setLocalMatrix(matrix)
    paint.shader = shader
    canvas.drawCircle(32f, 34f, 24f, paint)
    paint.shader = null
    paint.color = accent
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 3f
    canvas.drawCircle(32f, 34f, 25f, paint)
    paint.style = Paint.Style.FILL
  }

  private fun decodeImage(path: String): Bitmap? {
    if (path.isEmpty()) return null
    return try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(path, bounds)
      var sample = 1
      while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
      BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (_: Exception) { null }
  }
}
