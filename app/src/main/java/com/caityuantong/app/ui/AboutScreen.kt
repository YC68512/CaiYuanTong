package com.caityuantong.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.BuildConfig
import com.caityuantong.app.data.personalization.AppIconStyle
import com.caityuantong.app.ui.theme.LauncherIconManager

private const val MIT_LICENSE_TEXT = """MIT License

Copyright (c) 2026 财院通 contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE."""

/** 关于财院通：独立详情页，从「我的 → 关于财院通」点击进入。 */
@Composable
fun AboutScreen(appIcon: AppIconStyle = AppIconStyle.DEFAULT, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var showLicense by remember { mutableStateOf(false) }
    // 保留段落空行，把段内硬换行合成自然段，窄屏下由 Text 自动折行，避免一行被拆成两行
    val licenseDisplay = remember { MIT_LICENSE_TEXT.split("\n\n").joinToString("\n\n") { it.replace('\n', ' ') } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            AppTopBar(
                title = "关于财院通",
                subtitle = "v${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE}",
                onBack = onBack,
            )
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(LauncherIconManager.iconRes(appIcon)),
                            contentDescription = "财院通图标",
                            modifier = Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("财院通", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(2.dp))
                            Text("课表 · 学习 · 生活", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "本地优先、源码开放的校园学习工具。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                SectionCard {
                    Text("数据留存本地", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    AboutBullet("课表缓存、手动新增/修改/删除的课程记录、调课调整、开学日期、提醒设置、个性化、头像、天气缓存、快递记录和学习通待办缓存只保存在本机应用私有目录。手动编辑只改本机课表，不写教务系统；重新同步时会保留手动新增课程、已修改课程和已删除标记。最近一次同步的教务原始课表快照仅存本机，用于在「课表设置 → 本机手动修改」中单门或全部恢复教务默认。")
                    AboutBullet("App 没有自建服务器，不上传账号、密码或个人数据；不接入广告或统计 SDK。")
                    AboutBullet("教务和学习通登录只在官方网页或 App 内完成，不保存密码；卸载 App 后本地数据随之删除。")
                    AboutBullet("联网仅用于获取学校官网公开公告（www.huel.edu.cn）、教务/学习通数据、校园一卡通只读查询（yktwx2.huel.edu.cn）、慧生活798直饮水只读查询（i.ilife798.com）、胖乖生活洗衣房查询，以及用户确认后的支付宝订单创建/支付参数（userapi.qiekj.com；附近洗衣房使用固定郑东校区坐标，不读取手机定位）、支付宝官方 SDK 收银台、郑州天气（Open-Meteo，固定坐标，不获取手机定位）。")
                    AboutBullet("洗衣房查询：用手机号和短信登录胖乖生活（与慧生活798独立账号）；余额、我的洗衣订单、洗衣机空闲状态为只读查询，查询功能不预约、不直接启动、不付款、不取消订单，也不做积分或优惠券任务。当前洗衣进度为只读：仅对官方状态为进行中的订单读取机器名、模式和预计结束时间，在本机按绝对截止时间计算倒计时；生活页在前台且有进行中订单时约每15秒只读核验状态，退到后台或切页暂停，不上传。本机可选的「洗完了」提醒：仅在已有进行中的洗衣且取得官方预计结束时间后，安排后台联网只读核验订单详情，确认官方已完成才通知；本机只保存订单标识的截断哈希、机器/门店/模式名、预计结束时间与重试计数，不保存订单号明文；退出胖乖或令牌失效会清理安排，系统省电可能延后通知。登录令牌用 Android Keystore 的 AES-GCM 密钥加密后仅存本机，下次打开自动恢复；不保存手机号明文、短信验证码、密码或支付凭据，退出登录或令牌失效即清除。")
                    AboutBullet("洗衣房空闲提醒（默认关闭，需你手动开启并授予通知权限）：仅在你指定的一间洗衣房后台约每 15 分钟只读查询一次，出现空闲时本机发通知；门店 ID、名称和提醒状态仅保存在本机，退出胖乖登录或关闭提醒立即取消。系统省电策略可能延后检查。")
                    AboutBullet("洗衣房扫码与 App 内支付宝结算（可选）：仅在你主动点击扫码时申请相机权限并用本机相机识别二维码，不上传相机画面、不后台调用相机。扫码后只读查询机器名称、模式、标价与时长；浏览本身不会下单或扣款。只有你选中模式、点击支付宝结算并在确认框再次确认后，App 才向胖乖创建真实订单并通过支付宝官方 SDK 调起收银台；扣款必须由你本人在支付宝确认，成功后平台可能直接启动机器。财院通不接触支付宝密码、银行卡或支付凭据，不记录支付参数、订单原文或 SDK 原始返回，支付参数/订单标识仅在内存短暂使用。取消或失败只复用同一待支付订单；结果不明时不自动重试下单，需先到官方 App/支付宝账单确认，避免重复扣款。正金额订单只使用支付宝，不提供余额或微信支付；只有官方 SKU 标价为 0 元且创建订单后只读核验官方应付金额确为 0.00 元时，才调用平台针对该笔0元订单的确认接口（不走支付宝、不扣余额）。不预约也不取消订单。待支付订单可从官方订单列表恢复继续同一笔，不会重新下单；0元恢复同样先核验官方金额，正金额恢复只重新获取支付宝参数。")
                    AboutBullet("直饮水只读：用手机号和短信登录慧生活798，图形验证码由你人工输入；只查余额、设备状态和消费账单，不自动签到、不刷积分任务、不启动取水、不充值或支付。登录令牌用 Android Keystore 的 AES-GCM 密钥加密后仅存本机，下次打开自动恢复；不保存手机号明文、短信验证码、密码或支付凭据，退出登录或令牌失效即清除。")
                    AboutBullet("校园公告只读取学校官网公开的「通知公告」「学术信息」列表和原文，不登录校内系统；可逐页加载、搜索，星标收藏的公开公告条目保存在本机，其余展示结果只在本次运行内存中。")
                    AboutBullet("校园百科为本地内置的离线精选词条，不联网、不上传，词条内容整理自学校官网公开信息及 App 功能说明；学校统计与安排以官网最新公布为准。")
                    AboutBullet("校园立体地图为本地离线双校区互动导览：在百度搭子提供的单文件 HTML 原型基础上清理原型文案、补全 49 个地点简介并优化手机端标签布局。页面、底图和交互均在本地离线包内，不联网、不申请定位权限、不调用地图 SDK；收藏/主题/上次校区仅保存在 WebView 本机存储，地图仅作导览示意，非精准测绘或实时导航。")
                    AboutBullet("一卡通由你在学校官方 H5 内自行登录；App 只调用只读接口获取余额、卡状态、消费与充值记录，展示结果只在本次运行内存中。登录令牌用 Android Keystore 的 AES-GCM 密钥加密后仅存本机，后续自动只读刷新；不保存密码或支付密码，退出登录或令牌失效即清除，不调用充值、挂失、改密接口。充值、挂失、解挂等操作不在本 App 内提供，请使用学校官方渠道。")
                    AboutBullet("一卡通完整账单：打开账单页时向学校官方只读流水接口分页查询；加载的账单、搜索/筛选结果、支出/收入汇总只在本次运行内存中计算和显示，不写入本地存储。统计只基于当前已加载的记录，不代表官方完整历史月度账单；全部流水仍以学校官方页面为准。")
                    AboutBullet("校园付款码：仅在学校官方 H5「校园码」页面内实时生成和刷新；App 只在内存中把本机加密会话带入该官方页面，自身不读取、不解析、不生成、不记录二维码或付款条码内容。学校官方页面会在 WebView 本地存储暂存条码刷新缓存，本 App 在进入前和退出时清除该官方站点 WebView 存储。付款码页禁止截屏录屏，退出即销毁页面；如官方要求支付密码或二次验证，只在官方页面完成。")
                    AboutBullet("办事入口：仅提供学校官网公开的官方服务链接，点击后由系统浏览器打开；本 App 不代理登录、不读取或保存这些系统的账号、密码和验证码。")
                }

                SectionCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("开源许可", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(2.dp))
                            Text("MIT License", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "财院通的源代码以 MIT 许可证开源：可以自由使用、复制、修改、合并、发布和分发，请保留版权与许可声明。",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { showLicense = true },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                        ) {
                            Text("查看 MIT 许可证全文", color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(2.dp))
                            Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                SectionCard {
                    Text("第三方开源组件", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    ComponentRow("Kotlin", "Apache License 2.0")
                    ComponentRow("AndroidX · Jetpack Compose", "Apache License 2.0")
                    ComponentRow("OkHttp · Okio", "Apache License 2.0")
                    Spacer(Modifier.height(4.dp))
                    Text("以上组件按各自许可证使用；其版权归对应项目与贡献者所有。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                SectionCard {
                    Text("声明", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "财院通是非官方的学生自建开源项目，与河南财经政法大学及其教务、学习通平台没有隶属或合作关系。学校名称、校徽等标识归学校所有，不在 MIT 许可范围内。",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showLicense) {
        AppAlertDialog(
            onDismissRequest = { showLicense = false },
            title = { AppDialogTitle("MIT License") },
            text = {
                Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                    Text(licenseDisplay, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun AboutBullet(text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ComponentRow(name: String, license: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(license, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
