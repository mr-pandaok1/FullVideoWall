package com.pandaok.fullvideowall

import kotlin.math.pow

data class CropScale(val scaleX: Float, val scaleY: Float)

data class TransitionState(
    val zoom: Float,
    val brightness: Float,
    val active: Boolean
)

enum class TransitionKind(
    val durationMs: Long,
    val startZoom: Float,
    val startBrightness: Float
) {
    WAKE(durationMs = 420L, startZoom = 1.08f, startBrightness = 0.0f),
    UNLOCK(durationMs = 360L, startZoom = 1.07f, startBrightness = 0.55f)
}

object VideoCropMath {
    fun computeCenterCrop(
        videoWidth: Int,
        videoHeight: Int,
        surfaceWidth: Int,
        surfaceHeight: Int
    ): CropScale {
        if (videoWidth <= 0 || videoHeight <= 0 || surfaceWidth <= 0 || surfaceHeight <= 0) {
            return CropScale(1f, 1f)
        }
        val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
        val surfaceAspect = surfaceWidth.toFloat() / surfaceHeight.toFloat()
        return if (videoAspect > surfaceAspect) {
            CropScale(scaleX = videoAspect / surfaceAspect, scaleY = 1f)
        } else {
            CropScale(scaleX = 1f, scaleY = surfaceAspect / videoAspect)
        }
    }

    fun evaluateTransition(kind: TransitionKind?, elapsedMs: Long): TransitionState {
        if (kind == null || elapsedMs >= kind.durationMs) {
            return TransitionState(zoom = 1f, brightness = 1f, active = false)
        }
        val t = (elapsedMs.coerceAtLeast(0L).toFloat() / kind.durationMs.toFloat()).coerceIn(0f, 1f)
        // Cubic ease-out for smooth One UI-like deceleration
        val eased = 1f - (1f - t).pow(3)
        val zoom = kind.startZoom + (1f - kind.startZoom) * eased
        val brightness = kind.startBrightness + (1f - kind.startBrightness) * eased
        return TransitionState(zoom = zoom, brightness = brightness, active = true)
    }
}
