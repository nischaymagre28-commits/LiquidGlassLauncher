package com.liquidglass.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import androidx.annotation.RequiresApi

/**
 * Renders the multi-layer depth wallpaper with:
 * - Gyroscope / swipe parallax shift
 * - Smooth cross-fade to pre-blurred frosted wallpaper (Widgets page & overlays)
 * - Real-time AGSL RuntimeShader water-wave refraction ripple on Android 13+ (Pixel 10a & Realme C83!)
 * - Optional soft depth vignette & dim overlay for crisp legibility on any photo
 */
class DepthWallpaperView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fxPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    var parallaxX: Float = 0f
    var parallaxY: Float = 0f
    var pageParallaxOffset: Float = 0f
    var blurBlend: Float = 0f // 0 = crisp home wallpaper, 1 = frosted Widgets page

    // Active AGSL ripple state (API 33+)
    private var rippleX = 0f
    private var rippleY = 0f
    private var rippleTime = -1f
    private var rippleStrength = 0f

    private var agslShaderObj: Any? = null

    private val rippleTicker = object : Runnable {
        override fun run() {
            if (rippleTime >= 0f) {
                rippleTime += 0.016f
                if (rippleTime > 1.35f) {
                    rippleTime = -1f
                    if (Build.VERSION.SDK_INT >= 33) clearAgslEffect()
                } else {
                    if (Build.VERSION.SDK_INT >= 33) applyAgslRipple()
                    postOnAnimation(this)
                }
            }
        }
    }

    init {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                agslShaderObj = createAgslShader()
            } catch (_: Throwable) {
                agslShaderObj = null
            }
        }
    }

    @RequiresApi(33)
    private fun createAgslShader(): RuntimeShader {
        val code = """
            uniform shader content;
            uniform float2 resolution;
            uniform float2 origin;
            uniform float time;
            uniform float strength;
            half4 main(float2 fragCoord) {
                float2 delta = fragCoord - origin;
                float dist = length(delta);
                float radius = time * max(resolution.x, resolution.y) * 0.62;
                float waveWidth = 95.0;
                float diff = dist - radius;
                float env = exp(-(diff * diff) / (waveWidth * waveWidth)) * (1.0 - smoothstep(0.0, 1.35, time));
                float wave = sin(diff * 0.115) * env * 18.0 * strength;
                float2 dir = dist > 0.001 ? delta / dist : float2(0.0, 0.0);
                float2 uv = clamp(fragCoord + dir * wave, float2(0.0), resolution - 1.0);
                // Chromatic RGB prism dispersion on wave crest!
                float ca = abs(wave) * 0.28;
                half r = content.eval(clamp(uv + dir * ca, float2(0.0), resolution - 1.0)).r;
                half g = content.eval(uv).g;
                half b = content.eval(clamp(uv - dir * ca, float2(0.0), resolution - 1.0)).b;
                float spec = max(0.0, cos(diff * 0.115)) * env * 0.14 * strength;
                return half4(clamp(r + spec, 0.0, 1.0), clamp(g + spec, 0.0, 1.0), clamp(b + spec * 1.15, 0.0, 1.0), 1.0);
            }
        """.trimIndent()
        return RuntimeShader(code)
    }

    fun triggerWaveRipple(x: Float, y: Float, strength: Float) {
        val prefs = LiquidGlassApp.instance.prefs
        if (Build.VERSION.SDK_INT < 33 || !prefs.agslShaderEnabled || prefs.perfQuality == LauncherPrefs.PERF_BATTERY) return
        if (agslShaderObj == null) return
        rippleX = x
        rippleY = y
        rippleTime = 0f
        rippleStrength = strength
        removeCallbacks(rippleTicker)
        postOnAnimation(rippleTicker)
    }

    @RequiresApi(33)
    private fun applyAgslRipple() {
        val shader = agslShaderObj as? RuntimeShader ?: return
        if (width <= 0 || height <= 0) return
        try {
            shader.setFloatUniform("resolution", width.toFloat(), height.toFloat())
            shader.setFloatUniform("origin", rippleX, rippleY)
            shader.setFloatUniform("time", rippleTime)
            shader.setFloatUniform("strength", rippleStrength)
            setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
        } catch (_: Throwable) {
            clearAgslEffect()
        }
    }

    @RequiresApi(33)
    private fun clearAgslEffect() {
        try { setRenderEffect(null) } catch (_: Throwable) {}
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val prefs = LiquidGlassApp.instance.prefs
        val baseBmp = if (prefs.wallpaperBlur > 20) {
            WallpaperManagerHelper.softBlurWallpaper ?: WallpaperManagerHelper.wallpaperBitmap
        } else {
            WallpaperManagerHelper.wallpaperBitmap
        }
        val blurBmp = WallpaperManagerHelper.blurredWallpaper ?: baseBmp

        val totalPx = parallaxX + pageParallaxOffset
        val totalPy = parallaxY

        if (baseBmp != null) {
            val cover = WallpaperManagerHelper.computeCoverRect(baseBmp.width, baseBmp.height, w, h, totalPx, totalPy, 1.09f)
            paint.alpha = 255
            canvas.drawBitmap(baseBmp, null, cover, paint)
        } else {
            canvas.drawColor(0xFF0F172A.toInt())
        }

        // Cross-fade into frosted glass blur for Widgets page / Search overlay
        val targetBlur = maxOf(blurBlend, prefs.wallpaperBlur / 160f).coerceIn(0f, 1f)
        if (targetBlur > 0.01f && blurBmp != null) {
            val bCover = WallpaperManagerHelper.computeCoverRect(blurBmp.width, blurBmp.height, w, h, totalPx * 0.5f, totalPy * 0.5f, 1.09f)
            blurPaint.alpha = (targetBlur * 255f).toInt()
            canvas.drawBitmap(blurBmp, null, bCover, blurPaint)
            // Soft glass veil
            fxPaint.shader = null
            fxPaint.color = Color.argb((targetBlur * 38f).toInt(), 255, 255, 255)
            canvas.drawRect(0f, 0f, w, h, fxPaint)
        }

        // Adjustable dim overlay
        val dim = prefs.wallpaperDim
        if (dim > 0) {
            fxPaint.shader = null
            fxPaint.color = Color.argb((dim * 2.55f).toInt(), 4, 8, 18)
            canvas.drawRect(0f, 0f, w, h, fxPaint)
        }

        // Subtle atmospheric depth vignette around outer screen edges
        fxPaint.shader = RadialGradient(
            w * 0.5f, h * 0.44f, maxOf(w, h) * 0.72f,
            intArrayOf(Color.TRANSPARENT, Color.argb(46, 0, 8, 22)),
            floatArrayOf(0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, fxPaint)
        fxPaint.shader = null
    }
}
