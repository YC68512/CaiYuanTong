package com.caityuantong.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.ui.theme.Shapes

/**
 * 短信验证码登录对话框（胖乖生活 / 慧生活798 共用）。
 *
 * 只负责表单外观与输入过滤：手机号最多 11 位数字、短信验证码最多 8 位数字。
 * [captcha] 不为 null 时，在「获取短信验证码」之前插入图形验证码区域（界面与刷新逻辑由调用方提供），
 * 传进来的 setter 已经按「字母数字、最多 6 位」过滤。
 * 业务状态（发送中、登录中、提示、错误）全部由调用方传入；这里不碰网络，也不保存任何凭据。
 */
@Composable
fun SmsLoginDialog(
    title: String,
    description: String,
    sendingSms: Boolean,
    smsNotice: String?,
    smsNoticeIsError: Boolean,
    loginError: String?,
    loggingIn: Boolean,
    onSendSms: (phone: String, captcha: String) -> Unit,
    onLogin: (phone: String, sms: String) -> Unit,
    onDismiss: () -> Unit,
    captcha: (@Composable (value: String, onValueChange: (String) -> Unit) -> Unit)? = null,
) {
    var phone by remember { mutableStateOf("") }
    var captchaValue by remember { mutableStateOf("") }
    var sms by remember { mutableStateOf("") }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle(title) },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it.filter(Char::isDigit).take(11) },
                    label = { Text("手机号") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                if (captcha != null) {
                    captcha(captchaValue, { v -> captchaValue = v.filter(Char::isLetterOrDigit).take(6) })
                }
                OutlinedButton(
                    onClick = { onSendSms(phone, captchaValue) }, enabled = !sendingSms,
                    shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (sendingSms) "发送中…" else "获取短信验证码", fontSize = 13.sp)
                }
                smsNotice?.let {
                    Text(it, fontSize = 12.sp, color = if (smsNoticeIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(
                    value = sms, onValueChange = { sms = it.filter(Char::isDigit).take(8) },
                    label = { Text("短信验证码") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                loginError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            AppDialogPrimary(
                if (loggingIn) "登录中…" else "登录并读取",
                enabled = !loggingIn,
                onClick = { onLogin(phone, sms) },
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
