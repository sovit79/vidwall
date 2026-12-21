package com.sovit.vidwall

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.core.graphics.scale
import java.io.File

object VideoRepo {
    const val PREFS = "vidwall"
    const val KEY_CURRENT = "current_video"
    const val DEFAULT_NAME = "dragon_default.mp4"

    /** 앱에 기본 포함된 용 영상. 첫 실행 때 내부 저장소로 복사하고, 선택된 영상이 없으면 기본으로 지정한다. */
    fun ensureDefaultVideo(ctx: Context): File {
        val out = File(videosDir(ctx), DEFAULT_NAME)
        if (!out.exists() || out.length() == 0L) {
            try {
                ctx.resources.openRawResource(R.raw.dragon_default).use { input ->
                    out.outputStream().use { output -> input.copyTo(output, 1 shl 16) }
                }
            } catch (_: Throwable) {
            }
        }
        if (current(ctx) == null && out.exists() && out.length() > 0) setCurrent(ctx, out)
        return out
    }

    fun isDefault(file: File): Boolean = file.name == DEFAULT_NAME

    fun videosDir(ctx: Context): File = File(ctx.filesDir, "videos").apply { mkdirs() }

    fun list(ctx: Context): List<File> =
        videosDir(ctx).listFiles { f -> f.isFile && f.length() > 0 }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    /** 스트림으로 받은 동영상을 앱 저장소에 복사한다. 실패하면 부분 파일을 남기지 않는다. */
    fun saveFromUri(ctx: Context, uri: Uri, fallbackMime: String? = null): File? {
        var out: File? = null
        return try {
            val mime = ctx.contentResolver.getType(uri) ?: fallbackMime ?: "video/mp4"
            val ext = when {
                mime.contains("webm") -> "webm"
                mime.contains("matroska") -> "mkv"
                mime.contains("3gpp") -> "3gp"
                mime.contains("quicktime") -> "mov"
                else -> "mp4"
            }
            out = File(videosDir(ctx), "video_${System.currentTimeMillis()}.$ext")
            val copied = ctx.contentResolver.openInputStream(uri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output, 1 shl 16) }
                out.length()
            } ?: 0L
            if (copied == 0L) {
                out.delete()
                null
            } else {
                out
            }
        } catch (t: Throwable) {
            out?.delete()
            null
        }
    }

    fun frame(file: File): Bitmap? = extractFrame(file, null)

    /** 썸네일용: 지정한 긴 변(maxSide) 이하로 줄인 프레임. 큰 영상에서 메모리 폭주를 막는다. */
    fun frameScaled(file: File, maxSide: Int): Bitmap? = extractFrame(file, maxSide)

    private fun extractFrame(file: File, maxSide: Int?): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            if (maxSide == null) {
                mmr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } else {
                val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                if (w <= 0 || h <= 0 || (w <= maxSide && h <= maxSide)) {
                    mmr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } else {
                    val scale = maxSide.toFloat() / maxOf(w, h)
                    val tw = (w * scale).toInt().coerceAtLeast(1)
                    val th = (h * scale).toInt().coerceAtLeast(1)
                    mmr.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, tw, th)
                }
            }
        } catch (t: Throwable) {
            null
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }
    }

    fun current(ctx: Context): File? {
        val p = prefs(ctx).getString(KEY_CURRENT, null) ?: return null
        val f = File(p)
        return if (f.exists() && f.length() > 0) f else null
    }

    fun setCurrent(ctx: Context, file: File) {
        prefs(ctx).edit { putString(KEY_CURRENT, file.absolutePath) }
    }

    fun delete(ctx: Context, file: File) {
        if (current(ctx)?.absolutePath == file.absolutePath) {
            prefs(ctx).edit { remove(KEY_CURRENT) }
        }
        file.delete()
    }

    fun mimeOf(file: File): String = when (file.extension.lowercase()) {
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "3gp" -> "video/3gpp"
        "mov" -> "video/quicktime"
        else -> "video/mp4"
    }

    /** 갤러리 앱에서도 보이도록 MediaStore(Movies/VidWall)에 내보낸다. 실패하면 등록도 롤백한다. */
    fun exportToGallery(ctx: Context, file: File): Uri? {
        var item: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "vidwall_${System.currentTimeMillis()}.${file.extension}")
                put(MediaStore.Video.Media.MIME_TYPE, mimeOf(file))
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/VidWall")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            item = ctx.contentResolver.insert(collection, values) ?: return null
            val ok = ctx.contentResolver.openOutputStream(item)?.use { out ->
                file.inputStream().use { it.copyTo(out, 1 shl 16) }
                true
            } ?: false
            if (!ok) {
                ctx.contentResolver.delete(item, null, null)
                return null
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            ctx.contentResolver.update(item, values, null, null)
            item
        } catch (t: Throwable) {
            try { item?.let { ctx.contentResolver.delete(it, null, null) } } catch (_: Throwable) {}
            null
        }
    }


    /**
     * 어떤 화면 비율에서도 가운데를 기준으로 꽉 채우도록(center-crop) 자르고 화면 크기로 키운다.
     * 잠금/홈 정지 배경을 다양한 해상도 기기에서 여백 없이 적용하기 위해 사용.
     */
    fun centerCrop(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        if (targetW <= 0 || targetH <= 0 || src.width <= 0 || src.height <= 0) return src
        val srcRatio = src.width.toFloat() / src.height
        val dstRatio = targetW.toFloat() / targetH
        var cw: Int
        var ch: Int
        if (srcRatio > dstRatio) {
            ch = src.height
            cw = (src.height * dstRatio).toInt().coerceAtLeast(1)
        } else {
            cw = src.width
            ch = (src.width / dstRatio).toInt().coerceAtLeast(1)
        }
        cw = cw.coerceAtMost(src.width)
        ch = ch.coerceAtMost(src.height)
        val x = (src.width - cw) / 2
        val y = (src.height - ch) / 2
        val cropped = Bitmap.createBitmap(src, x, y, cw, ch)
        return if (cw == targetW && ch == targetH) cropped
        else cropped.scale(targetW, targetH, true)
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
