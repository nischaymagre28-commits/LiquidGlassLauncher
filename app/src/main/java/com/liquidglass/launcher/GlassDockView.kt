package com.liquidglass.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Floating Liquid Glass Dock capsule + Search pill + Glass Page Indicator dots
 * matching the exact bottom visual language of the couple reference screenshots!
 * Refracts and magnifies the live wallpaper directly underneath the capsule
 * with thick rainbow chromatic aberration bevel edges.
 */
class GlassDockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pillRect = RectF()
    private val screenRect = RectF()
    private val loc = IntArray(2)
    private val pillPath = Path()
    private val row = LinearLayout(context)

    var screenParallaxX = 0f
    var screenParallaxY = 0f
    var tiltAngleDeg = 0f
    val iconViews = mutableListOf<GlassIconView>()

    init {
        setWillNotDraw(false)
        row.orientation = LinearLayout.HORIZONTAL
        row.clipChildren = false
        row.clipToPadding = false
        val d = resources.displayMetrics.density
        val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
        }
        addView(row, lp)
        clipChildren = false
        clipToPadding = false
    }

    fun bindApps(
        apps: List<AppEntry>,
        onLaunch: (AppEntry) -> Unit,
        onLongPress: (AppEntry, View) -> Unit
    ) {
        row.removeAllViews()
        iconViews.clear()
        val d = resources.displayMetrics.density
        apps.forEachIndexed { idx, app ->
            val v = GlassIconView(context).apply {
                appEntry = app
                animPhaseOffset = idx * 0.9f
                isClockIcon = IconPackMapper.resolveIconName(app.packageName, app.label) == "clock"
                setOnClickListener { onLaunch(app) }
                setOnLongClickListener { onLongPress(app, this); true }
            }
            val lp = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            lp.marginStart = (2 * d).toInt()
            lp.marginEnd = (2 * d).toInt()
            row.addView(v, lp)
            iconViews.add(v)
        }
    }

    fun tickLive(elapsedSec: Float) {
        iconViews.forEach {
            it.screenParallaxX = screenParallaxX
            it.screenParallaxY = screenParallaxY
            it.updateLiveAnimation(elapsedSec)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val prefs = LiquidGlassApp.instance.prefs
        val d = resources.displayMetrics.density

        pillRect.set(2f * d, 2f * d, w - 2f * d, h - 2f * d)
        val radius = pillRect.height() * 0.5f
        pillPath.reset()
        pillPath.addRoundRect(pillRect, radius, radius, Path.Direction.CW)

        // Subtle floating shadow under glass capsule
        bgPaint.style = Paint.Style.FILL
        bgPaint.shader = null
        bgPaint.color = Color.argb(80, 0, 6, 18)
        canvas.drawRoundRect(
            RectF(pillRect.left + 4f * d, pillRect.top + 6f * d, pillRect.right - 4f * d, pillRect.bottom + 6f * d),
            radius, radius, bgPaint
        )

        // Refracted magnified wallpaper right beneath the dock capsule!
        val save = canvas.save()
        canvas.clipPath(pillPath)
        getLocationOnScreen(loc)
        screenRect.set(loc[0] + pillRect.left, loc[1] + pillRect.top, loc[0] + pillRect.right, loc[1] + pillRect.bottom)
        val sw = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(w)
        val sh = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(h)
        WallpaperManagerHelper.drawRefractedWallpaper(
            canvas, sw, sh, screenRect, pillRect,
            useBlurred = false, lensMagnify = 1.18f,
            parallaxX = screenParallaxX, parallaxY = screenParallaxY,
            paint = bgPaint
        )
        // Translucent frosted liquid sheen
        bgPaint.shader = LinearGradient(
            pillRect.left, pillRect.top, pillRect.left, pillRect.bottom,
            intArrayOf(
                Color.argb(72, 255, 255, 255),
                Color.argb(26, 220, 238, 255),
                Color.argb(58, 12, 20, 38),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(pillRect, bgPaint)
        bgPaint.shader = null
        canvas.restoreToCount(save)

        // Thick chromatic rainbow prism bevel rim matching couple screenshot!
        GlassDrawUtils.drawPrismaticRim(
            canvas, pillRect, pillPath,
            strokeWidth = 3.2f * d,
            intensity = (prefs.chromaticIntensity / 100f).coerceAtLeast(0.45f),
            phaseAngleDeg = tiltAngleDeg,
            paint = bgPaint
        )
    }
}

/** Floating frosted glass "Search" pill above the dock. */
class GlassSearchPillView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val d = resources.displayMetrics.density
        rect.set(1.5f * d, 1.5f * d, w - 1.5f * d, h - 1.5f * d)
        val r = rect.height() * 0.5f
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)

        paint.style = Paint.Style.FILL
        paint.color = Color.argb(122, 28, 36, 48)
        canvas.drawPath(path, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * d
        paint.color = Color.argb(165, 255, 255, 255)
        canvas.drawPath(path, paint)

        // Magnifying glass vector icon
        val cx = w * 0.5f - 28f * d
        val cy = h * 0.5f
        val mr = 5.6f * d
        paint.strokeWidth = 1.8f * d
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy - 1f * d, mr, paint)
        canvas.drawLine(cx + mr * 0.72f, cy + mr * 0.62f, cx + mr * 1.48f, cy + mr * 1.38f, paint)

        // "Search" text
        paint.style = Paint.Style.FILL
        paint.textSize = 13f * d
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textAlign = Paint.Align.LEFT
        val fm = paint.fontMetrics
        canvas.drawText("Search", cx + 14f * d, cy - (fm.ascent + fm.descent) * 0.5f, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start()
        } else if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            animate().scaleX(1f).scaleY(1f).setDuration(220).start()
        }
        return super.onTouchEvent(event)
    }
}

/** Liquid glass pill page indicator dots between grid & search pill. */
class GlassPageIndicator @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var pageCount: Int = 3
        set(v) { field = v.coerceAtLeast(1); invalidate() }
    var currentPos: Float = 1f
        set(v) { field = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val dotR = 3.2f * d
        val activeW = 16f * d
        val gap = 7f * d
        val totalW = (pageCount - 1) * (dotR * 2 + gap) + activeW
        var x = (width - totalW) * 0.5f
        val cy = height * 0.5f

        for (i in 0 until pageCount) {
            val prox = (1f - kotlin.math.abs(currentPos - i)).coerceIn(0f, 1f)
            val pw = dotR * 2 + (activeW - dotR * 2) * prox
            val rect = RectF(x, cy - dotR, x + pw, cy + dotR)
            paint.style = Paint.Style.FILL
            paint.color = Color.argb((110 + 135 * prox).toInt(), 255, 255, 255)
            canvas.drawRoundRect(rect, dotR, dotR, paint)
            if (prox > 0.4f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 0.8f * d
                paint.color = Color.argb((140 * prox).toInt(), 125, 211, 252)
                canvas.drawRoundRect(rect, dotR, dotR, paint)
            }
            x += pw + gap
        }
    }
}
