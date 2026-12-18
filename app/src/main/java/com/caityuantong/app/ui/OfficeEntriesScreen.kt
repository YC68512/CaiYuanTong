package com.caityuantong.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.data.office.OfficialService
import com.caityuantong.app.data.office.OfficialServices

/** 生活页「办事入口」：学校官网公开服务链接目录，点击后用系统浏览器打开官方页面。 */
@Composable
fun OfficeEntriesEntryCard(onOpen: () -> Unit) {
    SectionCard {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpen).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("办事入口", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    "学校官方服务 · 常用系统直达",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("查看全部 ›", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun OfficeEntriesScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = "办事入口",
                subtitle = "学校官方公开链接 · 系统浏览器打开",
                backDescription = "返回生活",
                onBack = onBack,
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
                item(key = "office-disclaimer") {
                    Box(Modifier.padding(horizontal = 0.dp)) {
                        NoticeBox(
                            "以下均为学校官网公开的服务入口。点击后将在系统浏览器打开官方页面；账号、密码和验证码只在学校官方页面输入，本 App 不代理登录、不保存任何凭据。",
                            MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer, compact = true,
                        )
                    }
                }
                for ((category, services) in OfficialServices.byCategory()) {
                    item(key = "header-$category") {
                        Text(
                            category, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp),
                        )
                    }
                    items(services, key = { it.id }) { service ->
                        OfficialServiceRow(service) { openOfficialService(ctx, service) }
                    }
                }
                item(key = "office-footer") {
                    Text(
                        "各系统的开放对象、登录方式和办理时间以学校官方通知为准。",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OfficialServiceRow(service: OfficialService, onClick: () -> Unit) {
    SectionCard {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(service.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(service.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(service.host, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Text("打开 ›", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun openOfficialService(ctx: Context, service: OfficialService) {
    val uri = runCatching { Uri.parse(service.url) }.getOrNull()
    val host = uri?.host.orEmpty()
    if (uri == null || !(host == "huel.edu.cn" || host.endsWith(".huel.edu.cn", ignoreCase = true))) {
        Toast.makeText(ctx, "该链接不是学校官方地址，已拦截", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        ctx.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(ctx, "没有可用的系统浏览器，请先在系统里安装或启用浏览器", Toast.LENGTH_SHORT).show()
    }
}
