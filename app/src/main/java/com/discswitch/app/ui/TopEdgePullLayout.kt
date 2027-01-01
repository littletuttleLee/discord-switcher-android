package com.discswitch.app.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Wraps the WebView container and intercepts downward pull gestures starting from the top edge
 * (just beneath the status bar) to smoothly reveal the hidden account switcher panel.
 */
class TopEdgePullLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = resources.displayMetrics.density
    private val topEdgeZonePx = 42f * density
    private val openThresholdPx = 56f * density
    private val flingVelocityThreshold = 600f * density

    private var drawerPanel: View? = null
    private var scrimView: View? = null

    private var downX = 0f
    private var downY = 0f
    private var startedInTopZone = false
    private var isDragging = false
    private var dragStartTranslationY = 0f
    private var velocityTracker: VelocityTracker? = null

    var isDrawerOpen: Boolean = false
        private set

    var onDrawerStateChanged: ((Boolean) -> Unit)? = null

    fun attachDrawer(panel: View, scrim: View) {
        drawerPanel = panel
        scrimView = scrim

        scrim.setOnClickListener { closeDrawer() }
        panel.post {
            panel.translationY = -getPanelHeight()
            panel.visibility = View.INVISIBLE
            scrim.alpha = 0f
            scrim.visibility = View.GONE
        }
    }

    private fun getPanelHeight(): Float {
        val h = drawerPanel?.height ?: 0
        return if (h > 0) h.toFloat() else 360f * density
    }

    fun openDrawer() {
        val panel = drawerPanel ?: return
        val scrim = scrimView ?: return

        panel.visibility = View.VISIBLE
        scrim.visibility = View.VISIBLE

        panel.animate().cancel()
        scrim.animate().cancel()

        panel.animate()
            .translationY(0f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .setListener(null)
            .start()

        scrim.animate()
            .alpha(1f)
            .setDuration(220L)
            .start()

        if (!isDrawerOpen) {
            isDrawerOpen = true
            onDrawerStateChanged?.invoke(true)
        }
    }

    fun closeDrawer() {
        val panel = drawerPanel ?: return
        val scrim = scrimView ?: return
        val targetY = -getPanelHeight()

        panel.animate().cancel()
        scrim.animate().cancel()

        panel.animate()
            .translationY(targetY)
            .setDuration(190L)
            .setInterpolator(DecelerateInterpolator(1.4f))
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isDrawerOpen) {
                        panel.visibility = View.INVISIBLE
                        scrim.visibility = View.GONE
                    }
                }
            })
            .start()

        scrim.animate()
            .alpha(0f)
            .setDuration(190L)
            .start()

        if (isDrawerOpen) {
            isDrawerOpen = false
            onDrawerStateChanged?.invoke(false)
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val panel = drawerPanel ?: return super.onInterceptTouchEvent(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                isDragging = false
                startedInTopZone = !isDrawerOpen && ev.y <= (paddingTop + topEdgeZonePx)
                resetVelocityTracker(ev)
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY

                if (startedInTopZone && dy > touchSlop && dy > abs(dx) * 1.2f) {
                    isDragging = true
                    dragStartTranslationY = -getPanelHeight()
                    panel.visibility = View.VISIBLE
                    scrimView?.visibility = View.VISIBLE
                    return true
                }

                if (isDrawerOpen && dy < -touchSlop && abs(dy) > abs(dx) * 1.2f) {
                    isDragging = true
                    dragStartTranslationY = panel.translationY
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                startedInTopZone = false
                isDragging = false
                recycleVelocityTracker()
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isDragging) return super.onTouchEvent(event)

        val panel = drawerPanel ?: return super.onTouchEvent(event)
        val panelHeight = getPanelHeight()

        velocityTracker?.addMovement(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dy = event.y - downY
                val newTranslation = min(0f, max(-panelHeight, dragStartTranslationY + dy))
                panel.translationY = newTranslation
                val progress = 1f + (newTranslation / panelHeight)
                scrimView?.alpha = progress.coerceIn(0f, 1f)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000)
                val yVelocity = velocityTracker?.yVelocity ?: 0f
                val currentTranslation = panel.translationY
                val draggedOpenAmount = panelHeight + currentTranslation

                val shouldOpen = when {
                    yVelocity > flingVelocityThreshold -> true
                    yVelocity < -flingVelocityThreshold -> false
                    isDrawerOpen -> draggedOpenAmount > (panelHeight - openThresholdPx)
                    else -> draggedOpenAmount >= openThresholdPx
                }

                if (shouldOpen) {
                    openDrawer()
                } else {
                    closeDrawer()
                }

                isDragging = false
                startedInTopZone = false
                recycleVelocityTracker()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun resetVelocityTracker(ev: MotionEvent) {
        velocityTracker?.recycle()
        velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }
}
