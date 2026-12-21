package com.github.pandeiro.tempore.ui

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
    private var lastTouchX = 0f
    private var lastTouchY = 0f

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

    private fun fitToView(image: ImageView, bitmapWidth: Int, bitmapHeight: Int) {
        if (image.width == 0 || image.height == 0 || bitmapWidth == 0 || bitmapHeight == 0) return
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
     * Edge-clamps the display rect into the view. Deliberately does NOT
     * re-center axes where the image is smaller than the view: after a focal
     * pinch/double-tap zoom that would fight the focal point and make the
     * image jump toward screen center (device-reported displacement). The
     * fit matrix already centers at 1x; from there the rect may freely range
     * until its edges reach the view bounds.
     */
    private fun clampTranslation(image: ImageView) {
        val rect = RectF()
        matrix.mapRect(rect)
        var dx = 0f
        var dy = 0f
        if (rect.width() <= image.width) {
            dx = rect.left.coerceIn(0f, image.width - rect.width()) - rect.left
        } else {
            if (rect.left > 0) dx = -rect.left
            if (rect.right < image.width) dx = image.width - rect.right
        }
        if (rect.height() <= image.height) {
            dy = rect.top.coerceIn(0f, image.height - rect.height()) - rect.top
        } else {
            if (rect.top > 0) dy = -rect.top
            if (rect.bottom < image.height) dy = image.height - rect.bottom
        }
        matrix.postTranslate(dx, dy)
    }

    private fun setZoom(image: ImageView, targetScale: Float, focusX: Float, focusY: Float) {
        val absolute = (currentScale() / baseScale).coerceIn(1f, 5f)
        val wanted = targetScale.coerceIn(1f, 5f)
        if (abs(wanted - absolute) < 0.001f) return
        matrix.postScale(wanted / absolute, wanted / absolute, focusX, focusY)
        clampTranslation(image)
        image.imageMatrix = matrix
    }

    private fun installTouchControls(image: ImageView) {
        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val absolute = currentScale() / baseScale
                val wanted = (absolute * detector.scaleFactor).coerceIn(1f, 5f)
                if (abs(wanted - absolute) > 0.001f) {
                    matrix.postScale(
                        wanted / absolute, wanted / absolute,
                        detector.focusX, detector.focusY,
                    )
                    clampTranslation(image)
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
            scaleDetector.onTouchEvent(event)
            gestureDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = event.x
                    lastTouchY = event.y
                }
                MotionEvent.ACTION_MOVE -> {
                    if (scaleDetector.isInProgress) {
                        lastTouchX = event.x
                        lastTouchY = event.y
                    } else if (currentScale() / baseScale > 1.01f) {
                        matrix.postTranslate(event.x - lastTouchX, event.y - lastTouchY)
                        clampTranslation(image)
                        image.imageMatrix = matrix
                        lastTouchX = event.x
                        lastTouchY = event.y
                    }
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
