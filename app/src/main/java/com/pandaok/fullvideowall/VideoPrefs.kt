package com.pandaok.fullvideowall

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

object VideoPrefs {
    const val PREFS_NAME = "full_video_wall_prefs"
    const val KEY_EFFECTS_ENABLED = "effects_enabled"
    const val KEY_PORTRAIT_NAME = "portrait_name"
    const val KEY_LANDSCAPE_NAME = "landscape_name"
    const val KEY_CONFIG_VERSION = "config_version"
    const val KEY_TRANSFORM_VERSION = "transform_version"

    private const val PORTRAIT_FILE = "portrait_video.mp4"
    private const val LANDSCAPE_FILE = "landscape_video.mp4"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun portraitFile(context: Context): File = File(context.applicationContext.filesDir, PORTRAIT_FILE)

    fun landscapeFile(context: Context): File = File(context.applicationContext.filesDir, LANDSCAPE_FILE)

    fun hasPortrait(context: Context): Boolean = portraitFile(context).let { it.exists() && it.length() > 0L }

    fun hasLandscape(context: Context): Boolean = landscapeFile(context).let { it.exists() && it.length() > 0L }

    fun resolveVideoFile(context: Context, isLandscape: Boolean): File? {
        if (isLandscape && hasLandscape(context)) return landscapeFile(context)
        if (hasPortrait(context)) return portraitFile(context)
        if (hasLandscape(context)) return landscapeFile(context)
        return null
    }

    fun isEffectsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EFFECTS_ENABLED, true)

    fun setEffectsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_EFFECTS_ENABLED, enabled)
            .putLong(KEY_TRANSFORM_VERSION, System.currentTimeMillis())
            .apply()
    }

    fun getTransform(context: Context, isLandscape: Boolean): VideoTransform {
        val p = prefs(context)
        val prefix = if (isLandscape) "land_" else "port_"
        return VideoTransform(
            zoom = p.getFloat("${prefix}zoom", 1f),
            stretchX = p.getFloat("${prefix}stretch_x", 1f),
            stretchY = p.getFloat("${prefix}stretch_y", 1f),
            offsetX = p.getFloat("${prefix}offset_x", 0f),
            offsetY = p.getFloat("${prefix}offset_y", 0f)
        )
    }

    fun saveTransform(context: Context, isLandscape: Boolean, transform: VideoTransform) {
        val prefix = if (isLandscape) "land_" else "port_"
        prefs(context).edit()
            .putFloat("${prefix}zoom", transform.zoom.coerceIn(0.5f, 2.5f))
            .putFloat("${prefix}stretch_x", transform.stretchX.coerceIn(0.5f, 2.0f))
            .putFloat("${prefix}stretch_y", transform.stretchY.coerceIn(0.5f, 2.0f))
            .putFloat("${prefix}offset_x", transform.offsetX.coerceIn(-1f, 1f))
            .putFloat("${prefix}offset_y", transform.offsetY.coerceIn(-1f, 1f))
            .putLong(KEY_TRANSFORM_VERSION, System.currentTimeMillis())
            .apply()
    }

    fun resetTransform(context: Context, isLandscape: Boolean) {
        saveTransform(context, isLandscape, VideoTransform())
    }

    fun getPortraitName(context: Context): String? = prefs(context).getString(KEY_PORTRAIT_NAME, null)

    fun getLandscapeName(context: Context): String? = prefs(context).getString(KEY_LANDSCAPE_NAME, null)

    fun saveVideoFromUri(context: Context, uri: Uri, isLandscapeSlot: Boolean): String {
        val target = if (isLandscapeSlot) landscapeFile(context) else portraitFile(context)
        val temp = File(context.applicationContext.filesDir, "${target.name}.tmp")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Không đọc được file video đã chọn")
        input.use { src ->
            temp.outputStream().use { dst ->
                src.copyTo(dst, bufferSize = 64 * 1024)
            }
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }

        val displayName = queryDisplayName(context, uri) ?: target.name
        prefs(context).edit()
            .putString(if (isLandscapeSlot) KEY_LANDSCAPE_NAME else KEY_PORTRAIT_NAME, displayName)
            .putLong(KEY_CONFIG_VERSION, System.currentTimeMillis())
            .apply()
        return displayName
    }

    fun clearLandscapeVideo(context: Context) {
        landscapeFile(context).delete()
        prefs(context).edit()
            .remove(KEY_LANDSCAPE_NAME)
            .putLong(KEY_CONFIG_VERSION, System.currentTimeMillis())
            .apply()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }
}
