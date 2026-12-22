package com.liquidglass.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Full-screen non-blocking water drop & liquid ripple touch engine!
 * Touching ANYWHERE on the home screen spawns:
 * - Expanding concentric liquid water rings with bright specular crescents
 * - Rainbow prism caustic refraction fringe
 * - Scattering crystal water droplets with gravity + fade physics
 * - Silky continuous water wake trail while dragging/swiping
 */
class WaterDropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Ripple(
        var x: Float, var y: Float,
        var age: Float, var maxAge: Float,
        var maxRadius: Float, var strength: Float, var isTrail: Boolean
    )

    private class Droplet(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        var r: Float, var age: Float, var maxAge: Float
    )

    private val ripples = mutableListOf<Ripple>()
    private val droplets = mutableListOf<Droplet>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rng = Random(System.currentTimeMillis())

    private var lastTrailX = -999f
    private var lastTrailY = -999f
    private var lastFrameNs = 0L
    private var animating = false

    private val ticker = object : Runnable {
        override fun run() {
            val now = System.nanoTime()
            val dt = if (lastFrameNs == 0L) 0.016f else ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastFrameNs = now
            step(dt)
            invalidate()
            if (ripples.isNotEmpty() || droplets.isNotEmpty()) {
                postOnAnimation(this)
            } else {
                animating = false
                lastFrameNs = 0L
            }
        }
    }

    var onWaterTap: ((Float, Float, Float) -> Unit)? = null

    fun observeTouchEvent(ev: MotionEvent) {
        val prefs = LiquidGlassApp.instance.prefs
        if (!prefs.waterDropEnabled) return
        val intensity = prefs.waterDropIntensity / 100f
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = ev.actionIndex
                val x = ev.getX(idx)
                val y = ev.getY(idx)
                spawnSplash(x, y, intensity, isTrail = false)
                onWaterTap?.invoke(x, y, intensity)
                if (prefs.waterDropHaptics) tickHaptic()
                lastTrailX = x
                lastTrailY = y
            }
            MotionEvent.ACTION_MOVE -> {
                if (prefs.waterDropTrail) {
                    val x = ev.x
                    val y = ev.y
                    if (hypot(x - lastTrailX, y - lastTrailY) > 36f) {
                        spawnSplash(x, y, intensity * 0.58f, isTrail = true)
                        lastTrailX = x
                        lastTrailY = y
                    }
                }
            }
        }
    }

    private fun spawnSplash(x: Float, y: Float, strength: Float, isTrail: Boolean) {
        val prefs = LiquidGlassApp.instance.prefs
        val density = resources.displayMetrics.density
        val baseR = (if (isTrail) 52f else 118f) * density * (0.65f + strength * 0.55f)

        // Trim pool cleanly for zero lag on 144Hz Realme C83
        while (ripples.size > 16) ripples.removeAt(0)
        ripples.add(Ripple(x, y, 0f, if (isTrail) 0.52f else 0.92f, baseR, strength, isTrail))
        if (!isTrail) {
            // Secondary harmonic echo ripple
            ripples.add(Ripple(x, y, -0.10f, 0.95f, baseR * 0.72f, strength * 0.72f, false))
        }

        val count = if (isTrail) {
            if (prefs.waterDropCount > 0) 2 else 0
        } else {
            prefs.waterDropCount.coerceAtMost(if (prefs.perfQuality == LauncherPrefs.PERF_BATTERY) 5 else 18)
        }
        val style = prefs.waterDropStyle
        if (style != LauncherPrefs.WATER_STYLE_SOFT_MIST) {
            while (droplets.size > 60) droplets.removeAt(0)
            for (i in 0 until count) {
                val angle = rng.nextDouble() * Math.PI * 2.0
                val spd = (if (isTrail) 45f else 110f + rng.nextFloat() * 190f) * density * (0.55f + strength * 0.5f)
                droplets.add(
                    Droplet(
                        x = x + (cos(angle) * 6f * density).toFloat(),
                        y = y + (sin(angle) * 6f * density).toFloat(),
                        vx = (cos(angle) * spd).toFloat(),
                        vy = (sin(angle) * spd - (if (isTrail) 0f else 55f * density)).toFloat(),
                        r = (2.8f + rng.nextFloat() * (if (isTrail) 2.6f else 5.2f)) * density,
                        age = 0f,
                        maxAge = (if (isTrail) 0.36f else 0.62f) + rng.nextFloat() * 0.28f
                    )
                )
            }
        }

        if (!animating) {
            animating = true
            lastFrameNs = 0L
            postOnAnimation(ticker)
        }
    }

    private fun step(dt: Float) {
        val density = resources.displayMetrics.density
        val rIt = ripples.iterator()
        while (rIt.hasNext()) {
            val r = rIt.next()
            r.age += dt
            if (r.age >= r.maxAge) rIt.remove()
        }
        val dIt = droplets.iterator()
        while (dIt.hasNext()) {
            val d = dIt.next()
            d.age += dt
            if (d.age >= d.maxAge) {
                dIt.remove()
            } else {
                d.x += d.vx * dt
                d.y += d.vy * dt
                d.vx *= 0.94f
                d.vy = d.vy * 0.94f + 260f * density * dt // gentle water droplet gravity
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val style = LiquidGlassApp.instance.prefs.waterDropStyle
        val density = resources.displayMetrics.density

        for (rp in ripples) {
            if (rp.age < 0f) continue
            val t = (rp.age / rp.maxAge).coerceIn(0f, 1f)
            // Smooth fast-out cubic easing mimicking real surface tension wave
            val eased = 1f - (1f - t) * (1f - t) * (1f - t)
            val rad = rp.maxRadius * eased
            val fade = (1f - t) * (1f - t * 0.45f) * rp.strength

            when (style) {
                LauncherPrefs.WATER_STYLE_SOFT_MIST -> {
                    paint.style = Paint.Style.FILL
                    paint.shader = RadialGradient(
                        rp.x, rp.y, rad.coerceAtLeast(1f),
                        intArrayOf(
                            Color.argb((fade * 40f).toInt(), 255, 255, 255),
                            Color.argb((fade * 95f).toInt(), 185, 232, 255),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.72f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(rp.x, rp.y, rad, paint)
                    paint.shader = null
                }
                LauncherPrefs.WATER_STYLE_PRISM_RING -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = (6.5f - t * 4.5f) * density * (if (rp.isTrail) 0.65f else 1f)
                    val a = (fade * 215f).toInt().coerceIn(0, 230)
                    paint.shader = SweepGradient(
                        rp.x, rp.y,
                        intArrayOf(
                            Color.argb(a, 103, 232, 249),
                            Color.argb(a, 244, 114, 182),
                            Color.argb(a, 253, 224, 71),
                            Color.argb(a, 167, 139, 250),
                            Color.argb(a, 103, 232, 249),
                        ),
                        null
                    )
                    canvas.drawCircle(rp.x, rp.y, rad, paint)
                    paint.shader = null
                }
                else -> {
                    // Realistic Water Drop / Crystal Splash!
                    // 1. Subtle refractive inner water swell glow
                    if (!rp.isTrail && t < 0.7f) {
                        paint.style = Paint.Style.FILL
                        paint.shader = RadialGradient(
                            rp.x, rp.y, rad.coerceAtLeast(1f),
                            intArrayOf(
                                Color.TRANSPARENT,
                                Color.argb((fade * 36f).toInt(), 220, 245, 255),
                                Color.argb((fade * 78f).toInt(), 255, 255, 255),
                                Color.TRANSPARENT,
                            ),
                            floatArrayOf(0f, 0.74f, 0.90f, 1f),
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawCircle(rp.x, rp.y, rad, paint)
                        paint.shader = null
                    }
                    // 2. Chromatic outer edge shadow ring (gives 3D raised water lip illusion!)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = (4.2f - t * 2.8f).coerceAtLeast(1f) * density
                    paint.color = Color.argb((fade * 125f).toInt(), 120, 215, 255)
                    canvas.drawCircle(rp.x, rp.y + 1.4f * density, rad + 1.5f * density, paint)

                    // 3. Crisp bright white specular water ring crest
                    paint.strokeWidth = (3.1f - t * 2.0f).coerceAtLeast(0.8f) * density
                    paint.color = Color.argb((fade * 225f).toInt(), 255, 255, 255)
                    canvas.drawCircle(rp.x, rp.y, rad, paint)

                    // 4. Tiny rose/cyan chromatic dispersion crest on opposite lip
                    if (style == LauncherPrefs.WATER_STYLE_CRYSTAL_SPLASH && !rp.isTrail) {
                        paint.strokeWidth = 1.6f * density
                        paint.color = Color.argb((fade * 135f).toInt(), 255, 165, 215)
                        canvas.drawCircle(rp.x, rp.y - 1.5f * density, rad * 0.94f, paint)
                    }
                }
            }
        }

        // Draw realistic scattering 3D water droplets with tiny specular catch-lights
        paint.style = Paint.Style.FILL
        for (d in droplets) {
            val t = (d.age / d.maxAge).coerceIn(0f, 1f)
            val a = (1f - t * t)
            val ia = (a * 235f).toInt().coerceIn(0, 240)
            val cr = d.r * (1f - t * 0.35f)
            if (cr <= 0.5f) continue
            // Tiny soft cast shadow
            paint.shader = null
            paint.color = Color.argb((ia * 0.25f).toInt(), 0, 15, 35)
            canvas.drawCircle(d.x + cr * 0.25f, d.y + cr * 0.35f, cr * 1.05f, paint)
            // Crystal droplet body
            paint.shader = RadialGradient(
                d.x - cr * 0.3f, d.y - cr * 0.3f, cr * 1.15f,
                intArrayOf(
                    Color.argb(ia, 255, 255, 255),
                    Color.argb((ia * 0.45f).toInt(), 185, 232, 255),
                    Color.argb((ia * 0.78f).toInt(), 255, 255, 255),
                ),
                floatArrayOf(0f, 0.6f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(d.x, d.y, cr, paint)
            paint.shader = null
            // Sharp specular highlight dot
            paint.color = Color.argb(ia, 255, 255, 255)
            canvas.drawCircle(d.x - cr * 0.32f, d.y - cr * 0.32f, cr * 0.30f, paint)
        }
    }

    private fun tickHaptic() {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (v?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= 29) {
                    v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                } else if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createOneShot(10, 60))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(10)
                }
            }
        } catch (_: Exception) {}
    }
}
