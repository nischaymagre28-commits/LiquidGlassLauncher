package com.liquidglass.launcher

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import kotlin.math.abs
import kotlin.math.max

/**
 * Generates and caches uniform hyper-realistic Liquid Glass icons for ALL installed apps.
 * - Uses our 69 bespoke colorful 3D liquid glass icons for popular apps.
 * - Dynamically wraps ANY other app inside a crystal squircle with rainbow prism bevel,
 *   caustic dominant-color tint, glossy specular reflections, and clear water droplets.
 */
object LiquidGlassIconEngine {

    private const val RENDER_SIZE = 224
    private val cache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(28 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    private val rawAssetNames by lazy { mutableSetOf<String>() }
    private var assetsIndexed = false

    fun clearCache() {
        cache.evictAll()
    }

    fun getAvailableIconNames(context: Context): List<String> {
        ensureIndexed(context)
        return rawAssetNames.sorted()
    }

    private fun ensureIndexed(context: Context) {
        if (assetsIndexed) return
        try {
            val list = context.assets.list("icons") ?: emptyArray()
            for (f in list) {
                if (f.endsWith(".webp")) rawAssetNames.add(f.removeSuffix(".webp"))
            }
            assetsIndexed = true
        } catch (_: Exception) {}
    }

    fun getGlassIcon(
        context: Context,
        pm: PackageManager,
        packageName: String,
        activityName: String,
        label: String,
        overrideAssetName: String? = null
    ): Bitmap {
        ensureIndexed(context)
        val prefs = LiquidGlassApp.instance.prefs
        val style = prefs.iconStyle
        val shape = prefs.iconShape
        val droplets = prefs.iconDroplets
        val prism = prefs.chromaticIntensity
        val trans = prefs.glassTransparency
        val key = "$packageName/$activityName|$overrideAssetName|$style|$shape|$droplets|$prism|$trans"
        cache.get(key)?.let { return it }

        val assetName = overrideAssetName ?: IconPackMapper.resolveIconName(packageName, label)
        val bespokeBmp = if (assetName != null && rawAssetNames.contains(assetName)) {
            loadAssetBitmap(context, assetName)
        } else null

        val result = when (style) {
            LauncherPrefs.ICON_STYLE_CRYSTAL_FROSTED -> {
                val src = loadNativeDrawable(pm, packageName, activityName)
                renderCrystalFrostedIcon(src, shape, droplets, prism, trans, packageName.hashCode())
            }
            LauncherPrefs.ICON_STYLE_BUBBLE_LENS -> {
                if (bespokeBmp != null) {
                    renderBespokeGlassIcon(bespokeBmp, LauncherPrefs.ICON_SHAPE_CIRCLE, droplets, prism, trans, packageName.hashCode(), forceLens = true)
                } else {
                    val src = loadNativeDrawable(pm, packageName, activityName)
                    renderDynamicColorfulGlassIcon(src, LauncherPrefs.ICON_SHAPE_CIRCLE, droplets, prism, trans, packageName.hashCode(), forceBubble = true)
                }
            }
            else -> {
                // Colorful Liquid Glass (Default!)
                if (bespokeBmp != null) {
                    renderBespokeGlassIcon(bespokeBmp, shape, droplets, prism, trans, packageName.hashCode(), forceLens = false)
                } else {
                    val src = loadNativeDrawable(pm, packageName, activityName)
                    renderDynamicColorfulGlassIcon(src, shape, droplets, prism, trans, packageName.hashCode(), forceBubble = false)
                }
            }
        }
        cache.put(key, result)
        return result
    }

    private fun loadAssetBitmap(context: Context, name: String): Bitmap? {
        return try {
            context.assets.open("icons/$name.webp").use { input ->
                BitmapFactory.decodeStream(input)
            }
        } catch (_: Exception) { null }
    }

    private fun loadNativeDrawable(pm: PackageManager, pkg: String, activity: String): Drawable? {
        return try {
            val cn = android.content.ComponentName(pkg, activity)
            pm.getActivityIcon(cn)
        } catch (_: Exception) {
            try { pm.getApplicationIcon(pkg) } catch (_: Exception) { null }
        }
    }

    private fun drawableToBitmap(d: Drawable?, size: Int, extractForegroundOnly: Boolean): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        if (d == null) return out
        val c = Canvas(out)
        if (extractForegroundOnly && Build.VERSION.SDK_INT >= 26 && d is AdaptiveIconDrawable) {
            val fg = d.foreground
            if (fg != null) {
                // Adaptive foregrounds have 18dp safe margin around 108dp canvas -> zoom gently
                val pad = -(size * 0.20f).toInt()
                fg.setBounds(pad, pad, size - pad, size - pad)
                fg.draw(c)
                return out
            }
        }
        if (d is BitmapDrawable && d.bitmap != null) {
            val src = d.bitmap
            val dst = RectF(0f, 0f, size.toFloat(), size.toFloat())
            c.drawBitmap(src, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            return out
        }
        d.setBounds(0, 0, size, size)
        d.draw(c)
        return out
    }

    /** Extract a vibrant dominant color from any app icon so its glass shell glows with matching hue. */
    private fun extractDominantColor(bmp: Bitmap): Int {
        var rSum = 0L; var gSum = 0L; var bSum = 0L; var wSum = 0L
        val hsv = FloatArray(3)
        val step = max(1, bmp.width / 16)
        for (y in 0 until bmp.height step step) {
            for (x in 0 until bmp.width step step) {
                val p = bmp.getPixel(x, y)
                val a = Color.alpha(p)
                if (a < 160) continue
                Color.colorToHSV(p, hsv)
                val weight = (1 + (hsv[1] * 8f).toInt()).toLong()
                rSum += Color.red(p) * weight
                gSum += Color.green(p) * weight
                bSum += Color.blue(p) * weight
                wSum += weight
            }
        }
        if (wSum == 0L) return Color.rgb(120, 200, 255)
        val avg = Color.rgb((rSum / wSum).toInt(), (gSum / wSum).toInt(), (bSum / wSum).toInt())
        Color.colorToHSV(avg, hsv)
        hsv[1] = (hsv[1] * 1.25f).coerceIn(0.35f, 0.92f)
        hsv[2] = hsv[2].coerceIn(0.55f, 0.96f)
        return Color.HSVToColor(hsv)
    }

    private fun renderBespokeGlassIcon(
        src: Bitmap,
        shape: Int,
        droplets: Boolean,
        prismPercent: Int,
        transPercent: Int,
        seed: Int,
        forceLens: Boolean
    ): Bitmap {
        val out = Bitmap.createBitmap(RENDER_SIZE, RENDER_SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val pad = RENDER_SIZE * 0.055f
        val rect = RectF(pad, pad, RENDER_SIZE - pad, RENDER_SIZE - pad)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // Subtle soft ground shadow so icons float in 3D depth over wallpaper
        paint.color = Color.argb(62, 0, 8, 22)
        val shadowRect = RectF(rect.left + 2f, rect.top + 8f, rect.right - 2f, rect.bottom + 8f)
        val shadowPath = GlassDrawUtils.buildSquirclePath(shadowRect, shape)
        c.drawPath(shadowPath, paint)

        val clipPath = GlassDrawUtils.buildSquirclePath(rect, shape)
        val save = c.save()
        c.clipPath(clipPath)

        // Semi-transparent luminous crystal backing subtle tint so icons pop cleanly over busy photos
        val backAlpha = ((transPercent / 100f) * 38f).toInt().coerceIn(0, 48)
        if (backAlpha > 0 && !forceLens) {
            paint.color = Color.argb(backAlpha, 255, 255, 255)
            c.drawRect(rect, paint)
        }

        // Draw bespoke generated liquid glass artwork
        paint.alpha = if (forceLens) 235 else (200 + (transPercent / 100f) * 55f).toInt().coerceIn(190, 255)
        val drawRect = if (forceLens) {
            val ins = RENDER_SIZE * 0.02f
            RectF(ins, ins, RENDER_SIZE - ins, RENDER_SIZE - ins)
        } else {
            RectF(pad * 0.65f, pad * 0.65f, RENDER_SIZE - pad * 0.65f, RENDER_SIZE - pad * 0.65f)
        }
        c.drawBitmap(src, null, drawRect, paint)
        paint.alpha = 255

        // Add glossy top dome highlight for unified glass sheen
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.centerY(),
            intArrayOf(Color.argb(72, 255, 255, 255), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        c.drawRect(rect.left, rect.top, rect.right, rect.centerY(), paint)
        paint.shader = null

        if (droplets && forceLens) {
            GlassDrawUtils.drawWaterDroplets(c, rect, seed, 6, paint)
        }
        c.restoreToCount(save)

        // Chromatic rainbow rim overlay matching the reference screenshots
        if (prismPercent > 5 || forceLens) {
            val rimStrength = (prismPercent / 100f) * (if (forceLens) 0.92f else 0.42f)
            GlassDrawUtils.drawPrismaticRim(
                c, rect, clipPath,
                strokeWidth = RENDER_SIZE * (if (forceLens) 0.032f else 0.016f),
                intensity = rimStrength,
                phaseAngleDeg = (seed % 360).toFloat(),
                paint = paint
            )
        }
        return out
    }

    /**
     * Wraps ANY arbitrary Android app icon in a jaw-dropping colorful 3D liquid glass squircle
     * with dominant-hue inner refraction, water droplets, top gloss dome, and chromatic bevel rim!
     */
    private fun renderDynamicColorfulGlassIcon(
        drawable: Drawable?,
        shape: Int,
        droplets: Boolean,
        prismPercent: Int,
        transPercent: Int,
        seed: Int,
        forceBubble: Boolean
    ): Bitmap {
        val out = Bitmap.createBitmap(RENDER_SIZE, RENDER_SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val pad = RENDER_SIZE * 0.06f
        val rect = RectF(pad, pad, RENDER_SIZE - pad, RENDER_SIZE - pad)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val rawFull = drawableToBitmap(drawable, 180, extractForegroundOnly = false)
        val rawFg = drawableToBitmap(drawable, 180, extractForegroundOnly = true)
        val dominant = extractDominantColor(rawFull)
        val dr = Color.red(dominant)
        val dg = Color.green(dominant)
        val db = Color.blue(dominant)

        // 1. Floating drop shadow
        paint.color = Color.argb(72, 0, 10, 28)
        val shadowRect = RectF(rect.left + 2f, rect.top + 8f, rect.right - 2f, rect.bottom + 9f)
        c.drawPath(GlassDrawUtils.buildSquirclePath(shadowRect, shape), paint)

        val clipPath = GlassDrawUtils.buildSquirclePath(rect, shape)
        val save = c.save()
        c.clipPath(clipPath)

        // 2. Translucent crystal glass tile background tinted softly with app's vibrant dominant hue
        val bodyAlpha = (128 + (transPercent / 100f) * 90f).toInt().coerceIn(115, 225)
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(bodyAlpha, 248, 252, 255),
                Color.argb((bodyAlpha * 0.88f).toInt(), (215 + dr * 0.15f).toInt().coerceAtMost(255), (222 + dg * 0.15f).toInt().coerceAtMost(255), (230 + db * 0.15f).toInt().coerceAtMost(255)),
                Color.argb((bodyAlpha * 0.92f).toInt(), (190 + dr * 0.25f).toInt().coerceAtMost(255), (195 + dg * 0.25f).toInt().coerceAtMost(255), (205 + db * 0.25f).toInt().coerceAtMost(255)),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(rect, paint)
        paint.shader = null

        // 3. Soft internal colored caustic glow radiating from bottom corner
        paint.shader = RadialGradient(
            rect.centerX() + rect.width() * 0.16f,
            rect.centerY() + rect.height() * 0.22f,
            rect.width() * 0.68f,
            intArrayOf(Color.argb(120, dr, dg, db), Color.argb(30, dr, dg, db), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(rect, paint)
        paint.shader = null

        // 4. Inner app artwork clipped cleanly inside a nested rounded crystal frame with jelly depth
        val isAdaptive = Build.VERSION.SDK_INT >= 26 && drawable is AdaptiveIconDrawable
        val artInset = rect.width() * (if (isAdaptive) 0.11f else 0.16f)
        val artRect = RectF(rect.left + artInset, rect.top + artInset, rect.right - artInset, rect.bottom - artInset)
        val artSave = c.save()
        if (!isAdaptive) {
            c.clipPath(GlassDrawUtils.buildSquirclePath(artRect, shape))
        }
        // Subtle inner drop shadow under glyph for 3D floating-in-glass feel
        paint.colorFilter = null
        val glyphToDraw = if (isAdaptive) rawFg else rawFull
        // Boost color vibrancy slightly so dynamic icons look like glossy jelly glass
        val cm = ColorMatrix().apply { setSaturation(1.22f) }
        paint.colorFilter = ColorMatrixColorFilter(cm)
        c.drawBitmap(glyphToDraw, null, artRect, paint)
        paint.colorFilter = null
        c.restoreToCount(artSave)

        // 5. Curved glossy liquid-glass top specular dome reflection
        val domeRect = RectF(rect.left - rect.width() * 0.1f, rect.top - rect.height() * 0.25f, rect.right + rect.width() * 0.1f, rect.top + rect.height() * 0.52f)
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.left, domeRect.bottom,
            intArrayOf(Color.argb(145, 255, 255, 255), Color.argb(38, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawOval(domeRect, paint)
        paint.shader = null

        // 6. Thick internal translucent bevel halo
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = RENDER_SIZE * 0.065f
        paint.color = Color.argb(95, dr, dg, db)
        c.drawPath(clipPath, paint)
        paint.strokeWidth = RENDER_SIZE * 0.032f
        paint.color = Color.argb(115, 255, 255, 255)
        c.drawPath(clipPath, paint)
        paint.style = Paint.Style.FILL

        // 7. Realistic water droplets scattered along glass rim
        if (droplets) {
            GlassDrawUtils.drawWaterDroplets(c, rect, seed, if (forceBubble) 9 else 7, paint)
        }
        c.restoreToCount(save)

        // 8. Prismatic rainbow crystal edge refraction
        GlassDrawUtils.drawPrismaticRim(
            c, rect, clipPath,
            strokeWidth = RENDER_SIZE * (if (forceBubble) 0.034f else 0.028f),
            intensity = (prismPercent / 100f).coerceAtLeast(0.28f),
            phaseAngleDeg = (abs(seed) % 360).toFloat(),
            paint = paint
        )

        rawFull.recycle()
        rawFg.recycle()
        return out
    }

    /**
     * Exact frosted white/silver transparent crystal bubble look (matching the couple photo screenshot)
     * offered as an optional style in Settings!
     */
    private fun renderCrystalFrostedIcon(
        drawable: Drawable?,
        shape: Int,
        droplets: Boolean,
        prismPercent: Int,
        transPercent: Int,
        seed: Int
    ): Bitmap {
        val out = Bitmap.createBitmap(RENDER_SIZE, RENDER_SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val pad = RENDER_SIZE * 0.06f
        val rect = RectF(pad, pad, RENDER_SIZE - pad, RENDER_SIZE - pad)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val clipPath = GlassDrawUtils.buildSquirclePath(rect, shape)
        val save = c.save()
        c.clipPath(clipPath)

        // Frosted transparent glass body
        val bgAlpha = (32 + (transPercent / 100f) * 58f).toInt().coerceIn(28, 100)
        paint.shader = RadialGradient(
            rect.centerX() - rect.width() * 0.18f,
            rect.centerY() - rect.height() * 0.2f,
            rect.width() * 0.85f,
            intArrayOf(Color.argb(bgAlpha + 35, 255, 255, 255), Color.argb(bgAlpha, 220, 232, 245), Color.argb(bgAlpha + 22, 180, 200, 225)),
            null, Shader.TileMode.CLAMP
        )
        c.drawRect(rect, paint)
        paint.shader = null

        // Convert icon foreground into crisp frosted white glyph
        val raw = drawableToBitmap(drawable, 160, extractForegroundOnly = true)
        val inset = rect.width() * 0.19f
        val artRect = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val cm = ColorMatrix(
            floatArrayOf(
                0f, 0f, 0f, 0f, 255f,
                0f, 0f, 0f, 0f, 255f,
                0f, 0f, 0f, 0f, 255f,
                0.29f, 0.59f, 0.12f, 0.85f, 0f
            )
        )
        monoPaint.colorFilter = ColorMatrixColorFilter(cm)
        monoPaint.alpha = 230
        c.drawBitmap(raw, null, artRect, monoPaint)
        raw.recycle()

        if (droplets) {
            GlassDrawUtils.drawWaterDroplets(c, rect, seed, 5, paint)
        }
        c.restoreToCount(save)

        GlassDrawUtils.drawPrismaticRim(
            c, rect, clipPath,
            strokeWidth = RENDER_SIZE * 0.032f,
            intensity = (prismPercent / 100f).coerceAtLeast(0.45f),
            phaseAngleDeg = (abs(seed) % 360).toFloat(),
            paint = paint
        )
        return out
    }

    /** Draw live ticking clock hands on top of Clock icons when enabled in Settings. */
    fun drawLiveClockHandsOverlay(canvas: Canvas, rect: RectF, paint: Paint) {
        val cal = java.util.Calendar.getInstance()
        val hr = cal.get(java.util.Calendar.HOUR)
        val min = cal.get(java.util.Calendar.MINUTE)
        val sec = cal.get(java.util.Calendar.SECOND)
        val cx = rect.centerX()
        val cy = rect.centerY()
        val r = minOf(rect.width(), rect.height()) * 0.25f

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.shader = null

        // Hour hand
        val hrAngle = Math.toRadians(((hr + min / 60f) * 30f - 90f).toDouble())
        paint.color = Color.argb(235, 25, 32, 46)
        paint.strokeWidth = r * 0.20f
        canvas.drawLine(cx, cy, cx + (kotlin.math.cos(hrAngle) * r * 0.62f).toFloat(), cy + (kotlin.math.sin(hrAngle) * r * 0.62f).toFloat(), paint)

        // Minute hand
        val minAngle = Math.toRadians(((min + sec / 60f) * 6f - 90f).toDouble())
        paint.strokeWidth = r * 0.14f
        canvas.drawLine(cx, cy, cx + (kotlin.math.cos(minAngle) * r * 0.88f).toFloat(), cy + (kotlin.math.sin(minAngle) * r * 0.88f).toFloat(), paint)

        // Red live second hand
        val secAngle = Math.toRadians((sec * 6f - 90f).toDouble())
        paint.color = Color.rgb(239, 68, 68)
        paint.strokeWidth = r * 0.08f
        canvas.drawLine(cx, cy, cx + (kotlin.math.cos(secAngle) * r * 0.96f).toFloat(), cy + (kotlin.math.sin(secAngle) * r * 0.96f).toFloat(), paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(239, 68, 68)
        canvas.drawCircle(cx, cy, r * 0.13f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, r * 0.05f, paint)
    }
}
