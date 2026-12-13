package com.pandaok.fullvideowall

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var tvPortraitStatus: TextView
    private lateinit var tvLandscapeStatus: TextView
    private lateinit var btnClearLandscape: MaterialButton
    private lateinit var switchEffects: MaterialSwitch
    private lateinit var tvBusyHint: TextView

    private val ioExecutor = Executors.newSingleThreadExecutor()

    private val pickPortrait = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importVideo(uri, isLandscapeSlot = false)
    }

    private val pickLandscape = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importVideo(uri, isLandscapeSlot = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPortraitStatus = findViewById(R.id.tvPortraitStatus)
        tvLandscapeStatus = findViewById(R.id.tvLandscapeStatus)
        btnClearLandscape = findViewById(R.id.btnClearLandscape)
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
            Toast.makeText(this, "Đã xóa video ngang — sẽ tự center-crop từ video chính", Toast.LENGTH_SHORT).show()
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
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdown()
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
            "Chưa chọn — khi xoay ngang sẽ tự phóng to full màn từ video chính"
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
