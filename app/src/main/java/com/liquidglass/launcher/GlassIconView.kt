package com.liquidglass.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextUtils
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import kotlin.math.sin

/**
 * Individual live-animated Liquid Glass app or folder icon cell!
 * Features:
 * - Real-time wallpaper bubble refraction directly behind the icon
 * - Smooth continuous floating/breathing micro-bobbing wave
 * - Diagonal specular shine sweep gliding across the crystal face
 * - Live ticking hands on the Clock app icon
 * - Spring bounce press physics
 * - Folder 2x2 glass mini-grid preview
 */
class GlassIconView(context: Context) : View(context) {

    var appEntry: AppEntry? = null
    var folderItem: HomeItem.FolderItem? = null
    var folderPreviewBitmaps: List<Bitmap> = emptyList()
    var isClockIcon: Boolean = false
    var animPhaseOffset: Float = 0f
    var screenParallaxX: Float = 0f
    var screenParallaxY: Float = 0f
    var onTap: (() -> Unit)? = null
    var onLongTap: (() -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val iconRect = RectF()
    private val screenRect = RectF()
    private val loc = IntArray(2)
    private var clipPath: Path? = null
    private var lastClipKey = ""

    private var pressScale = 1f
    private var targetScale = 1f
    private var shineAnim = 0f
    private var floatY = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                targetScale = 0.88f
                animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                targetScale = 1f
                animate().scaleX(1f).scaleY(1f)
                    .setDuration(260)
                    .setInterpolator(android.view.animation.OvershootInterpolator(2.8f))
                    .start()
            }
        }
        return super.onTouchEvent(event)
    }

    /** Driven from workspace shared 60/120Hz choreographer loop — zero per-icon Handler overhead! */
    fun updateLiveAnimation(elapsedSec: Float) {
        val prefs = LiquidGlassApp.instance.prefs
        if (!prefs.liveAnimations) {
            floatY = 0f
            shineAnim = -1f
            return
        }
        val amp = (prefs.iconFloatIntensity / 100f) * 3.4f * resources.displayMetrics.density
        floatY = sin((elapsedSec * 1.65f + animPhaseOffset).toDouble()).toFloat() * amp
        if (prefs.iconShineSweep) {
            val cycle = (elapsedSec * 0.24f + animPhaseOffset * 0.17f) % 4.5f
            shineAnim = if (cycle < 0.85f) cycle / 0.85f else -1f
        } else {
            shineAnim = -1f
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val prefs = LiquidGlassApp.instance.prefs
        val density = resources.displayMetrics.density
        val showLbl = prefs.showLabels && (folderItem != null || appEntry != null)
        val lblHeight = if (showLbl) (prefs.labelSizeSp + 8) * density else 0f

        val maxIcon = minOf(w * 0.90f, (h - lblHeight) * 0.94f)
        val desiredIcon = prefs.iconSizeDp * density
        val iconSize = minOf(maxIcon, desiredIcon).coerceAtLeast(30f * density)

        val ix = (w - iconSize) * 0.5f
        val iy = ((h - lblHeight - iconSize) * 0.5f).coerceAtLeast(2f * density) + floatY
        iconRect.set(ix, iy, ix + iconSize, iy + iconSize)

        val effectiveShape = if (prefs.iconStyle == LauncherPrefs.ICON_STYLE_BUBBLE_LENS) {
            LauncherPrefs.ICON_SHAPE_CIRCLE
        } else prefs.iconShape
        val clipKey = "$ix|$iy|$iconSize|$effectiveShape"
        if (clipKey != lastClipKey || clipPath == null) {
            val insetRect = RectF(iconRect.left + iconSize * 0.055f, iconRect.top + iconSize * 0.055f, iconRect.right - iconSize * 0.055f, iconRect.bottom - iconSize * 0.055f)
            clipPath = GlassDrawUtils.buildSquirclePath(insetRect, effectiveShape)
            lastClipKey = clipKey
        }
        val cp = clipPath!!

        // 1. Live wallpaper bubble refraction right behind transparent/frosted glass icons!
        if (prefs.iconStyle != LauncherPrefs.ICON_STYLE_COLORFUL_GLASS || prefs.glassTransparency < 92) {
            getLocationOnScreen(loc)
            screenRect.set(
                iconRect.left + loc[0],
                iconRect.top + loc[1],
                iconRect.right + loc[0],
                iconRect.bottom + loc[1]
            )
            val screenW = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(w)
            val screenH = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(h)
            val save = canvas.save()
            canvas.clipPath(cp)
            WallpaperManagerHelper.drawRefractedWallpaper(
                canvas, screenW, screenH, screenRect, iconRect,
                useBlurred = (prefs.iconStyle == LauncherPrefs.ICON_STYLE_CRYSTAL_FROSTED),
                lensMagnify = if (prefs.iconStyle == LauncherPrefs.ICON_STYLE_BUBBLE_LENS) 1.24f else 1.12f,
                parallaxX = screenParallaxX, parallaxY = screenParallaxY,
                paint = paint
            )
            canvas.restoreToCount(save)
        }

        // 2. Draw icon bitmap OR 2x2 frosted liquid-glass Folder tile
        val folder = folderItem
        if (folder != null) {
            drawFolderGlass(canvas, iconRect, cp, folder, prefs, density)
        } else {
            val bmp = appEntry?.icon
            if (bmp != null && !bmp.isRecycled) {
                paint.alpha = 255
                canvas.drawBitmap(bmp, null, iconRect, paint)
            }
            if (isClockIcon && prefs.liveClockIcon && prefs.liveAnimations) {
                LiquidGlassIconEngine.drawLiveClockHandsOverlay(canvas, iconRect, paint)
            }
        }

        // 3. Gliding live specular glass shine sweep
        if (shineAnim in 0f..1f) {
            val save = canvas.save()
            canvas.clipPath(cp)
            GlassDrawUtils.drawDiagonalShine(canvas, iconRect, shineAnim, 0.42f, paint)
            canvas.restoreToCount(save)
        }

        // 4. Label underneath with smart crisp shadow for readability on bright blossom photos
        if (showLbl) {
            val rawTitle = folder?.title ?: appEntry?.label ?: ""
            labelPaint.color = Color.WHITE
            labelPaint.textSize = prefs.labelSizeSp * density
            labelPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            labelPaint.textAlign = Paint.Align.CENTER
            labelPaint.setShadowLayer(5.5f * density, 0f, 1.8f * density, Color.argb(210, 0, 8, 22))
            val ellipsized = TextUtils.ellipsize(rawTitle, labelPaint, w - 4f * density, TextUtils.TruncateAt.END).toString()
            val ly = iconRect.bottom + (prefs.labelSizeSp + 2.5f) * density - floatY
            canvas.drawText(ellipsized, w * 0.5f, ly, labelPaint)
            labelPaint.clearShadowLayer()
        }
    }

    private fun drawFolderGlass(
        canvas: Canvas,
        rect: RectF,
        clipPath: Path,
        folder: HomeItem.FolderItem,
        prefs: LauncherPrefs,
        density: Float
    ) {
        val save = canvas.save()
        canvas.clipPath(clipPath)
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.argb(92, 240, 248, 255)
        canvas.drawRect(rect, paint)

        // 2x2 miniature colorful icons inside folder!
        val pad = rect.width() * 0.16f
        val gap = rect.width() * 0.06f
        val miniSz = (rect.width() - pad * 2f - gap) * 0.5f
        for (i in 0 until minOf(4, folderPreviewBitmaps.size)) {
            val r = i / 2
            val c = i % 2
            val mx = rect.left + pad + c * (miniSz + gap)
            val my = rect.top + pad + r * (miniSz + gap)
            val bmp = folderPreviewBitmaps[i]
            if (!bmp.isRecycled) {
                canvas.drawBitmap(bmp, null, RectF(mx, my, mx + miniSz, my + miniSz), paint)
            }
        }
        canvas.restoreToCount(save)

        GlassDrawUtils.drawPrismaticRim(
            canvas, rect, clipPath,
            strokeWidth = 2.8f * density,
            intensity = (prefs.chromaticIntensity / 100f).coerceAtLeast(0.45f),
            phaseAngleDeg = folder.id.hashCode().toFloat() % 360f,
            paint = paint
        )
    }
}
