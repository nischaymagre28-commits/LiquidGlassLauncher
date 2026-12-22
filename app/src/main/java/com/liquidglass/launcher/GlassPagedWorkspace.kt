package com.liquidglass.launcher

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Scroller
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Ultra-smooth custom horizontal paged workspace (NO App Drawer!) supporting:
 * - Index 0 (optional): Minus-One Widgets page
 * - Hero Depth Clock page
 * - Pages 1..N: All installed apps directly on Home Screen
 * - 6 animated 3D page transitions: Liquid Depth, 3D Cube Glass, Crystal Stack,
 *   Carousel Wave, Accordion Fold, Smooth Slide
 * - Swipe-down anywhere to expand notification shade
 */
class GlassPagedWorkspace @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    private val scroller = Scroller(context, DecelerateInterpolator(1.8f))
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var isDragging = false
    private var verticalTriggered = false

    var currentPage: Int = 0
        private set

    var onPageProgress: ((Float) -> Unit)? = null
    var onPageSelected: ((Int) -> Unit)? = null
    var onSwipeDownShade: (() -> Unit)? = null

    init {
        clipChildren = false
        clipToPadding = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(cw, ch)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.layout(i * w, 0, (i + 1) * w, h)
        }
        if (childCount > 0) {
            currentPage = currentPage.coerceIn(0, childCount - 1)
            scrollTo(currentPage * w, 0)
            applyTransitions()
        }
    }

    fun snapToPage(page: Int, smooth: Boolean = true) {
        if (childCount == 0) return
        val target = page.coerceIn(0, childCount - 1)
        currentPage = target
        val targetX = target * width
        if (!smooth || width <= 0) {
            scroller.abortAnimation()
            scrollTo(targetX, 0)
            applyTransitions()
            onPageProgress?.invoke(target.toFloat())
            onPageSelected?.invoke(target)
            return
        }
        val dx = targetX - scrollX
        val speedFactor = LiquidGlassApp.instance.prefs.transitionSpeed / 100f
        val duration = (460 - speedFactor * 200f).toInt().coerceIn(220, 480)
        scroller.startScroll(scrollX, 0, dx, 0, duration)
        onPageSelected?.invoke(target)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, scroller.currY)
            applyTransitions()
            if (width > 0) {
                onPageProgress?.invoke(scrollX.toFloat() / width.toFloat())
            }
            postInvalidateOnAnimation()
        } else {
            applyTransitions()
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (childCount <= 1) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scroller.isFinished) scroller.abortAnimation()
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                isDragging = false
                verticalTriggered = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
                velocityTracker?.addMovement(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val dx = abs(ev.x - downX)
                val dy = ev.y - downY
                if (dx > touchSlop && dx > abs(dy) * 1.15f) {
                    isDragging = true
                    lastX = ev.x
                    return true
                }
                if (!verticalTriggered && dy > touchSlop * 4.2f && dy > dx * 1.9f && currentPage > 0) {
                    // Swipe down on home/apps page -> expand Android notification shade!
                    verticalTriggered = true
                    onSwipeDownShade?.invoke()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (childCount <= 1) return false
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain()
        velocityTracker?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = ev.x
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = lastX - ev.x
                lastX = ev.x
                val maxScroll = (childCount - 1) * width
                val next = scrollX + dx.roundToInt()
                // Soft rubber-band overscroll on edge pages
                val clamped = when {
                    next < 0 -> (next * 0.25f).toInt().coerceAtLeast(-width / 6)
                    next > maxScroll -> maxScroll + ((next - maxScroll) * 0.25f).toInt().coerceAtMost(width / 6)
                    else -> next
                }
                scrollTo(clamped, 0)
                applyTransitions()
                if (width > 0) onPageProgress?.invoke(scrollX.toFloat() / width.toFloat())
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                val pageFloat = if (width > 0) scrollX.toFloat() / width else 0f
                val target = when {
                    vx < -480f -> (currentPage + 1)
                    vx > 480f -> (currentPage - 1)
                    else -> pageFloat.roundToInt()
                }.coerceIn(0, childCount - 1)
                snapToPage(target, smooth = true)
                isDragging = false
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
        return true
    }

    /** Apply selected 3D liquid-glass page transition transform to every page view! */
    fun applyTransitions() {
        val w = width.toFloat()
        if (w <= 0f || childCount == 0) return
        val style = LiquidGlassApp.instance.prefs.transitionStyle
        val cur = scrollX / w

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val offset = i - cur // 0 = centered, -1 = left, +1 = right
            val a = abs(offset)
            child.cameraDistance = w * 14f
            // Reset defaults
            child.translationX = 0f
            child.translationY = 0f
            child.scaleX = 1f
            child.scaleY = 1f
            child.rotationY = 0f
            child.rotationX = 0f
            child.rotation = 0f
            child.alpha = 1f
            child.pivotX = w * 0.5f
            child.pivotY = height * 0.5f

            if (a >= 1.25f) {
                child.alpha = 0f
                continue
            }

            when (style) {
                LauncherPrefs.TRANSITION_LIQUID_DEPTH -> {
                    val s = 1f - 0.14f * a.coerceAtMost(1f)
                    child.scaleX = s
                    child.scaleY = s
                    child.alpha = (1f - a * 0.72f).coerceIn(0f, 1f)
                    child.rotationY = offset * -14f
                    child.translationX = -offset * w * 0.08f
                }
                LauncherPrefs.TRANSITION_CUBE_3D -> {
                    child.pivotX = if (offset >= 0f) 0f else w
                    child.rotationY = offset * 48f
                    child.alpha = (1f - a * 0.35f).coerceIn(0f, 1f)
                }
                LauncherPrefs.TRANSITION_CRYSTAL_STACK -> {
                    if (offset < 0f) {
                        val s = 1f + offset * 0.18f
                        child.scaleX = s.coerceAtLeast(0.75f)
                        child.scaleY = s.coerceAtLeast(0.75f)
                        child.translationX = -offset * w
                        child.alpha = (1f + offset * 0.9f).coerceIn(0f, 1f)
                    } else {
                        child.alpha = (1f - offset * 0.15f).coerceIn(0f, 1f)
                    }
                }
                LauncherPrefs.TRANSITION_CAROUSEL -> {
                    val s = 1f - 0.22f * a.coerceAtMost(1f)
                    child.scaleX = s
                    child.scaleY = s
                    child.rotation = offset * 8f
                    child.translationY = a * a * 48f
                    child.alpha = (1f - a * 0.55f).coerceIn(0f, 1f)
                }
                LauncherPrefs.TRANSITION_ACCORDION -> {
                    child.pivotX = if (offset >= 0f) 0f else w
                    child.scaleX = (1f - a).coerceAtLeast(0.02f)
                    child.alpha = (1f - a * 0.65f).coerceIn(0f, 1f)
                }
                else -> {
                    // Smooth Slide
                    child.alpha = 1f
                }
            }
        }
    }
}
