package com.liquidglass.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.BatteryManager
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * The centerpiece Giant Prismatic Iridescent Liquid Glass Depth Clock
 * matching the reference couple screenshot (tall crystal digits showing
 * refracted wallpaper pixels inside, rainbow bevel chromatic dispersion,
 * shifting live light sheen, crystal water-droplet colon dots, and
 * optional foreground cutout depth sandwich!).
 */
class GlassClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clockPath = Path()
    private val digitRect = RectF()
    private val datePillRect = RectF()

    var tiltX: Float = 0f
    var tiltY: Float = 0f
    var screenParallaxX: Float = 0f
    var screenParallaxY: Float = 0f
    var onClockTap: (() -> Unit)? = null

    private var lastMinuteStr = ""
    private var flipProgress = 1f
    private var flipAnim: ValueAnimator? = null
    private var shimmerPhase = 0f
    private var running = false
    private var lastNs = 0L

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.nanoTime()
            val dt = if (lastNs == 0L) 0.016f else ((now - lastNs) / 1_000_000_000f).coerceIn(0.004f, 0.08f)
            lastNs = now
            val prefs = LiquidGlassApp.instance.prefs
            if (prefs.liveAnimations && prefs.clockAnimatedShimmer) {
                shimmerPhase = (shimmerPhase + dt * 22f) % 360f
            }
            val curKey = currentTimeKey()
            if (curKey != lastMinuteStr) {
                lastMinuteStr = curKey
                triggerFlip()
            }
            invalidate()
            val delay = if (prefs.clockShowSeconds || prefs.clockStyle == LauncherPrefs.CLOCK_ANALOG_HERO || (prefs.liveAnimations && prefs.clockAnimatedShimmer)) {
                if (prefs.perfQuality == LauncherPrefs.PERF_BATTERY) 120L else 33L
            } else 1000L
            postDelayed(this, delay)
        }
    }

    init {
        setOnClickListener { onClockTap?.invoke() }
        lastMinuteStr = currentTimeKey()
    }

    fun start() {
        if (!running) {
            running = true
            lastNs = 0L
            post(ticker)
        }
    }

    fun stop() {
        running = false
        removeCallbacks(ticker)
    }

    private fun triggerFlip() {
        flipAnim?.cancel()
        flipAnim = ValueAnimator.ofFloat(0.86f, 1f).apply {
            duration = 480L
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener {
                flipProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun currentTimeKey(): String {
        val cal = Calendar.getInstance()
        val prefs = LiquidGlassApp.instance.prefs
        return "${cal.get(Calendar.HOUR_OF_DAY)}:${cal.get(Calendar.MINUTE)}:${if (prefs.clockShowSeconds) cal.get(Calendar.SECOND) else 0}"
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val prefs = LiquidGlassApp.instance.prefs
        val cal = Calendar.getInstance()
        val style = prefs.clockStyle
        val sizeFactor = prefs.clockSizePercent / 100f
        val prism = prefs.clockPrismIntensity / 100f
        val shadow = prefs.clockDepthShadow / 100f

        // Depth parallax offset (clock sits between background wallpaper and floating dock/icons!)
        val depthX = tiltX * 14f * (prefs.tiltSensitivity / 100f)
        val depthY = tiltY * 10f * (prefs.tiltSensitivity / 100f)

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val screenW = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(w)
        val screenH = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(h)

        val topY = h * (prefs.clockTopOffsetPercent / 100f)

        canvas.save()
        canvas.translate(depthX, depthY)
        canvas.scale(flipProgress, flipProgress, w * 0.5f, topY + h * 0.14f)

        if (style == LauncherPrefs.CLOCK_ANALOG_HERO) {
            drawAnalogHeroClock(canvas, w * 0.5f, topY + w * 0.34f, w * 0.30f * sizeFactor, cal, prism, shadow, loc, screenW, screenH)
            if (prefs.clockShowDate) {
                drawDatePill(canvas, w * 0.5f, topY + w * 0.72f * sizeFactor, cal)
            }
            canvas.restore()
            return
        }

        val hFmt = if (prefs.clock24Hour) "HH" else "hh"
        val hourStr = SimpleDateFormat(hFmt, Locale.getDefault()).format(cal.time)
        val minStr = SimpleDateFormat("mm", Locale.getDefault()).format(cal.time)
        val secStr = SimpleDateFormat("ss", Locale.getDefault()).format(cal.time)

        val clockBottomY: Float
        if (style == LauncherPrefs.CLOCK_BOLD_DEPTH_STACK) {
            clockBottomY = drawStackedClock(canvas, w, topY, hourStr, minStr, sizeFactor, prism, shadow, loc, screenW, screenH)
        } else {
            clockBottomY = drawHorizontalGlassClock(canvas, w, topY, hourStr, minStr, if (prefs.clockShowSeconds) secStr else null, style, sizeFactor, prism, shadow, loc, screenW, screenH)
        }

        if (prefs.clockShowDate) {
            drawDatePill(canvas, w * 0.5f, clockBottomY + 22f * resources.displayMetrics.density, cal)
        }
        canvas.restore()
    }

    private fun drawHorizontalGlassClock(
        canvas: Canvas,
        w: Float,
        topY: Float,
        hourStr: String,
        minStr: String,
        secStr: String?,
        style: Int,
        sizeFactor: Float,
        prism: Float,
        shadow: Float,
        loc: IntArray,
        screenW: Float,
        screenH: Float
    ): Float {
        val density = resources.displayMetrics.density
        // Tall slender crystal typography matching the couple reference screenshot!
        val isTallGlass = (style == LauncherPrefs.CLOCK_PRISMATIC_GLASS)
        val scaleX = if (isTallGlass) 0.56f else 0.84f
        val textSize = (w * (if (isTallGlass) 0.52f else 0.30f) * sizeFactor).coerceAtLeast(48f)

        textPaint.typeface = Typeface.create(
            if (isTallGlass) "sans-serif-condensed" else "sans-serif-medium",
            Typeface.NORMAL
        )
        textPaint.textSize = textSize
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.letterSpacing = if (isTallGlass) 0.04f else -0.02f

        val hhWidth = textPaint.measureText(hourStr) * scaleX
        val mmWidth = textPaint.measureText(minStr) * scaleX
        val colonSpace = w * (if (isTallGlass) 0.07f else 0.06f) * sizeFactor
        val totalW = hhWidth + colonSpace + mmWidth
        val startX = (w - totalW) * 0.5f
        val baseline = topY + textSize * 0.82f

        val hourCx = startX + hhWidth * 0.5f
        val colonCx = startX + hhWidth + colonSpace * 0.5f
        val minCx = startX + hhWidth + colonSpace + mmWidth * 0.5f

        // Build tall faceted digit paths in screen-friendly coordinates
        clockPath.reset()
        val m = Matrix()
        val pHour = Path()
        textPaint.getTextPath(hourStr, 0, hourStr.length, 0f, 0f, pHour)
        m.setScale(scaleX, 1.0f)
        m.postTranslate(hourCx, baseline)
        pHour.transform(m)
        clockPath.addPath(pHour)

        val pMin = Path()
        textPaint.getTextPath(minStr, 0, minStr.length, 0f, 0f, pMin)
        m.setScale(scaleX, 1.0f)
        m.postTranslate(minCx, baseline)
        pMin.transform(m)
        clockPath.addPath(pMin)

        // Add two crystal water-droplet dots for the colon!
        val dotR = (if (isTallGlass) 8.5f else 6.5f) * density * sizeFactor
        val dot1Y = topY + textSize * 0.36f
        val dot2Y = topY + textSize * 0.59f
        clockPath.addCircle(colonCx, dot1Y, dotR, Path.Direction.CW)
        clockPath.addCircle(colonCx, dot2Y, dotR, Path.Direction.CW)

        clockPath.computeBounds(digitRect, true)

        drawGlassGlyphEffect(canvas, clockPath, digitRect, style, prism, shadow, loc, screenW, screenH)

        // Optional crisp seconds pill badge tucked bottom-right
        if (secStr != null) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG)
            sp.color = Color.argb(120, 255, 255, 255)
            val sr = RectF(digitRect.right - 34f * density, digitRect.bottom + 4f * density, digitRect.right + 4f * density, digitRect.bottom + 24f * density)
            canvas.drawRoundRect(sr, 10f * density, 10f * density, sp)
            sp.color = if (WallpaperManagerHelper.isTopBright) Color.rgb(30, 41, 59) else Color.WHITE
            sp.textSize = 11f * density
            sp.textAlign = Paint.Align.CENTER
            sp.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText(secStr, sr.centerX(), sr.centerY() + 4f * density, sp)
        }

        // Extra water-droplet specular glint on colon spheres
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.argb(230, 255, 255, 255)
        canvas.drawCircle(colonCx - dotR * 0.32f, dot1Y - dotR * 0.32f, dotR * 0.28f, paint)
        canvas.drawCircle(colonCx - dotR * 0.32f, dot2Y - dotR * 0.32f, dotR * 0.28f, paint)

        return digitRect.bottom
    }

    private fun drawStackedClock(
        canvas: Canvas,
        w: Float,
        topY: Float,
        hourStr: String,
        minStr: String,
        sizeFactor: Float,
        prism: Float,
        shadow: Float,
        loc: IntArray,
        screenW: Float,
        screenH: Float
    ): Float {
        val textSize = w * 0.38f * sizeFactor
        textPaint.typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        textPaint.textSize = textSize
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.letterSpacing = -0.04f

        clockPath.reset()
        val p1 = Path()
        textPaint.getTextPath(hourStr, 0, hourStr.length, w * 0.5f, topY + textSize * 0.78f, p1)
        clockPath.addPath(p1)
        val p2 = Path()
        textPaint.getTextPath(minStr, 0, minStr.length, w * 0.5f, topY + textSize * 1.56f, p2)
        clockPath.addPath(p2)
        clockPath.computeBounds(digitRect, true)

        drawGlassGlyphEffect(canvas, clockPath, digitRect, LauncherPrefs.CLOCK_PRISMATIC_GLASS, prism, shadow, loc, screenW, screenH)
        return digitRect.bottom
    }

    private fun drawGlassGlyphEffect(
        canvas: Canvas,
        path: Path,
        bounds: RectF,
        style: Int,
        prism: Float,
        shadow: Float,
        loc: IntArray,
        screenW: Float,
        screenH: Float
    ) {
        val density = resources.displayMetrics.density

        // 1. Floating 3D depth cast shadow
        if (shadow > 0.02f) {
            paint.style = Paint.Style.FILL
            paint.shader = null
            paint.setShadowLayer(22f * density * shadow, 0f, 10f * density * shadow, Color.argb((125 * shadow).toInt(), 0, 10, 28))
            paint.color = Color.argb((30 * shadow).toInt(), 0, 0, 0)
            canvas.drawPath(path, paint)
            paint.clearShadowLayer()
        }

        // 2. Clipped interior: LIVE REFRACTED WALLPAPER magnified through the crystal digits!
        val save = canvas.save()
        canvas.clipPath(path)

        val screenRect = RectF(
            bounds.left + loc[0],
            bounds.top + loc[1],
            bounds.right + loc[0],
            bounds.bottom + loc[1]
        )
        when (style) {
            LauncherPrefs.CLOCK_MINIMAL_FROSTED -> {
                WallpaperManagerHelper.drawRefractedWallpaper(
                    canvas, screenW, screenH, screenRect, bounds,
                    useBlurred = true, lensMagnify = 1.04f,
                    parallaxX = screenParallaxX, parallaxY = screenParallaxY, paint = paint
                )
                paint.color = Color.argb(110, 255, 255, 255)
                canvas.drawRect(bounds, paint)
            }
            LauncherPrefs.CLOCK_CRYSTAL_NEON -> {
                WallpaperManagerHelper.drawRefractedWallpaper(
                    canvas, screenW, screenH, screenRect, bounds,
                    useBlurred = false, lensMagnify = 1.16f,
                    parallaxX = screenParallaxX + tiltX * 18f, parallaxY = screenParallaxY + tiltY * 14f, paint = paint
                )
                paint.shader = LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    intArrayOf(
                        Color.argb(165, 56, 189, 248),
                        Color.argb(145, 232, 121, 249),
                        Color.argb(155, 52, 211, 153),
                    ),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(bounds, paint)
                paint.shader = null
            }
            else -> {
                // Prismatic Glass & Liquid Bubble: EXACT crystal refraction of the wallpaper!
                WallpaperManagerHelper.drawRefractedWallpaper(
                    canvas, screenW, screenH, screenRect, bounds,
                    useBlurred = false, lensMagnify = 1.22f,
                    parallaxX = screenParallaxX + tiltX * 24f,
                    parallaxY = screenParallaxY + tiltY * 18f,
                    paint = paint
                )
                // Soft luminous crystal glass tint + rainbow caustic wash
                paint.shader = LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    intArrayOf(
                        Color.argb(95, 255, 255, 255),
                        Color.argb((45 * prism).toInt(), 125, 211, 252),
                        Color.argb(30, 255, 255, 255),
                        Color.argb((52 * prism).toInt(), 253, 224, 71),
                        Color.argb((52 * prism).toInt(), 244, 114, 182),
                    ),
                    floatArrayOf(0f, 0.25f, 0.5f, 0.78f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(bounds, paint)
                paint.shader = null

                // Animated sliding glass sheen across the giant digits
                val sweepPos = (sin(Math.toRadians(shimmerPhase.toDouble())).toFloat() * 0.5f + 0.5f)
                GlassDrawUtils.drawDiagonalShine(canvas, bounds, sweepPos, 0.52f, paint)
            }
        }
        canvas.restoreToCount(save)

        // 3. Thick faceted CHROMATIC RAINBOW DISPERSION BEVEL edges (exact couple screenshot vibe!)
        val strokeBase = (if (style == LauncherPrefs.CLOCK_LIQUID_BUBBLE) 5.2f else 3.8f) * density
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND

        // Cyan / blue shifted refraction bevel
        canvas.save()
        canvas.translate(-1.3f * density, -0.8f * density)
        paint.strokeWidth = strokeBase * 1.1f
        paint.color = Color.argb((165 * prism).toInt(), 56, 220, 255)
        canvas.drawPath(path, paint)
        canvas.restore()

        // Warm gold / magenta shifted refraction bevel
        canvas.save()
        canvas.translate(1.4f * density, 1.0f * density)
        paint.strokeWidth = strokeBase * 1.0f
        paint.color = Color.argb((165 * prism).toInt(), 255, 190, 95)
        canvas.drawPath(path, paint)
        canvas.restore()

        // Main sweeping rainbow crystal edge
        val sweep = SweepGradient(
            bounds.centerX(), bounds.centerY(),
            intArrayOf(
                Color.argb((235 * prism.coerceAtLeast(0.3f)).toInt(), 255, 255, 255),
                Color.argb((210 * prism).toInt(), 90, 230, 255),
                Color.argb((220 * prism).toInt(), 255, 130, 200),
                Color.argb((215 * prism).toInt(), 255, 220, 90),
                Color.argb((215 * prism).toInt(), 110, 245, 190),
                Color.argb((235 * prism.coerceAtLeast(0.3f)).toInt(), 255, 255, 255),
            ),
            null
        )
        val sm = Matrix()
        sm.postRotate(shimmerPhase + tiltX * 40f, bounds.centerX(), bounds.centerY())
        sweep.setLocalMatrix(sm)
        paint.shader = sweep
        paint.strokeWidth = strokeBase * 0.92f
        canvas.drawPath(path, paint)

        // Razor-sharp inner white diamond specular edge
        paint.shader = null
        paint.color = Color.argb(225, 255, 255, 255)
        paint.strokeWidth = 1.4f * density
        canvas.drawPath(path, paint)
    }

    private fun drawAnalogHeroClock(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        cal: Calendar,
        prism: Float,
        shadow: Float,
        loc: IntArray,
        screenW: Float,
        screenH: Float
    ) {
        val density = resources.displayMetrics.density
        val circleRect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val circlePath = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }

        if (shadow > 0f) {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb((55 * shadow).toInt(), 0, 8, 22)
            canvas.drawCircle(cx, cy + 8f * density, radius * 1.02f, paint)
        }

        val save = canvas.save()
        canvas.clipPath(circlePath)
        val sRect = RectF(circleRect.left + loc[0], circleRect.top + loc[1], circleRect.right + loc[0], circleRect.bottom + loc[1])
        WallpaperManagerHelper.drawRefractedWallpaper(
            canvas, screenW, screenH, sRect, circleRect,
            useBlurred = true, lensMagnify = 1.12f,
            parallaxX = screenParallaxX, parallaxY = screenParallaxY, paint = paint
        )
        paint.color = Color.argb(72, 255, 255, 255)
        canvas.drawRect(circleRect, paint)
        canvas.restoreToCount(save)

        GlassDrawUtils.drawPrismaticRim(canvas, circleRect, circlePath, 4.5f * density, prism.coerceAtLeast(0.45f), shimmerPhase, paint)

        val textColor = if (WallpaperManagerHelper.isTopBright) Color.rgb(18, 24, 38) else Color.WHITE
        paint.color = textColor
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = radius * 0.21f
        for (i in 1..12) {
            val a = Math.toRadians((i * 30 - 90).toDouble())
            val nx = cx + (cos(a) * radius * 0.78f).toFloat()
            val ny = cy + (sin(a) * radius * 0.78f).toFloat() + radius * 0.07f
            canvas.drawText(i.toString(), nx, ny, paint)
        }
        val hr = cal.get(Calendar.HOUR)
        val min = cal.get(Calendar.MINUTE)
        val sec = cal.get(Calendar.SECOND)
        val ms = cal.get(Calendar.MILLISECOND)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        val ha = Math.toRadians(((hr + min / 60f) * 30f - 90f).toDouble())
        paint.strokeWidth = radius * 0.07f
        canvas.drawLine(cx, cy, cx + (cos(ha) * radius * 0.48f).toFloat(), cy + (sin(ha) * radius * 0.48f).toFloat(), paint)
        val ma = Math.toRadians(((min + sec / 60f) * 6f - 90f).toDouble())
        paint.strokeWidth = radius * 0.05f
        canvas.drawLine(cx, cy, cx + (cos(ma) * radius * 0.68f).toFloat(), cy + (sin(ma) * radius * 0.68f).toFloat(), paint)
        val sa = Math.toRadians(((sec + ms / 1000f) * 6f - 90f).toDouble())
        paint.color = Color.rgb(239, 68, 68)
        paint.strokeWidth = radius * 0.022f
        canvas.drawLine(cx - (cos(sa) * radius * 0.16f).toFloat(), cy - (sin(sa) * radius * 0.16f).toFloat(), cx + (cos(sa) * radius * 0.80f).toFloat(), cy + (sin(sa) * radius * 0.80f).toFloat(), paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, radius * 0.055f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, radius * 0.025f, paint)
    }

    private fun drawDatePill(canvas: Canvas, cx: Float, topY: Float, cal: Calendar) {
        val density = resources.displayMetrics.density
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val dateStr = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(cal.time)
        val label = if (pct in 0..100) "$dateStr  •  $pct%" else dateStr

        pillPaint.textSize = 13f * density
        pillPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        pillPaint.textAlign = Paint.Align.CENTER
        val tw = pillPaint.measureText(label)
        val pw = tw + 28f * density
        val ph = 28f * density
        datePillRect.set(cx - pw * 0.5f, topY, cx + pw * 0.5f, topY + ph)

        // Frosted glass pill backdrop
        pillPaint.style = Paint.Style.FILL
        pillPaint.color = if (WallpaperManagerHelper.isTopBright) Color.argb(110, 255, 255, 255) else Color.argb(82, 15, 23, 42)
        canvas.drawRoundRect(datePillRect, ph * 0.5f, ph * 0.5f, pillPaint)

        // Delicate rim
        pillPaint.style = Paint.Style.STROKE
        pillPaint.strokeWidth = 1.1f * density
        pillPaint.color = Color.argb(150, 255, 255, 255)
        canvas.drawRoundRect(datePillRect, ph * 0.5f, ph * 0.5f, pillPaint)

        // Text
        pillPaint.style = Paint.Style.FILL
        pillPaint.color = if (WallpaperManagerHelper.isTopBright) Color.rgb(18, 24, 38) else Color.WHITE
        val fm = pillPaint.fontMetrics
        val ty = datePillRect.centerY() - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(label, cx, ty, pillPaint)
    }
}
