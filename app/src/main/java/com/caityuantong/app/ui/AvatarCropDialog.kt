package com.caityuantong.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import java.util.Locale

private val PreviewSize = 260.dp

/**
 * 头像手动裁剪：圆形预览里拖动位置、双指缩放，或用下方滑杆缩放；确认后按预览范围裁成 256×256 PNG。
 * 预览与最终裁剪使用同一套坐标换算，所见即所得。
 */
@Composable
fun AvatarCropDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onConfirm: (scale: Float, offset: Offset, previewSizePx: Float) -> Unit,
) {
    val density = LocalDensity.current
    val previewPx = with(density) { PreviewSize.toPx() }
    val w = bitmap.width.toFloat()
    val h = bitmap.height.toFloat()
    val baseScale = max(previewPx / w, previewPx / h)
    val baseW = w * baseScale
    val baseH = h * baseScale
    val baseWDp = with(density) { baseW.toDp() }
    val baseHDp = with(density) { baseH.toDp() }

    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }

    fun clamp(candidate: Offset, s: Float): Offset {
        val maxX = ((baseW * s - previewPx) / 2f).coerceAtLeast(0f)
        val maxY = ((baseH * s - previewPx) / 2f).coerceAtLeast(0f)
        return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("调整头像") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(PreviewSize).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .pointerInput(bitmap) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val ns = (scale * zoom).coerceIn(1f, 4f)
                                scale = ns
                                offset = clamp(offset + pan, ns)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(), contentDescription = "头像裁剪预览",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.requiredSize(baseWDp, baseHDp).graphicsLayer {
                            scaleX = scale; scaleY = scale
                            translationX = offset.x; translationY = offset.y
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "拖动调整位置，双指或滑杆缩放",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(String.format(Locale.US, "缩放 %.1f×", scale), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Slider(
                    value = scale,
                    onValueChange = { v ->
                        val ns = v.coerceIn(1f, 4f)
                        scale = ns
                        offset = clamp(offset, ns)
                    },
                    valueRange = 1f..4f,
                    modifier = Modifier.height(36.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { scale = 1f; offset = Offset.Zero }) { Text("重置居中", fontSize = 12.sp) }
                }
            }
        },
        confirmButton = { AppDialogPrimary("保存头像", onClick = { onConfirm(scale, offset, previewPx) }) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
