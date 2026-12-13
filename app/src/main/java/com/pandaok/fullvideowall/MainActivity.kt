package com.pandaok.fullvideowall

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var tvPortraitStatus: TextView
    private lateinit var tvLandscapeStatus: TextView
    private lateinit var btnClearLandscape: MaterialButton
    private lateinit var btnModePortrait: MaterialButton
    private lateinit var btnModeLandscape: MaterialButton
    private lateinit var previewContainer: FrameLayout
    private lateinit var ivPreview: ImageView
    private lateinit var tvPreviewEmpty: TextView
    private lateinit var tvZoomLabel: TextView
    private lateinit var tvStretchXLabel: TextView
    private lateinit var tvStretchYLabel: TextView
    private lateinit var tvOffsetXLabel: TextView
    private lateinit var tvOffsetYLabel: TextView
    private lateinit var sliderZoom: Slider
    private lateinit var sliderStretchX: Slider
    private lateinit var sliderStretchY: Slider
    private lateinit var sliderOffsetX: Slider
    private lateinit var sliderOffsetY: Slider
    private lateinit var switchEffects: MaterialSwitch
    private lateinit var tvBusyHint: TextView

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val previewMatrix = Matrix()

    private var editingLandscape = false
    private var updatingSliders = false
    private var previewBitmap: Bitmap? = null
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private val pickPortrait = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importVideo(uri, isLandscapeSlot = false)
    }

    private val pickLandscape = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importVideo(uri, isLandscapeSlot = true)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPortraitStatus = findViewById(R.id.tvPortraitStatus)
        tvLandscapeStatus = findViewById(R.id.tvLandscapeStatus)
        btnClearLandscape = findViewById(R.id.btnClearLandscape)
        btnModePortrait = findViewById(R.id.btnModePortrait)
        btnModeLandscape = findViewById(R.id.btnModeLandscape)
        previewContainer = findViewById(R.id.previewContainer)
        ivPreview = findViewById(R.id.ivPreview)
        tvPreviewEmpty = findViewById(R.id.tvPreviewEmpty)
        tvZoomLabel = findViewById(R.id.tvZoomLabel)
        tvStretchXLabel = findViewById(R.id.tvStretchXLabel)
        tvStretchYLabel = findViewById(R.id.tvStretchYLabel)
        tvOffsetXLabel = findViewById(R.id.tvOffsetXLabel)
        tvOffsetYLabel = findViewById(R.id.tvOffsetYLabel)
        sliderZoom = findViewById(R.id.sliderZoom)
        sliderStretchX = findViewById(R.id.sliderStretchX)
        sliderStretchY = findViewById(R.id.sliderStretchY)
        sliderOffsetX = findViewById(R.id.sliderOffsetX)
        sliderOffsetY = findViewById(R.id.sliderOffsetY)
        switchEffects = findViewById(R.id.switchEffects)
        tvBusyHint = findViewById(R.id.tvBusyHint)

        findViewById<MaterialButton>(R.id.btnPickPortrait).setOnClickListener {
            pickPortrait.launch(arrayOf("video/*"))
        }
        findViewById<MaterialButton>(R.id.btnPickLandscape).setOnClickListener {
            pickLandscape.launch(arrayOf("video/*"))
        }
        btnClearLandscape.setOnClickListener {
            VideoPrefs.clearLandscapeVideo(this)
            refreshUi()
            loadPreviewFrame()
            Toast.makeText(this, "Đã xóa video ngang — sẽ tự center-crop từ video chính", Toast.LENGTH_SHORT).show()
        }

        btnModePortrait.setOnClickListener { switchEditMode(isLandscape = false) }
        btnModeLandscape.setOnClickListener { switchEditMode(isLandscape = true) }

        findViewById<MaterialButton>(R.id.btnResetTransform).setOnClickListener {
            VideoPrefs.resetTransform(this, editingLandscape)
            loadTransformToSliders()
            applyPreviewMatrix()
        }

        val onSliderChange = Slider.OnChangeListener { _, _, fromUser ->
            if (!fromUser || updatingSliders) return@OnChangeListener
            val t = VideoTransform(
                zoom = sliderZoom.value,
                stretchX = sliderStretchX.value,
                stretchY = sliderStretchY.value,
                offsetX = sliderOffsetX.value,
                offsetY = sliderOffsetY.value
            )
            VideoPrefs.saveTransform(this, editingLandscape, t)
            updateTransformLabels(t)
            applyPreviewMatrix()
        }
        sliderZoom.addOnChangeListener(onSliderChange)
        sliderStretchX.addOnChangeListener(onSliderChange)
        sliderStretchY.addOnChangeListener(onSliderChange)
        sliderOffsetX.addOnChangeListener(onSliderChange)
        sliderOffsetY.addOnChangeListener(onSliderChange)

        previewContainer.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    lastTouchX = event.x
                    lastTouchY = event.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (v.width > 0 && v.height > 0) {
                        val dxNdc = ((event.x - lastTouchX) / (v.width * 0.5f))
                        val dyNdc = -((event.y - lastTouchY) / (v.height * 0.5f))
                        lastTouchX = event.x
                        lastTouchY = event.y
                        val cur = VideoPrefs.getTransform(this, editingLandscape)
                        val updated = cur.copy(
                            offsetX = (cur.offsetX + dxNdc).coerceIn(-1f, 1f),
                            offsetY = (cur.offsetY + dyNdc).coerceIn(-1f, 1f)
                        )
                        VideoPrefs.saveTransform(this, editingLandscape, updated)
                        loadTransformToSliders()
                        applyPreviewMatrix()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    true
                }
                else -> false
            }
        }

        previewContainer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyPreviewMatrix()
        }

        switchEffects.isChecked = VideoPrefs.isEffectsEnabled(this)
        switchEffects.setOnCheckedChangeListener { _, isChecked ->
            VideoPrefs.setEffectsEnabled(this, isChecked)
        }

        findViewById<MaterialButton>(R.id.btnApplyWallpaper).setOnClickListener {
            if (!VideoPrefs.hasPortrait(this) && !VideoPrefs.hasLandscape(this)) {
                Toast.makeText(this, "Hãy chọn ít nhất 1 video trước nhé", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            openWallpaperPicker()
        }

        refreshUi()
        switchEditMode(isLandscape = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdown()
        previewBitmap?.recycle()
        previewBitmap = null
    }

    private fun switchEditMode(isLandscape: Boolean) {
        editingLandscape = isLandscape
        btnModePortrait.alpha = if (!isLandscape) 1f else 0.55f
        btnModeLandscape.alpha = if (isLandscape) 1f else 0.55f
        updatePreviewAspect()
        loadTransformToSliders()
        loadPreviewFrame()
    }

    private fun updatePreviewAspect() {
        val dm = resources.displayMetrics
        val shortSide = min(dm.widthPixels, dm.heightPixels).coerceAtLeast(1)
        val longSide = max(dm.widthPixels, dm.heightPixels).coerceAtLeast(1)
        val density = dm.density
        val params = previewContainer.layoutParams
        if (editingLandscape) {
            val targetW = (290f * density).roundToInt()
            val targetH = (targetW * shortSide.toFloat() / longSide.toFloat()).roundToInt()
            params.width = targetW
            params.height = targetH
        } else {
            val targetH = (280f * density).roundToInt()
            val targetW = (targetH * shortSide.toFloat() / longSide.toFloat()).roundToInt()
            params.width = targetW
            params.height = targetH
        }
        previewContainer.layoutParams = params
    }

    private fun loadTransformToSliders() {
        val t = VideoPrefs.getTransform(this, editingLandscape)
        updatingSliders = true
        sliderZoom.value = quantize(t.zoom, 0.5f, 2.5f)
        sliderStretchX.value = quantize(t.stretchX, 0.5f, 2.0f)
        sliderStretchY.value = quantize(t.stretchY, 0.5f, 2.0f)
        sliderOffsetX.value = quantize(t.offsetX, -1.0f, 1.0f)
        sliderOffsetY.value = quantize(t.offsetY, -1.0f, 1.0f)
        updatingSliders = false
        updateTransformLabels(t)
    }

    private fun quantize(v: Float, minV: Float, maxV: Float): Float {
        val clamped = v.coerceIn(minV, maxV)
        return (clamped * 100f).roundToInt() / 100f
    }

    private fun updateTransformLabels(t: VideoTransform) {
        tvZoomLabel.text = String.format(Locale.US, "Phóng to / Thu nhỏ: %.2fx", t.zoom)
        tvStretchXLabel.text = String.format(Locale.US, "Kéo giãn ngang: %.2fx", t.stretchX)
        tvStretchYLabel.text = String.format(Locale.US, "Kéo giãn dọc: %.2fx", t.stretchY)
        tvOffsetXLabel.text = String.format(Locale.US, "Vị trí trái / phải: %d%%", (t.offsetX * 100f).roundToInt())
        tvOffsetYLabel.text = String.format(Locale.US, "Vị trí lên / xuống: %d%%", (t.offsetY * 100f).roundToInt())
    }

    private fun loadPreviewFrame() {
        val file = VideoPrefs.resolveVideoFile(this, editingLandscape)
        if (file == null) {
            ivPreview.setImageDrawable(null)
            tvPreviewEmpty.visibility = View.VISIBLE
            return
        }
        tvPreviewEmpty.visibility = View.GONE
        ioExecutor.execute {
            val bmp = extractFirstFrame(file)
            runOnUiThread {
                if (isDestroyed) {
                    bmp?.recycle()
                    return@runOnUiThread
                }
                previewBitmap?.recycle()
                previewBitmap = bmp
                ivPreview.setImageBitmap(bmp)
                applyPreviewMatrix()
            }
        }
    }

    private fun extractFirstFrame(file: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun applyPreviewMatrix() {
        val bmp = previewBitmap ?: return
        val viewW = ivPreview.width
        val viewH = ivPreview.height
        if (viewW <= 0 || viewH <= 0 || bmp.width <= 0 || bmp.height <= 0) return

        val t = VideoPrefs.getTransform(this, editingLandscape)
        val rt = VideoCropMath.computeRenderTransform(
            videoWidth = bmp.width,
            videoHeight = bmp.height,
            surfaceWidth = viewW,
            surfaceHeight = viewH,
            user = t,
            effectZoom = 1f
        )

        val targetW = rt.scaleX * viewW
        val targetH = rt.scaleY * viewH
        val sx = targetW / bmp.width.toFloat()
        val sy = targetH / bmp.height.toFloat()
        val cx = viewW * (0.5f + rt.offsetX * 0.5f)
        val cy = viewH * (0.5f - rt.offsetY * 0.5f)

        previewMatrix.reset()
        previewMatrix.setScale(sx, sy)
        previewMatrix.postTranslate(cx - targetW * 0.5f, cy - targetH * 0.5f)
        ivPreview.imageMatrix = previewMatrix
    }

    private fun importVideo(uri: Uri, isLandscapeSlot: Boolean) {
        tvBusyHint.text = "Đang sao chép video..."
        tvBusyHint.visibility = View.VISIBLE
        ioExecutor.execute {
            try {
                val name = VideoPrefs.saveVideoFromUri(this, uri, isLandscapeSlot)
                runOnUiThread {
                    tvBusyHint.visibility = View.GONE
                    refreshUi()
                    loadPreviewFrame()
                    Toast.makeText(this, "Đã lưu: $name", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvBusyHint.visibility = View.GONE
                    Toast.makeText(this, "Lỗi lưu video: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun refreshUi() {
        val portraitName = VideoPrefs.getPortraitName(this)
        tvPortraitStatus.text = if (VideoPrefs.hasPortrait(this)) {
            "Đã chọn: ${portraitName ?: "portrait_video.mp4"}"
        } else {
            "Chưa chọn video"
        }

        val hasLandscape = VideoPrefs.hasLandscape(this)
        val landscapeName = VideoPrefs.getLandscapeName(this)
        tvLandscapeStatus.text = if (hasLandscape) {
            "Đã chọn: ${landscapeName ?: "landscape_video.mp4"}"
        } else {
            "Chưa chọn — khi xoay ngang sẽ tự phóng to từ video chính"
        }
        btnClearLandscape.visibility = if (hasLandscape) View.VISIBLE else View.GONE
    }

    private fun openWallpaperPicker() {
        val directIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this@MainActivity, FullVideoWallpaperService::class.java)
            )
        }
        try {
            startActivity(directIntent)
        } catch (_: Exception) {
            startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        }
    }
}
