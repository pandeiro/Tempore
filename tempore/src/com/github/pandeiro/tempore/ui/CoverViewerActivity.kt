package com.github.pandeiro.tempore.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.eddyizm.tempus.R
import com.eddyizm.tempus.databinding.TemporeActivityCoverViewerBinding
import com.eddyizm.tempus.glide.CustomGlideRequest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Fullscreen cover viewer (spec §11 follow-up): opened by tapping the album
 * cover on the album page or the artwork in the player. Loads the cover at
 * viewport resolution (the display's long dimension) and fits it whole;
 * pinch zooms (to 5x), drag pans while zoomed, double-tap toggles 1x/2.5x,
 * and a tap while unzoomed (or Back) dismisses.
 */
class CoverViewerActivity : Activity() {

    private val matrix = Matrix()
    private val baseMatrix = Matrix()
    private var baseScale = 1f
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var settleAnimator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = TemporeActivityCoverViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val image = binding.temporeCoverPhotoView

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        image.contentDescription =
            intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.tempore_cover_art)
        installTouchControls(image)

        val maxDim = max(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        val url = intent.getStringExtra(EXTRA_COVER_URL)
            ?: intent.getStringExtra(EXTRA_COVER_ID)?.let { CustomGlideRequest.createUrl(it, maxDim) }
        if (url == null) {
            finish()
            return
        }
        Glide.with(this)
            .asBitmap()
            .load(url)
            .override(maxDim, maxDim)
            .fitCenter()
            .into(object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    image.setImageBitmap(resource)
                    image.post { fitToView(image, resource.width, resource.height) }
                }

                override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) = Unit
            })
    }

    override fun onDestroy() {
        settleAnimator?.cancel()
        settleAnimator = null
        super.onDestroy()
    }

    private fun fitToView(image: ImageView, bitmapWidth: Int, bitmapHeight: Int) {
        if (image.width == 0 || image.height == 0 || bitmapWidth == 0 || bitmapHeight == 0) return
        settleAnimator?.cancel()
        baseScale = min(
            image.width.toFloat() / bitmapWidth,
            image.height.toFloat() / bitmapHeight,
        )
        val tx = (image.width - bitmapWidth * baseScale) / 2f
        val ty = (image.height - bitmapHeight * baseScale) / 2f
        baseMatrix.reset()
        baseMatrix.setScale(baseScale, baseScale)
        baseMatrix.postTranslate(tx, ty)
        matrix.set(baseMatrix)
        image.imageMatrix = matrix
    }

    private fun currentScale(): Float {
        val values = FloatArray(9)
        matrix.getValues(values)
        return values[Matrix.MSCALE_X]
    }

    /**
     * Settles the matrix after a gesture ends: axes smaller than the view
     * center (animated); oversized axes edge-clamp. Nothing translates while
     * fingers are down — clamping during a focal pinch was what made the image
     * jump and zoom off-locus (device-reported 2026-12-21).
     */
    private fun settle(image: ImageView) {
        if (image.width == 0 || image.height == 0) return
        val absolute = currentScale() / baseScale
        if (absolute <= 1.02f) {
            settleAnimator?.cancel()
            matrix.set(baseMatrix)
            image.imageMatrix = matrix
            return
        }
        val rect = RectF()
        matrix.mapRect(rect)
        val delta = CoverZoomClamp.delta(
            rect.left, rect.top, rect.right, rect.bottom,
            image.width.toFloat(), image.height.toFloat(),
            true,
        )
        if (abs(delta[0]) < 0.5f && abs(delta[1]) < 0.5f) return
        val start = Matrix(matrix)
        settleAnimator?.cancel()
        val anim = ValueAnimator.ofFloat(0f, 1f).setDuration(160)
        anim.interpolator = DecelerateInterpolator()
        anim.addUpdateListener { a ->
            val f = a.animatedValue as Float
            matrix.set(start)
            matrix.postTranslate(delta[0] * f, delta[1] * f)
            image.imageMatrix = matrix
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (settleAnimator === animation) settleAnimator = null
            }
        })
        settleAnimator = anim
        anim.start()
    }

    private fun setZoom(image: ImageView, targetScale: Float, focusX: Float, focusY: Float) {
        settleAnimator?.cancel()
        val absolute = (currentScale() / baseScale).coerceIn(1f, 5f)
        val wanted = targetScale.coerceIn(1f, 5f)
        if (abs(wanted - absolute) < 0.001f) return
        if (wanted <= 1f) {
            matrix.set(baseMatrix)
            image.imageMatrix = matrix
            return
        }
        matrix.postScale(wanted / absolute, wanted / absolute, focusX, focusY)
        image.imageMatrix = matrix
        settle(image)
    }

    private fun installTouchControls(image: ImageView) {
        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                settleAnimator?.cancel()
                val absolute = currentScale() / baseScale
                val wanted = (absolute * detector.scaleFactor).coerceIn(1f, 5f)
                if (abs(wanted - absolute) > 0.001f) {
                    // Pure focal transform: no clamp while fingers are down.
                    matrix.postScale(
                        wanted / absolute, wanted / absolute,
                        detector.focusX, detector.focusY,
                    )
                    image.imageMatrix = matrix
                }
                return true
            }
        })
        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (currentScale() / baseScale <= 1.01f) finish()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val absolute = currentScale() / baseScale
                setZoom(image, if (absolute > 1.5f) 1f else 2.5f, e.x, e.y)
                return true
            }
        })

        image.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) settleAnimator?.cancel()
            scaleDetector.onTouchEvent(event)
            gestureDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = event.getPointerId(0)
                    lastTouchX = event.x
                    lastTouchY = event.y
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    val idx = event.actionIndex
                    activePointerId = event.getPointerId(idx)
                    lastTouchX = event.getX(idx)
                    lastTouchY = event.getY(idx)
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val idx = event.actionIndex
                    val other = if (idx == 0) 1 else 0
                    if (other < event.pointerCount) {
                        activePointerId = event.getPointerId(other)
                        lastTouchX = event.getX(other)
                        lastTouchY = event.getY(other)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    // Pan only with a single finger, never while scaling, and
                    // only when zoomed. Free drag; settle() bounds on release.
                    if (event.pointerCount == 1 && !scaleDetector.isInProgress
                        && currentScale() / baseScale > 1.01f) {
                        val idx = event.findPointerIndex(activePointerId)
                        if (idx >= 0) {
                            val x = event.getX(idx)
                            val y = event.getY(idx)
                            val dx = x - lastTouchX
                            val dy = y - lastTouchY
                            if (dx != 0f || dy != 0f) {
                                matrix.postTranslate(dx, dy)
                                image.imageMatrix = matrix
                            }
                            lastTouchX = x
                            lastTouchY = y
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    settle(image)
                }
            }
            true
        }
    }

    companion object {
        const val EXTRA_COVER_ID = "cover_art_id"
        const val EXTRA_COVER_URL = "cover_url"
        const val EXTRA_TITLE = "title"

        @JvmStatic
        fun intent(context: Context, coverArtId: String?, coverUrl: String?, title: String?): Intent =
            Intent(context, CoverViewerActivity::class.java).apply {
                putExtra(EXTRA_COVER_ID, coverArtId)
                putExtra(EXTRA_COVER_URL, coverUrl)
                putExtra(EXTRA_TITLE, title)
            }
    }
}
