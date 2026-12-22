# 财院通

面向河南财经政法大学的非官方 Android 校园助手，使用 Kotlin、Jetpack Compose 与 Material 3 开发。

> **非官方声明**：本项目是个人学习与自用项目，与学校及任何校园服务、洗衣服务、支付机构均无隶属或授权关系。课表、成绩、公告、一卡通、洗衣等服务的数据和接口来自对应官方页面或服务，可能随对方调整而失效。请遵守相关服务条款，合理使用，不要用于批量请求、商业转售或其他不当用途。

## 功能

### 学业与课表

- 教务课表同步，支持手动新增、修改、删除课程。
- 手动修改保存在本机；重新同步教务后仍保留手动新增、修改和删除标记。
- 可在「课表设置 → 本机手动修改」查看并单门或全部恢复教务默认。
- 成绩、官方 GPA、学分进度、考试安排、空闲教室查询。成绩、考试和课表仍由用户手动读取；空闲教室在保存过教务网页会话后，进入页面或调整查询条件时自动刷新（30 分钟内不重复拉取），所有网络类型均可触发。
- 学习通只读聚合：作业、考试、通知。登录 Cookie 使用 Android Keystore 加密保存在本机；后台约每 2 小时自动刷新，App 回到前台时距上次成功超过 90 分钟补读一次；手动读取会重置下次判断，触发频率限制/安全验证后暂停后台刷新 6 小时。不会因为出现新作业、通知或成绩而发送提醒。
- 调课通知识别与课表调整，最终由用户确认后才写入本机。

### 校园信息与生活

- 校园公告：分页、搜索、收藏、正文阅读。
- 校园百科、双校区离线地图、办事入口。
- 快递中心：用户主动授予通知使用权后，在本地聚合菜鸟、拼多多、京东、顺丰以及微信「物流助手」的快递通知，展示取件码、运单号、驿站和最新状态；不查询完整物流轨迹。淘宝、拼多多的驿站身份码提供官方 App 快捷入口，动态身份码由官方 App 生成和展示，本应用不读取、不保存。
- 天气与校园钱包摘要。
- 一卡通：只读余额、流水、账单分页筛选统计，以及学校官方付款码页面。**不提供充值和挂失入口**。
- 郑东校区学生宿舍电费：复用一卡通只读会话，在生活页一卡通卡片上显示当前绑定的房间（空调或照明，以官方当前绑定为准）及剩余电量；本机保存最近一次房间与余额。卡片上的「切换」按钮可在财院通内打开官方电费页面调整绑定房间；该页面在财院通内隐藏官方「立即缴费/确认缴费/立即支付」按钮并拦截其点击，仅保留房间调整、余额与账单查看。财院通自身也不提供缴费、金额或订单调用。
- 洗衣房：只读空闲看板、空闲提醒、扫码识机与模式价格、0 元自洁确认、支付宝官方收银台支付、待支付订单恢复、进行中订单倒计时、后台洗完成提醒及通知直达。

### 界面

- 原生 Material 3，支持浅色/深色、多套配色与个性化背景。
- 悬浮液态玻璃底部导航：Android 12 及以上使用真实背景模糊，低版本退化为高不透明度色膜。
- 内容卡片保持统一实色底，优先保证正文可读性；对话框与二级页顶栏使用共享样式。

## 隐私与安全

- 仓库不包含任何真实账号、密码、Cookie、支付凭据、签名密钥或用户数据。
- 不内置自建服务器，不接入广告或统计 SDK；功能请求直接发往对应官方服务。
- 教务、学习通、一卡通等登录在对应官方页面内完成；本机保存的凭据/会话使用 Android Keystore 加密，不保存明文密码。
- 一卡通相关功能只读，不提供官方充值与挂失；付款码由学校官方页面实时生成，App 不读取、不保存二维码。郑东宿舍电费只调用官方 GET 余额接口读取当前绑定房间（空调或照明）的剩余电量，不调用缴费、金额、订单或绑定接口。
- 洗衣支付通过支付宝官方 SDK 调起收银台，由用户本人核对并付款；App 不接触支付密码或银行卡信息。
- 快递取件仅在用户授权通知使用权后本地读取和解析，不上传通知；微信仅过滤标题或正文包含「物流助手」的快递服务通知，不读取普通聊天。身份码快捷入口只尝试打开淘宝、拼多多官方 App，不读取或保存动态身份码。
- 上课与洗衣提醒默认关闭或需用户主动开启，并按系统权限规则申请通知、精确闹钟等权限。
- 卸载或清除应用数据会删除本机会话、缓存、手动课表修改与提醒设置。

提交 Issue 或日志前，请先移除学号、姓名、手机号、验证码、Cookie、Token、订单号、支付信息等敏感内容。

## 技术栈

- Kotlin 2.1.0
- Android Gradle Plugin 8.13.2 / Gradle 8.13
- Jetpack Compose（BOM 2024.12.01）、Material 3
- OkHttp 4.12.0、AndroidX WorkManager
- ZXing Android Embedded（本地扫码）
- 支付宝官方 Android SDK（官方收银台）

Android 配置：`applicationId com.caityuantong.app`，`minSdk 26`，`targetSdk 36`，`compileSdk 36`。当前版本为 `0.41.0`（versionCode 85）。

## 构建

环境要求：Android Studio、JDK 17、Android SDK Platform 36。

```powershell
# Windows
.\gradlew.bat :app:assembleDebug
```

```bash
# macOS / Linux
./gradlew :app:assembleDebug
```

调试包输出到 `app/build/outputs/apk/debug/app-debug.apk`。也可以直接用 Android Studio 打开仓库根目录，等待 Gradle 同步完成后运行 `app`。

单元测试源码位于 `app/src/test/java/com/caityuantong/app/UnitTests.kt`，覆盖课表周次、成绩计算、调课调整、通知解析、洗衣房相关纯逻辑等 78 项 JVM 测试。官方返回的解析样本放在 `app/src/test/resources/fixtures/`，改解析器或对方改版时能直接看出差异。

```powershell
# Windows：一键运行（仓库路径含中文时自动处理 Gradle @argfile 编码问题）
pwsh tools/test.ps1
```

```bash
# macOS / Linux
./gradlew :app:testDebugUnitTest
```

正式发布包使用维护者自己的签名密钥。密钥、密码和 `keystore.properties` 不应提交到仓库。

维护者本机可把签名配置放在仓库外，默认读取：

```text
%USERPROFILE%\.android\keystores\caiyuantong-release\keystore.properties
```

也可以用环境变量 `CAITYUANTONG_KEYSTORE_PROPERTIES` 指向其他位置。配置文件包含 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`、`storeType`。存在配置时 `:app:assembleRelease` 会产出已签名的 `app-release.apk`；没有配置时仍可正常构建 debug 包，release 输出则为未签名包，方便贡献者参与开发而无需持有发布密钥。

## 项目结构

```text
app/src/main/java/com/caityuantong/app/
├── data/          # 教务、成绩、公告、一卡通、洗衣、快递、个性化等数据与解析逻辑
├── reminder/      # 上课提醒与系统事件恢复
├── ui/            # Compose 页面、共享组件与主题
└── MainActivity.kt
app/src/main/assets/   # 离线地图等本地资源
app/src/test/          # JVM 单元测试
docs/                  # 静态官网（index.html / styles.css / script.js，可直接用于 GitHub Pages）
```

官网下载按钮指向 CNB 制品库直链，仓库不存放 APK 二进制（沿用「归档 APK 不入库」的规则）。

## 参与贡献

欢迎提交 Issue 和 Pull Request。请保持改动聚焦，不要提交真实账号信息、Cookie、支付凭据、签名文件或含个人信息的日志与截图。

## 许可证与第三方组件

本项目自有代码采用 [MIT License](LICENSE)。第三方依赖、SDK、学校名称与标识等分别归其权利人所有，并适用各自的许可或使用条款；MIT 许可证不覆盖第三方组件。
