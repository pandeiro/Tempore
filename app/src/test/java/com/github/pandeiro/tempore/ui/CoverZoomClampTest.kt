package com.github.pandeiro.tempore.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class CoverZoomClampTest {

    private val viewW = 1080f
    private val viewH = 2424f

    // Regression (device-reported 2026-12-21): after a focal pinch zoom the
    // image was displaced toward screen center because the clamp re-centered
    // every axis smaller than the view. A rect inside the view must get NO
    // translation, wherever the focal point put it.
    @Test
    fun rectInsideViewIsNotRecentered() {
        // Zoomed 2.5x at focus (700, 1000): rect stays inside the view on the
        // vertical axis (smaller than view) but off-center.
        val d = CoverZoomClamp.delta(
            left = -300f, top = 400f, right = 1680f, bottom = 1800f,
            viewWidth = viewW, viewHeight = viewH,
        )
        assertArrayEquals(floatArrayOf(0f, 0f), d, 0.001f)
    }

    @Test
    fun smallerThanViewRangesFreelyUpToEdges() {
        // Vertical smaller than view; top at 800 is legal as long as bottom
        // (800 + 700 = 1500) stays inside.
        val d = CoverZoomClamp.delta(
            left = 0f, top = 800f, right = 1080f, bottom = 1500f,
            viewWidth = viewW, viewHeight = viewH,
        )
        assertArrayEquals(floatArrayOf(0f, 0f), d, 0.001f)
    }

    @Test
    fun smallerThanViewClampsOnlyAtEdges() {
        // Smaller than view on both axes, pushed off the top-left.
        val d = CoverZoomClamp.delta(
            left = -40f, top = 120f, right = 800f, bottom = 1100f,
            viewWidth = viewW, viewHeight = viewH,
        )
        assertArrayEquals(floatArrayOf(40f, 0f), d, 0.001f)
    }

    @Test
    fun largerThanViewClampsToFillEdges() {
        // Oversized rect pulled off the left/top: shift back to edge.
        val d = CoverZoomClamp.delta(
            left = 120f, top = 300f, right = 2280f, bottom = 2800f,
            viewWidth = viewW, viewHeight = viewH,
        )
        assertArrayEquals(floatArrayOf(-120f, -300f), d, 0.001f)
    }

    @Test
    fun largerThanViewOnOtherEdgeShiftsUpLeft() {
        val d = CoverZoomClamp.delta(
            left = -1100f, top = -1500f, right = 300f, bottom = 1500f,
            viewWidth = viewW, viewHeight = viewH,
        )
        assertArrayEquals(floatArrayOf(780f, 924f), d, 0.001f)
    }

    @Test
    fun exactlyFitIsCenteredNoDelta() {
        val d = CoverZoomClamp.delta(
            left = 0f, top = 675f, right = 1080f, bottom = 1745f,
            viewWidth = viewW, viewHeight = viewH,
        )
        assertArrayEquals(floatArrayOf(0f, 0f), d, 0.001f)
    }

    // Gesture end (settle): letterboxed axes center, oversized axes still edge-clamp.
    @Test
    fun settleCentersSmallerAxisAndClampsOversizedAxis() {
        // Width oversized and pushed past the left edge; height smaller and
        // off-center after a focal pinch near the bottom.
        val d = CoverZoomClamp.delta(
            left = 120f, top = 900f, right = 2120f, bottom = 1900f,
            viewWidth = viewW, viewHeight = viewH,
            centerSmaller = true,
        )
        // x: edge-clamp -120; y: center 1000px-tall rect in 2424 -> top 712 (delta -188)
        assertArrayEquals(floatArrayOf(-120f, -188f), d, 0.001f)
    }

    @Test
    fun settleAtFitIsZeroDelta() {
        val d = CoverZoomClamp.delta(
            left = 0f, top = 680f, right = 1080f, bottom = 1742f,
            viewWidth = viewW, viewHeight = viewH,
            centerSmaller = true,
        )
        // height = 1062; centered top = (2424 - 1062) / 2 = 681 -> delta +1
        assertArrayEquals(floatArrayOf(0f, 1f), d, 0.001f)
    }
}
