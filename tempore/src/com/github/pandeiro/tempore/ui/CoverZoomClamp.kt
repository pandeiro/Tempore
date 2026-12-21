package com.github.pandeiro.tempore.ui

/**
 * Translation clamp for the fullscreen cover viewer (spec §11 follow-up).
 *
 * Pure math on purpose so it is JVM-testable: the viewer converts the
 * matrix-mapped image rect and asks for the delta that keeps it inside the
 * view. It deliberately does NOT re-center axes where the image is smaller
 * than the view during gestures — after a focal pinch/double-tap zoom that
 * would fight the focal point and jump the image toward screen center
 * (device-reported bug, 2026-12-21). The fit matrix centers at 1x; from there
 * the rect may freely range until its edges reach the view bounds.
 *
 * After a gesture ends the viewer calls this with `centerSmaller = true` to
 * settle letterboxed axes back to center (animated), while `false` is the
 * edge-only rule used to bound oversized axes.
 */
object CoverZoomClamp {

    /**
     * @return a [dx, dy] translation to apply via `Matrix.postTranslate`.
     * Both are 0 when the rect is already inside the legal range.
     */
    @JvmStatic
    @JvmOverloads
    fun delta(left: Float, top: Float, right: Float, bottom: Float,
              viewWidth: Float, viewHeight: Float,
              centerSmaller: Boolean = false): FloatArray {
        val width = right - left
        val height = bottom - top
        val dx = if (width <= viewWidth) {
            if (centerSmaller) (viewWidth - width) / 2f - left
            else left.coerceIn(0f, viewWidth - width) - left
        } else {
            when {
                left > 0f -> -left
                right < viewWidth -> viewWidth - right
                else -> 0f
            }
        }
        val dy = if (height <= viewHeight) {
            if (centerSmaller) (viewHeight - height) / 2f - top
            else top.coerceIn(0f, viewHeight - height) - top
        } else {
            when {
                top > 0f -> -top
                bottom < viewHeight -> viewHeight - bottom
                else -> 0f
            }
        }
        return floatArrayOf(dx, dy)
    }
}
