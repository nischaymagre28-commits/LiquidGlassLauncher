package com.liquidglass.launcher

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shared hyper-realistic Liquid Glass drawing primitives:
 * superellipse squircle paths, prismatic chromatic aberration rims,
 * specular glare crescents, realistic water droplets, and adaptive shadows.
 */
object GlassDrawUtils {

    /** Build an iOS-smooth superellipse squircle path inside [rect]. */
    fun buildSquirclePath(rect: RectF, shape: Int = LauncherPrefs.ICON_SHAPE_SQUIRCLE, exponent: Float = 4.6f): Path {
        val path = Path()
        if (shape == LauncherPrefs.ICON_SHAPE_CIRCLE) {
            val r = minOf(rect.width(), rect.height()) * 0.5f
            path.addCircle(rect.centerX(), rect.centerY(), r, Path.Direction.CW)
            return path
        }
        if (shape == LauncherPrefs.ICON_SHAPE_ROUNDED) {
            val r = minOf(rect.width(), rect.height()) * 0.24f
            path.addRoundRect(rect, r, r, Path.Direction.CW)
            return path
        }
        val cx = rect.centerX()
        val cy = rect.centerY()
        val rx = rect.width() * 0.5f
        val ry = rect.height() * 0.5f
        val steps = 64
        for (i in 0..steps) {
            val theta = (i.toFloat() / steps) * (Math.PI * 2.0)
            val ct = cos(theta).toFloat()
            val st = sin(theta).toFloat()
            val px = cx + rx * kotlin.math.sign(ct) * abs(ct).pow(2f / exponent)
            val py = cy + ry * kotlin.math.sign(st) * abs(st).pow(2f / exponent)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        return path
    }

    /** Draw rainbow chromatic dispersion rim along a closed glass path or rounded rect. */
    fun drawPrismaticRim(
        canvas: Canvas,
        rect: RectF,
        path: Path,
        strokeWidth: Float,
        intensity: Float,
        phaseAngleDeg: Float = 0f,
        paint: Paint
    ) {
        if (intensity <= 0.02f) return
        val alpha = (255f * intensity.coerceIn(0f, 1f)).toInt()
        val cx = rect.centerX()
        val cy = rect.centerY()

        // Outer subtle rainbow glass refraction halo
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = strokeWidth * 1.45f
        val sweep = SweepGradient(
            cx, cy,
            intArrayOf(
                Color.argb((alpha * 0.85f).toInt(), 110, 231, 255), // cyan
                Color.argb((alpha * 0.55f).toInt(), 255, 255, 255), // pure white highlight
                Color.argb((alpha * 0.80f).toInt(), 255, 196, 120), // warm gold prism
                Color.argb((alpha * 0.85f).toInt(), 255, 118, 178), // rose magenta
                Color.argb((alpha * 0.78f).toInt(), 155, 130, 255), // violet
                Color.argb((alpha * 0.75f).toInt(), 110, 240, 195), // mint aqua
                Color.argb((alpha * 0.85f).toInt(), 110, 231, 255), // wrap cyan
            ),
            null
        )
        val matrix = android.graphics.Matrix()
        matrix.postRotate(phaseAngleDeg - 35f, cx, cy)
        sweep.setLocalMatrix(matrix)
        paint.shader = sweep
        canvas.drawPath(path, paint)

        // Crisp bright inner white specular bevel edge
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb((alpha * 0.95f).toInt(), 255, 255, 255),
                Color.argb((alpha * 0.25f).toInt(), 255, 255, 255),
                Color.argb((alpha * 0.15f).toInt(), 200, 235, 255),
                Color.argb((alpha * 0.85f).toInt(), 255, 255, 255),
            ),
            floatArrayOf(0f, 0.34f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        paint.strokeWidth = strokeWidth * 0.55f
        canvas.drawPath(path, paint)
        paint.shader = null
    }

    /** Draw realistic tiny crystal water droplets inside [rect] seeded deterministically per app. */
    fun drawWaterDroplets(canvas: Canvas, rect: RectF, seed: Int, count: Int, paint: Paint) {
        val rng = Random(seed)
        val w = rect.width()
        val h = rect.height()
        paint.style = Paint.Style.FILL
        paint.shader = null
        for (i in 0 until count) {
            val r = w * (0.018f + rng.nextFloat() * 0.036f)
            // Keep droplets mostly around the outer crystal rim so icon glyph stays clean
            val angle = rng.nextFloat() * (Math.PI * 2.0)
            val dist = 0.28f + rng.nextFloat() * 0.16f
            val dx = rect.centerX() + (cos(angle) * w * dist).toFloat()
            val dy = rect.centerY() + (sin(angle) * h * dist).toFloat()
            // Soft bottom shadow under droplet
            paint.color = Color.argb(46, 0, 10, 25)
            canvas.drawCircle(dx + r * 0.22f, dy + r * 0.32f, r * 1.05f, paint)
            // Translucent glass bead
            paint.shader = RadialGradient(
                dx - r * 0.3f, dy - r * 0.32f, r * 1.15f,
                intArrayOf(
                    Color.argb(220, 255, 255, 255),
                    Color.argb(95, 215, 240, 255),
                    Color.argb(145, 255, 255, 255),
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(dx, dy, r, paint)
            paint.shader = null
            // Tiny crisp specular dot
            paint.color = Color.argb(235, 255, 255, 255)
            canvas.drawCircle(dx - r * 0.32f, dy - r * 0.32f, r * 0.28f, paint)
            // Subtle bottom caustic arc
            paint.color = Color.argb(150, 190, 245, 255)
            canvas.drawCircle(dx + r * 0.26f, dy + r * 0.32f, r * 0.18f, paint)
        }
    }

    /** Draw a diagonal glossy liquid-glass shine highlight across a shape. */
    fun drawDiagonalShine(canvas: Canvas, rect: RectF, progress: Float, intensity: Float, paint: Paint) {
        val w = rect.width()
        val startX = rect.left - w * 0.9f + progress * w * 2.8f
        val endX = startX + w * 0.55f
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            startX, rect.top, endX, rect.bottom,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb((115 * intensity).toInt(), 255, 255, 255),
                Color.argb((170 * intensity).toInt(), 255, 255, 255),
                Color.argb((90 * intensity).toInt(), 180, 240, 255),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.32f, 0.50f, 0.66f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect, paint)
        paint.shader = null
    }
}
