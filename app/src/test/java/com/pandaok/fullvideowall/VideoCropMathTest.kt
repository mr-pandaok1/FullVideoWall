package com.pandaok.fullvideowall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCropMathTest {

    @Test
    fun portraitVideoOnLandscapeScreen_fillsWidthAndCropsHeight() {
        val crop = VideoCropMath.computeCenterCrop(
            videoWidth = 1080,
            videoHeight = 2340,
            surfaceWidth = 2340,
            surfaceHeight = 1080
        )
        assertEquals(1f, crop.scaleX, 0.0001f)
        assertTrue(crop.scaleY > 4.6f)
    }

    @Test
    fun landscapeVideoOnPortraitScreen_fillsHeightAndCropsWidth() {
        val crop = VideoCropMath.computeCenterCrop(
            videoWidth = 1920,
            videoHeight = 1080,
            surfaceWidth = 1080,
            surfaceHeight = 2340
        )
        assertTrue(crop.scaleX > 3.8f)
        assertEquals(1f, crop.scaleY, 0.0001f)
    }

    @Test
    fun matchingAspectRatio_hasUnitScale() {
        val crop = VideoCropMath.computeCenterCrop(1080, 1920, 540, 960)
        assertEquals(1f, crop.scaleX, 0.0001f)
        assertEquals(1f, crop.scaleY, 0.0001f)
    }

    @Test
    fun renderTransform_appliesZoomStretchAndClampsOffsets() {
        val rt = VideoCropMath.computeRenderTransform(
            videoWidth = 1080,
            videoHeight = 1920,
            surfaceWidth = 1080,
            surfaceHeight = 1920,
            user = VideoTransform(
                zoom = 1.5f,
                stretchX = 1.2f,
                stretchY = 0.8f,
                offsetX = 1.5f,
                offsetY = -0.35f
            ),
            effectZoom = 1.1f
        )
        assertEquals(1.5f * 1.2f * 1.1f, rt.scaleX, 0.0001f)
        assertEquals(1.5f * 0.8f * 1.1f, rt.scaleY, 0.0001f)
        assertEquals(1f, rt.offsetX, 0.0001f)
        assertEquals(-0.35f, rt.offsetY, 0.0001f)
    }

    @Test
    fun wakeTransition_easesFromDarkZoomedToNormal() {
        val start = VideoCropMath.evaluateTransition(TransitionKind.WAKE, 0L)
        assertTrue(start.active)
        assertEquals(TransitionKind.WAKE.startZoom, start.zoom, 0.0001f)
        assertEquals(0f, start.brightness, 0.0001f)

        val mid = VideoCropMath.evaluateTransition(TransitionKind.WAKE, 210L)
        assertTrue(mid.active)
        assertTrue(mid.zoom < start.zoom && mid.zoom > 1f)
        assertTrue(mid.brightness > 0.5f && mid.brightness < 1f)

        val end = VideoCropMath.evaluateTransition(TransitionKind.WAKE, 500L)
        assertFalse(end.active)
        assertEquals(1f, end.zoom, 0.0001f)
        assertEquals(1f, end.brightness, 0.0001f)
    }
}
