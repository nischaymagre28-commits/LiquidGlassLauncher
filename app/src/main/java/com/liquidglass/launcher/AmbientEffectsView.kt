package com.liquidglass.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated depth-layered atmospheric effects over ANY wallpaper (even personal couple photos!):
 * - Floating iridescent water bubbles with specular glare
 * - Gently drifting cherry blossom / sakura petals
 * - Shimmering rainbow prism dust
 * - Warm glowing fireflies
 */
class AmbientEffectsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Particle(
        var x: Float, var y: Float,
        var size: Float, var speedY: Float, var speedX: Float,
        var phase: Float, var alpha: Float, var kind: Int, var hue: Int
    )

    private val particles = mutableListOf<Particle>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val petalPath = Path()
    private var running = false
    private var lastTimeNs = 0L
    private var elapsed = 0f

    var tiltX: Float = 0f
    var tiltY: Float = 0f

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.nanoTime()
            val dt = if (lastTimeNs == 0L) 0.016f else ((now - lastTimeNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastTimeNs = now
            elapsed += dt
            update(dt)
            invalidate()
            postOnAnimation(this)
        }
    }

    private fun seedParticles(w: Int, h: Int) {
        particles.clear()
        val prefs = LiquidGlassApp.instance.prefs
        val mode = prefs.ambientEffect
        if (mode == LauncherPrefs.AMBIENT_NONE || w <= 0 || h <= 0) return

        val count = when (prefs.perfQuality) {
            LauncherPrefs.PERF_ULTRA -> 24
            LauncherPrefs.PERF_BALANCED -> 16
            else -> 10
        }
        val rng = Random(42)
        val palette = intArrayOf(
            Color.rgb(125, 211, 252),
            Color.rgb(249, 168, 212),
            Color.rgb(196, 181, 253),
            Color.rgb(253, 230, 138),
            Color.rgb(167, 243, 208),
        )
        for (i in 0 until count) {
            val kind = when (mode) {
                LauncherPrefs.AMBIENT_WATER_BUBBLES -> 0
                LauncherPrefs.AMBIENT_SAKURA_PETALS -> 1
                LauncherPrefs.AMBIENT_PRISM_DUST -> 2
                LauncherPrefs.AMBIENT_FIREFLIES -> 3
                else -> if (i % 2 == 0) 0 else 1 // Sakura + Bubbles combined!
            }
            particles.add(
                Particle(
                    x = rng.nextFloat() * w,
                    y = rng.nextFloat() * h,
                    size = when (kind) {
                        0 -> 14f + rng.nextFloat() * 28f
                        1 -> 12f + rng.nextFloat() * 14f
                        2 -> 3f + rng.nextFloat() * 5.5f
                        else -> 8f + rng.nextFloat() * 12f
                    },
                    speedY = when (kind) {
                        0 -> -(16f + rng.nextFloat() * 24f) // bubbles float upward
                        1 -> 22f + rng.nextFloat() * 28f    // petals drift downward
                        2 -> -(8f + rng.nextFloat() * 14f)
                        else -> -(10f + rng.nextFloat() * 14f)
                    },
                    speedX = (rng.nextFloat() - 0.5f) * 20f,
                    phase = rng.nextFloat() * 6.28f,
                    alpha = 0.28f + rng.nextFloat() * 0.42f,
                    kind = kind,
                    hue = palette[rng.nextInt(palette.size)]
                )
            )
        }
    }

    fun start() {
        val prefs = LiquidGlassApp.instance.prefs
        if (!prefs.liveAnimations || prefs.ambientEffect == LauncherPrefs.AMBIENT_NONE) {
            stop()
            invalidate()
            return
        }
        if (width > 0 && height > 0 && particles.isEmpty()) seedParticles(width, height)
        if (!running) {
            running = true
            lastTimeNs = 0L
            postOnAnimation(frameRunnable)
        }
    }

    fun refreshMode() {
        if (width > 0 && height > 0) seedParticles(width, height)
        start()
    }

    fun stop() {
        running = false
        removeCallbacks(frameRunnable)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        seedParticles(w, h)
    }

    private fun update(dt: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        for (p in particles) {
            p.y += p.speedY * dt
            p.x += (p.speedX + sin((elapsed * 1.1f + p.phase).toDouble()).toFloat() * 16f) * dt
            if (p.speedY < 0f && p.y < -p.size * 2) {
                p.y = h + p.size * 1.8f
                p.x = (p.x + w * 0.37f) % w
            } else if (p.speedY > 0f && p.y > h + p.size * 2) {
                p.y = -p.size * 1.8f
                p.x = (p.x + w * 0.41f) % w
            }
            if (p.x < -p.size * 2) p.x = w + p.size
            if (p.x > w + p.size * 2) p.x = -p.size
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val prefs = LiquidGlassApp.instance.prefs
        if (!prefs.liveAnimations || prefs.ambientEffect == LauncherPrefs.AMBIENT_NONE) return
        for (p in particles) {
            val depthFactor = (p.size / 30f).coerceIn(0.4f, 1.5f)
            val px = p.x + tiltX * 26f * depthFactor
            val py = p.y + tiltY * 18f * depthFactor
            val pulse = 0.72f + 0.28f * sin((elapsed * 2.2f + p.phase).toDouble()).toFloat()
            when (p.kind) {
                0 -> drawGlassBubble(canvas, px, py, p.size, p.alpha * pulse)
                1 -> drawSakuraPetal(canvas, px, py, p.size, p.phase + elapsed * 0.9f, p.alpha)
                2 -> drawPrismDust(canvas, px, py, p.size, p.hue, p.alpha * pulse)
                3 -> drawFirefly(canvas, px, py, p.size, p.alpha * pulse)
            }
        }
    }

    private fun drawGlassBubble(canvas: Canvas, x: Float, y: Float, r: Float, a: Float) {
        val ia = (a * 255f).toInt().coerceIn(0, 180)
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            x - r * 0.3f, y - r * 0.3f, r * 1.05f,
            intArrayOf(
                Color.argb((ia * 0.65f).toInt(), 255, 255, 255),
                Color.argb((ia * 0.14f).toInt(), 180, 235, 255),
                Color.argb((ia * 0.45f).toInt(), 245, 190, 255),
            ),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, r, paint)
        paint.shader = null
        // Delicate iridescent rim
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.6f
        paint.color = Color.argb((ia * 0.75f).toInt(), 255, 255, 255)
        canvas.drawCircle(x, y, r, paint)
        // Specular glint
        paint.style = Paint.Style.FILL
        paint.color = Color.argb((ia * 1.25f).coerceAtMost(220f).toInt(), 255, 255, 255)
        canvas.drawCircle(x - r * 0.34f, y - r * 0.34f, r * 0.18f, paint)
    }

    private fun drawSakuraPetal(canvas: Canvas, x: Float, y: Float, s: Float, rot: Float, a: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(Math.toDegrees(rot.toDouble()).toFloat())
        val squish = (0.55f + 0.45f * absCos(rot * 1.3f))
        canvas.scale(1f, squish)
        petalPath.reset()
        petalPath.moveTo(0f, -s)
        petalPath.cubicTo(s * 0.9f, -s * 0.5f, s * 0.85f, s * 0.65f, 0f, s * 0.85f)
        petalPath.cubicTo(-s * 0.85f, s * 0.65f, -s * 0.9f, -s * 0.5f, 0f, -s)
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.argb((a * 215f).toInt(), 255, 232, 240)
        canvas.drawPath(petalPath, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = Color.argb((a * 160f).toInt(), 255, 195, 215)
        canvas.drawPath(petalPath, paint)
        canvas.restore()
    }

    private fun absCos(v: Float): Float = kotlin.math.abs(cos(v.toDouble()).toFloat())

    private fun drawPrismDust(canvas: Canvas, x: Float, y: Float, r: Float, color: Int, a: Float) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.argb((a * 220f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
        canvas.drawCircle(x, y, r, paint)
        paint.color = Color.argb((a * 240f).toInt(), 255, 255, 255)
        canvas.drawCircle(x, y, r * 0.45f, paint)
    }

    private fun drawFirefly(canvas: Canvas, x: Float, y: Float, r: Float, a: Float) {
        val ia = (a * 210f).toInt().coerceIn(0, 220)
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            x, y, r * 1.4f,
            intArrayOf(Color.argb(ia, 255, 250, 205), Color.argb((ia * 0.45f).toInt(), 253, 224, 71), Color.TRANSPARENT),
            floatArrayOf(0f, 0.4f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, r * 1.4f, paint)
        paint.shader = null
    }
}
