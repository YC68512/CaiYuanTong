package com.caityuantong.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** 相册头像的本地文件工具：读取→手动裁剪→缩小保存在应用私有目录，不上传。 */
private const val CUSTOM_AVATAR_NAME = "avatar_custom.png"

fun customAvatarFile(ctx: Context): File = File(ctx.applicationContext.filesDir, CUSTOM_AVATAR_NAME)

fun loadCustomAvatar(ctx: Context): ImageBitmap? = try {
    val f = customAvatarFile(ctx)
    if (!f.exists() || f.length() <= 0L) null else BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
} catch (_: Exception) { null }

/** 从系统选择器返回的 Uri 读取图片，长边采样到约 768px 用于裁剪预览（不直接写盘）。 */
fun loadAvatarSource(ctx: Context, uri: Uri): Bitmap? {
    return try {
        val resolver = ctx.applicationContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 768) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (_: Exception) { null }
}

/**
 * 按预览区的缩放/位移把原图裁成正方形（256×256 PNG）写入应用私有目录。
 *
 * @param previewSizePx 预览方框边长（像素，与用户双指/拖动时使用的坐标系一致）
 * @param scale 用户额外放大的倍数（>=1，图片按 cover 方式先填满方框）
 * @param offsetX/offsetY 用户拖动位移（像素）
 */
fun cropAvatarToFile(
    ctx: Context, bitmap: Bitmap, previewSizePx: Float, scale: Float, offsetX: Float, offsetY: Float,
    outputSize: Int = 256,
): Boolean {
    val app = ctx.applicationContext
    return try {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0 || previewSizePx <= 0f) return false
        val s = scale.coerceIn(1f, 4f)
        // 预览里图片先按 center-crop 填满方框，再叠用户缩放和位移
        val baseScale = max(previewSizePx / w, previewSizePx / h)
        val drawnW = w * baseScale * s
        val drawnH = h * baseScale * s
        val maxDx = ((drawnW - previewSizePx) / 2f).coerceAtLeast(0f)
        val maxDy = ((drawnH - previewSizePx) / 2f).coerceAtLeast(0f)
        val dx = offsetX.coerceIn(-maxDx, maxDx)
        val dy = offsetY.coerceIn(-maxDy, maxDy)
        val imageLeft = previewSizePx / 2f - drawnW / 2f + dx
        val imageTop = previewSizePx / 2f - drawnH / 2f + dy
        val srcLeftF = (-imageLeft / drawnW * w).coerceIn(0f, (w - 1).toFloat())
        val srcTopF = (-imageTop / drawnH * h).coerceIn(0f, (h - 1).toFloat())
        val srcSizeF = previewSizePx / drawnW * w
        val left = srcLeftF.roundToInt().coerceIn(0, w - 1)
        val top = srcTopF.roundToInt().coerceIn(0, h - 1)
        var size = srcSizeF.roundToInt().coerceAtLeast(1)
        size = minOf(size, w - left, h - top)
        if (size <= 0) return false
        val cropped = Bitmap.createBitmap(bitmap, left, top, size, size)
        val scaled = if (size != outputSize) Bitmap.createScaledBitmap(cropped, outputSize, outputSize, true) else cropped
        val dst = customAvatarFile(app)
        val tmp = File(app.filesDir, "avatar_custom.tmp")
        val ok: Boolean
        try {
            FileOutputStream(tmp).use { out -> ok = scaled.compress(Bitmap.CompressFormat.PNG, 100, out) }
        } finally {
            if (scaled !== cropped) scaled.recycle()
            cropped.recycle()
        }
        if (!ok || tmp.length() <= 0L) { tmp.delete(); return false }
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) { tmp.delete(); return false }
        dst.length() > 0L
    } catch (_: Exception) { false }
}
