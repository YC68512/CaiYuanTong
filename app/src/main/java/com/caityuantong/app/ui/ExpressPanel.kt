package com.caityuantong.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.caityuantong.app.data.express.ParcelStatus

/**
 * 生活页里的「快递取件」摘要入口：只展示数量概览，点进去是独立快递中心。
 * 详细取件码、通知聚合和官方身份码快捷入口都在 [ExpressCenterScreen]。
 */
@Composable
fun ExpressPanel(ui: ExpressUi, onOpen: () -> Unit) {
    val pending = ui.parcels.count { !it.picked && it.status == ParcelStatus.PENDING_PICKUP && it.pickupCode.isNotBlank() }
    val transit = ui.parcels.count { it.status == ParcelStatus.IN_TRANSIT && !it.picked }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("快递取件", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    "取件码 · 物流通知聚合 · 官方身份码入口",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (pending > 0) {
                Pill("$pending 件待取", Color(0xFFB3631A), Color(0xFFFFF1D6))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton("进入快递中心", Modifier.weight(1f), onClick = onOpen)
        }
        if (transit > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                "$transit 件运输中 · 在快递中心查看最新通知状态",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
