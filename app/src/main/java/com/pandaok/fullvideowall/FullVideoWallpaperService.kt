package com.pandaok.fullvideowall

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.Surface
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import java.io.File

class FullVideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    private inner class VideoEngine : Engine() {
        private var glThread: HandlerThread? = null
        private var glHandler: Handler? = null
        private var renderer: GlVideoRenderer? = null
        private var videoSurface: Surface? = null
        private var mediaPlayer: MediaPlayer? = null

        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var visible = false
        private var hasFrame = false
        private var currentFilePath: String? = null
        private var currentFileModified = 0L
        private var currentTransform = VideoTransform()

        private var activeTransition: TransitionKind? = null
        private var transitionStartMs = 0L

        private val transitionTick = object : Runnable {
            override fun run() {
                if (!visible || !hasFrame) return
                val state = currentTransitionState()
                renderer?.drawFrame(
                    updateTexImage = false,
                    userTransform = currentTransform,
                    effectZoom = state.zoom,
                    brightness = state.brightness
                )
                if (state.active) {
                    glHandler?.postDelayed(this, 16L)
                }
            }
        }

        private val unlockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_USER_PRESENT) {
                    glHandler?.post {
                        if (visible && VideoPrefs.isEffectsEnabled(applicationContext)) {
                            startTransition(TransitionKind.UNLOCK)
                        }
                    }
                }
            }
        }

        private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                VideoPrefs.KEY_CONFIG_VERSION -> glHandler?.post {
                    refreshTransform()
                    reloadVideoIfNeeded(forceReload = true)
                }
                VideoPrefs.KEY_TRANSFORM_VERSION -> glHandler?.post {
                    refreshTransform()
                    if (hasFrame) {
                        val state = currentTransitionState()
                        renderer?.drawFrame(
                            updateTexImage = false,
                            userTransform = currentTransform,
                            effectZoom = state.zoom,
                            brightness = state.brightness
                        )
                    }
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            glThread = HandlerThread("FullVideoWallGL").apply { start() }
            glHandler = Handler(glThread!!.looper)
            VideoPrefs.prefs(applicationContext).registerOnSharedPreferenceChangeListener(prefsListener)
            ContextCompat.registerReceiver(
                applicationContext,
                unlockReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_EXPORTED
            )
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            glHandler?.post {
                val r = GlVideoRenderer()
                renderer = r
                videoSurface = r.init(holder) {
                    glHandler?.post {
                        hasFrame = true
                        val state = currentTransitionState()
                        renderer?.drawFrame(
                            updateTexImage = true,
                            userTransform = currentTransform,
                            effectZoom = state.zoom,
                            brightness = state.brightness
                        )
                    }
                }
                val frame = holder.surfaceFrame
                if (frame != null && frame.width() > 0 && frame.height() > 0) {
                    surfaceWidth = frame.width()
                    surfaceHeight = frame.height()
                    r.setSurfaceSize(surfaceWidth, surfaceHeight)
                }
                refreshTransform()
                r.drawBlank()
                reloadVideoIfNeeded(forceReload = true)
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            glHandler?.post {
                surfaceWidth = width
                surfaceHeight = height
                renderer?.setSurfaceSize(width, height)
                refreshTransform()
                reloadVideoIfNeeded(forceReload = false)
                if (hasFrame) {
                    val state = currentTransitionState()
                    renderer?.drawFrame(
                        updateTexImage = false,
                        userTransform = currentTransform,
                        effectZoom = state.zoom,
                        brightness = state.brightness
                    )
                } else {
                    renderer?.drawBlank()
                }
            }
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            super.onVisibilityChanged(isVisible)
            glHandler?.post {
                visible = isVisible
                if (isVisible) {
                    refreshTransform()
                    reloadVideoIfNeeded(forceReload = false)
                    try {
                        mediaPlayer?.takeIf { !it.isPlaying }?.start()
                    } catch (_: IllegalStateException) {
                    }
                    if (VideoPrefs.isEffectsEnabled(applicationContext)) {
                        startTransition(TransitionKind.WAKE)
                    } else {
                        activeTransition = null
                        if (hasFrame) {
                            renderer?.drawFrame(
                                updateTexImage = false,
                                userTransform = currentTransform,
                                effectZoom = 1f,
                                brightness = 1f
                            )
                        }
                    }
                } else {
                    glHandler?.removeCallbacks(transitionTick)
                    activeTransition = null
                    try {
                        mediaPlayer?.takeIf { it.isPlaying }?.pause()
                    } catch (_: IllegalStateException) {
                    }
                }
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            glHandler?.post {
                glHandler?.removeCallbacks(transitionTick)
                releasePlayer()
                renderer?.release()
                renderer = null
                videoSurface = null
                hasFrame = false
                currentFilePath = null
            }
        }

        override fun onDestroy() {
            super.onDestroy()
            VideoPrefs.prefs(applicationContext).unregisterOnSharedPreferenceChangeListener(prefsListener)
            try {
                applicationContext.unregisterReceiver(unlockReceiver)
            } catch (_: IllegalArgumentException) {
            }
            glHandler?.post {
                glHandler?.removeCallbacks(transitionTick)
                releasePlayer()
                renderer?.release()
                renderer = null
                videoSurface = null
            }
            glThread?.quitSafely()
            glThread = null
            glHandler = null
        }

        private fun refreshTransform() {
            val isLandscape = surfaceWidth > surfaceHeight
            currentTransform = VideoPrefs.getTransform(applicationContext, isLandscape)
        }

        private fun startTransition(kind: TransitionKind) {
            activeTransition = kind
            transitionStartMs = SystemClock.uptimeMillis()
            glHandler?.removeCallbacks(transitionTick)
            glHandler?.post(transitionTick)
        }

        private fun currentTransitionState(): TransitionState {
            val kind = activeTransition ?: return TransitionState(1f, 1f, false)
            val state = VideoCropMath.evaluateTransition(kind, SystemClock.uptimeMillis() - transitionStartMs)
            if (!state.active) activeTransition = null
            return state
        }

        private fun reloadVideoIfNeeded(forceReload: Boolean) {
            val surface = videoSurface ?: return
            val isLandscape = surfaceWidth > surfaceHeight
            val file = VideoPrefs.resolveVideoFile(applicationContext, isLandscape)
            if (file == null) {
                releasePlayer()
                currentFilePath = null
                hasFrame = false
                renderer?.drawBlank()
                return
            }

            val modified = file.lastModified()
            if (!forceReload && file.absolutePath == currentFilePath && modified == currentFileModified && mediaPlayer != null) {
                return
            }

            releasePlayer()
            currentFilePath = file.absolutePath
            currentFileModified = modified
            hasFrame = false

            val (metaW, metaH) = readDisplayVideoSize(file)
            if (metaW > 0 && metaH > 0) {
                renderer?.setVideoSize(metaW, metaH)
            }

            try {
                val mp = MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    setSurface(surface)
                    isLooping = true
                    setVolume(0f, 0f)
                    setOnVideoSizeChangedListener { _, w, h ->
                        if (metaW <= 0 || metaH <= 0) {
                            glHandler?.post { renderer?.setVideoSize(w, h) }
                        }
                    }
                    setOnPreparedListener { player ->
                        glHandler?.post {
                            if (visible) {
                                try {
                                    player.start()
                                } catch (_: IllegalStateException) {
                                }
                            }
                        }
                    }
                    prepareAsync()
                }
                mediaPlayer = mp
            } catch (_: Exception) {
                releasePlayer()
                renderer?.drawBlank()
            }
        }

        private fun readDisplayVideoSize(file: File): Pair<Int, Int> {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(file.absolutePath)
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (rot == 90 || rot == 270) h to w else w to h
            } catch (_: Exception) {
                0 to 0
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

        private fun releasePlayer() {
            mediaPlayer?.let { mp ->
                try {
                    mp.stop()
                } catch (_: IllegalStateException) {
                }
                mp.release()
            }
            mediaPlayer = null
        }
    }
}
