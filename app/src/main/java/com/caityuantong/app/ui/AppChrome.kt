package com.caityuantong.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.caityuantong.app.ui.theme.Shapes
import com.caityuantong.app.ui.theme.Space

/**
 * 全 App 对话框的统一外壳（本轮"浮层一致性"）。
 *
 * 只统一外观，不改任何文案、按钮顺序含义与校验逻辑：
 *  - 面板：实色 surface、24dp 圆角、1dp 轻描边、轻阴影；不加高光、不做半透明；
 *  - 标题：统一 [AppDialogTitle]（titleMedium / SemiBold / onSurface，左对齐）；
 *  - 正文：调用方传入，保持原内容；统一 onSurface 文本色；
 *  - 按钮：由调用方按 [AppDialogPrimary]（主操作实心主色）与 TextButton（次要操作）组合。
 */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = DialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 0.dp,
    )
}

/** 对话框圆角：全 App 统一 24dp。 */
private val DialogShape = RoundedCornerShape(24.dp)

/** 统一的对话框标题：一套字号字重，左对齐。 */
@Composable
fun AppDialogTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** 对话框主操作：实心主色按钮；危险操作才用 error 实心。 */
@Composable
fun AppDialogPrimary(
    text: String,
    onClick: () -> Unit,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    if (danger) {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = Shapes.button,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) { Text(text) }
    } else {
        Button(onClick = onClick, enabled = enabled, shape = Shapes.button) { Text(text) }
    }
}

/**
 * 二级页统一返回栏：56dp 高，返回箭头 48dp 热区，标题单行省略，右侧操作统一走 [actions]。
 * 保留可选副标题（原页面的说明/版本信息），仍压在 56dp 内；没有操作就不传 [actions]。
 */
@Composable
fun AppTopBar(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    backDescription: String = "返回",
    backEnabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, enabled = backEnabled, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = backDescription,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

/** 统一输入框圆角（对话框内输入区也用这一档，与全局 Shapes.field 一致）。 */
val AppFieldShape = Shapes.field

/** 统一输入框最小高度（48dp，和 Control.minTouch 一致）。 */
val AppFieldMinHeight = 48.dp