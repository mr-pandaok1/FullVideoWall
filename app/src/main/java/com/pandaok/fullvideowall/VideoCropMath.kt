package com.pandaok.fullvideowall

import kotlin.math.pow

data class CropScale(val scaleX: Float, val scaleY: Float)

data class VideoTransform(
    val zoom: Float = 1f,
    val stretchX: Float = 1f,
    val stretchY: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

data class RenderTransform(
    val scaleX: Float,
    val scaleY: Float,
    val offsetX: Float,
    val offsetY: Float
)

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

    fun computeRenderTransform(
        videoWidth: Int,
        videoHeight: Int,
        surfaceWidth: Int,
        surfaceHeight: Int,
        user: VideoTransform = VideoTransform(),
        effectZoom: Float = 1f
    ): RenderTransform {
        val base = computeCenterCrop(videoWidth, videoHeight, surfaceWidth, surfaceHeight)
        val zoom = user.zoom.coerceIn(0.5f, 2.5f)
        val sx = user.stretchX.coerceIn(0.5f, 2.0f)
        val sy = user.stretchY.coerceIn(0.5f, 2.0f)
        return RenderTransform(
            scaleX = base.scaleX * zoom * sx * effectZoom,
            scaleY = base.scaleY * zoom * sy * effectZoom,
            offsetX = user.offsetX.coerceIn(-1f, 1f),
            offsetY = user.offsetY.coerceIn(-1f, 1f)
        )
    }

    fun evaluateTransition(kind: TransitionKind?, elapsedMs: Long): TransitionState {
        if (kind == null || elapsedMs >= kind.durationMs) {
            return TransitionState(zoom = 1f, brightness = 1f, active = false)
        }
        val t = (elapsedMs.coerceAtLeast(0L).toFloat() / kind.durationMs.toFloat()).coerceIn(0f, 1f)
        val eased = 1f - (1f - t).pow(3)
        val zoom = kind.startZoom + (1f - kind.startZoom) * eased
        val brightness = kind.startBrightness + (1f - kind.startBrightness) * eased
        return TransitionState(zoom = zoom, brightness = brightness, active = true)
    }
}
