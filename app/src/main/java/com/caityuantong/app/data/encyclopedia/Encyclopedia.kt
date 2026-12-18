package com.caityuantong.app.data.encyclopedia

enum class EncyclopediaBook(val label: String) { SCHOOL("学校百科"), CAMPUS("校园百科") }

data class EncyclopediaEntry(
    val id: String,
    val book: EncyclopediaBook,
    val category: String,
    val title: String,
    val summary: String,
    val paragraphs: List<String>,
    val keywords: String = "",
    val source: String = "",
)

/**
 * 第一版本地内置精选词条（离线可用）。
 * 学校事实整理自河南财经政法大学官网「学校简介 / 校训校歌」等公开页面（2026-12-17 读取）；
 * 涉及人数、专业数等统计会随学校发展变化，词条内注明依据官网学校简介。
 * 校园生活词条只介绍稳定的片区、书院名称与 App 已真实接入的系统。
 */
object EncyclopediaContent {
    val entries: List<EncyclopediaEntry> = listOf(
        // ---------------- 学校百科 ----------------
        EncyclopediaEntry(
            id = "school-card", book = EncyclopediaBook.SCHOOL, category = "学校概况", title = "学校名片",
            summary = "河南财经政法大学位于河南省郑州市，省属公办全日制普通高等学校。",
            paragraphs = listOf(
                "河南财经政法大学位于河南省郑州市，是省属公办全日制普通高等学校、河南省特色骨干大学、博士学位授予单位。",
                "学校以经济学、管理学、法学为主干学科，兼有文学、理学、工学、艺术学、哲学等学科门类，覆盖本（专）科、硕士、博士和全日制教育、继续教育、国际化办学的多学科、多层次办学体系。",
                "英文校名：Henan University of Economics and Law，常用缩写 HUEL。",
            ),
            keywords = "河南财经政法大学 HUEL 公办 省属 特色骨干 博士 郑州 名片",
            source = "学校官网 · 学校简介（2026-12-17 读取）",
        ),
        EncyclopediaEntry(
            id = "school-motto", book = EncyclopediaBook.SCHOOL, category = "精神文化", title = "校训：博洽通达，弘毅致远",
            summary = "博洽、通达、弘毅、致远，分别讲为学基础、为人情怀、精神品质与成功境界。",
            paragraphs = listOf(
                "校训：博洽通达，弘毅致远。",
                "博洽：学识广博。《后汉书·杜林传》有“京师士大夫，咸推其博洽”，强调所见所闻广博。",
                "通达：通晓豁达。既指学识上知类通达，也指通情达理、通达知礼。",
                "弘毅：宽宏坚毅。取自《论语·泰伯》“士不可以不弘毅，任重而道远”，强调胸怀宽广、意志坚忍。",
                "致远：追求卓越。取意于“非淡泊无以明志，非宁静无以致远”。",
                "四者是一个有机整体：博洽是为学基础，通达是为人情怀，弘毅是精神品质，致远是成功境界。",
            ),
            keywords = "校训 博洽 通达 弘毅 致远 论语 精神",
            source = "学校官网 · 校训校歌",
        ),
        EncyclopediaEntry(
            id = "school-spirit", book = EncyclopediaBook.SCHOOL, category = "精神文化", title = "校风",
            summary = "团结、勤奋、求实、创新。",
            paragraphs = listOf(
                "学校校风：团结、勤奋、求实、创新。",
                "学校简介同时提出秉承“博洽通达、弘毅致远”校训，弘扬“团结、勤奋、求实、创新”校风。",
            ),
            keywords = "校风 团结 勤奋 求实 创新",
            source = "学校官网 · 学校简介",
        ),
        EncyclopediaEntry(
            id = "history-origin", book = EncyclopediaBook.SCHOOL, category = "校史沿革", title = "办学源头：1948 年",
            summary = "办学历史可追溯到 1948 年诞生的郑州市立初级师范学校和豫西行政干部学校。",
            paragraphs = listOf(
                "学校办学历史追溯到 1948 年。",
                "在中原解放的号角声中，诞生了郑州市立初级师范学校和豫西行政干部学校。两校虽几经搬迁、数易校名，始终不忘初心、砥砺前行。",
            ),
            keywords = "历史 1948 源头 郑州市立初级师范学校 豫西行政干部学校",
            source = "学校官网 · 学校简介",
        ),
        EncyclopediaEntry(
            id = "history-timeline", book = EncyclopediaBook.SCHOOL, category = "校史沿革", title = "发展重要节点",
            summary = "1983 河南财经学院、1985 河南省政法管理干部学院，2010 两校合并组建，2024 获博士学位授予单位。",
            paragraphs = listOf(
                "1983 年、1985 年：两校分别发展为河南财经学院和河南省政法管理干部学院。",
                "1984 年：学校开始本科教育。",
                "1993 年：开始硕士研究生教育。",
                "2010 年：两校合并组建河南财经政法大学。",
                "2024 年：获得博士学位授予单位。",
            ),
            keywords = "1983 河南财经学院 1985 政法管理干部学院 1984 本科 1993 硕士 2010 合并 2024 博士",
            source = "学校官网 · 学校简介",
        ),
        EncyclopediaEntry(
            id = "school-campuses", book = EncyclopediaBook.SCHOOL, category = "校园概况", title = "三个校区与地址",
            summary = "郑东校区、文北校区、文南校区，均在河南省郑州市。",
            paragraphs = listOf(
                "郑东校区：中国·河南·郑州市金水东路 180 号。",
                "文北校区：郑州市文化路 80 号。",
                "文南校区：郑州市文化路 90 号。",
                "学校官网介绍现有郑东校区、文北校区和文南校区 3 个校区，占地面积 2000 多亩。",
            ),
            keywords = "校区 地址 郑东 金水东路180 文北 文化路80 文南 文化路90 龙子湖",
            source = "学校官网 · 学校简介及官网页脚地址",
        ),
        EncyclopediaEntry(
            id = "school-disciplines", book = EncyclopediaBook.SCHOOL, category = "教育教学", title = "学科与专业",
            summary = "以经济学、管理学、法学为主干；有农林经济管理和法学两个一级学科博士学位授权点。",
            paragraphs = listOf(
                "学校以经济学、管理学、法学为主干学科，兼有文学、理学、工学、艺术学、哲学等学科门类。",
                "官网学校简介（2026-12-17 读取）列有：农林经济管理和法学两个一级学科博士学位授权点；12 个硕士学位授权一级学科、22 种硕士专业学位授权类别；65 个本科专业，其中 13 个为国家级一流本科专业建设点。",
                "以上数量来自官网学校简介，会随学校发展调整。",
            ),
            keywords = "学科 专业 经济学 管理学 法学 博士 硕士 一流本科专业 农林经济管理",
            source = "学校官网 · 学校简介（2026-12-17 读取）",
        ),
        EncyclopediaEntry(
            id = "school-scale", book = EncyclopediaBook.SCHOOL, category = "学校概况", title = "师生与办学规模",
            summary = "官网学校简介：教职工 2100 余人，全日制本专科生 30000 余人、研究生 3800 余人。",
            paragraphs = listOf(
                "官网学校简介（2026-12-17 读取）：学校现有教职工 2100 余人，其中具有高级职称者 800 余人，具有博士学位者 1000 余人。",
                "全日制在校本专科生 30000 余人、研究生 3800 余人。",
                "学校现有郑东、文北、文南 3 个校区，占地面积 2000 多亩，总建筑面积 110 余万平方米。",
                "以上为动态统计口径，具体以学校最新公布为准。",
            ),
            keywords = "规模 人数 教职工 学生 本科生 研究生 占地面积",
            source = "学校官网 · 学校简介（2026-12-17 读取）",
        ),
        EncyclopediaEntry(
            id = "school-colleges", book = EncyclopediaBook.SCHOOL, category = "人才培养", title = "学部、学院与九大书院",
            summary = "实行书院制改革，成立 9 个书院，覆盖全体学生。",
            paragraphs = listOf(
                "官网学校简介介绍：学校深化书院制改革，成立覆盖全体学生的博洽、通达、弘毅、致远、明理、明法、经世、笃行、明德等 9 个书院，下辖 23 个学生“一站式社区”。",
                "学校成立经济学部、管理学部、法学部和人文艺术学部等 4 个实体学部和 9 个独立建制学院。",
                "书院侧重学生成长与社区育人，学院侧重专业与学科建设；具体归属以学校最新通知为准。",
            ),
            keywords = "学部 学院 书院 博洽 通达 弘毅 致远 明理 明法 经世 笃行 明德 社区",
            source = "学校官网 · 学校简介",
        ),
        EncyclopediaEntry(
            id = "school-library", book = EncyclopediaBook.SCHOOL, category = "校园概况", title = "图书馆资源",
            summary = "官网学校简介：图书馆文献资源总量 1118 万册（种）。",
            paragraphs = listOf(
                "官网学校简介（2026-12-17 读取）：图书馆文献资源总量 1118 万册（种）。",
                "学校还建有省级实验教学示范中心、虚拟仿真实验教学中心等教学资源，具体开放与借阅规则以图书馆最新通知为准。",
            ),
            keywords = "图书馆 藏书 文献 借阅 学习",
            source = "学校官网 · 学校简介（2026-12-17 读取）",
        ),

        // ---------------- 校园百科 ----------------
        EncyclopediaEntry(
            id = "campus-areas", book = EncyclopediaBook.CAMPUS, category = "校园生活", title = "宿舍片区：雅苑、静苑、馨苑、怡苑",
            summary = "郑东校区宿舍片区常被简称为雅苑、静苑、馨苑、怡苑；具体楼栋与书院归属以学校最新安排为准。",
            paragraphs = listOf(
                "郑东校区学生生活区按楼栋划分片区，常见名称为雅苑、静苑、馨苑、怡苑。",
                "雅苑有多栋宿舍楼，弘毅书院、致远书院、明法书院等都与雅苑楼栋相关；不同书院对应不同楼栋和社区。",
                "宿舍片区和书院归属可能随学校安排、年级或调整变化，涉及个人的准确信息以学校迎新、学工或书院通知为准。",
                "本 App 洗衣房的「学院/片区」分组是根据胖乖门店名称识别，并不是学校教务数据。",
            ),
            keywords = "宿舍 雅苑 静苑 馨苑 怡苑 书院 社区 雅一 雅二 雅六",
            source = "整理自学校官网、官方新生服务指南及公开书院介绍；个人归属以最新通知为准",
        ),
        EncyclopediaEntry(
            id = "campus-academy", book = EncyclopediaBook.CAMPUS, category = "校园生活", title = "“书院 + 社区”是什么",
            summary = "学校实行书院制社区化管理：书院负责学生成长服务，宿舍楼作为学生社区。",
            paragraphs = listOf(
                "学校官网学校简介：学校成立覆盖全体学生的 9 个书院，下辖 23 个学生“一站式社区”，构建“大学工 + 书院”育人模式。",
                "简单理解：学院主要对应你的专业学习；书院主要对应你所在的生活社区、成长指导和活动。",
                "书院名称包括：博洽、通达、弘毅、致远、明理、明法、经世、笃行、明德。",
            ),
            keywords = "书院 社区 学院 区别 辅导员 育人 一站式",
            source = "学校官网 · 学校简介",
        ),
        EncyclopediaEntry(
            id = "campus-jwxt", book = EncyclopediaBook.CAMPUS, category = "学习教务", title = "教务系统常用功能怎么区分",
            summary = "课表看上课时间地点；成绩查分数；学业情况查官方 GPA 和学分进度；空闲教室查未排课教室。",
            paragraphs = listOf(
                "课表查询：查本学期课程、周次、节次和教室。本 App 支持按周查看、单双周和多周课程。",
                "成绩查询：查课程成绩、学分、绩点等。教务通常有学生成绩查询和成绩明细查询两个入口，本 App 会兼容两个入口并按学期整理。",
                "学生学业情况查询：看官方平均学分绩点（GPA）、培养方案各类别要求学分/获得学分/未获得学分和计划课程统计。",
                "空闲教室查询：按学期、周次、星期、节次和校区查询没有排课的教室，适合自习；不是“当前实时门锁状态”。",
                "考试信息查询：查当前学期考试安排；本 App 目前只读当前学期，未做历史学期切换。",
            ),
            keywords = "教务 课表 成绩 GPA 绩点 学分进度 学业情况 空闲教室 考试 选课",
            source = "财院通使用说明及正方教务系统页面名称",
        ),
        EncyclopediaEntry(
            id = "campus-schedule", book = EncyclopediaBook.CAMPUS, category = "学习教务", title = "周次、单双周与当前周",
            summary = "教学周从每学期第 1 周算起；同一门课可能只在单周、双周或指定周次上课。",
            paragraphs = listOf(
                "教学周：一个学期通常按第 1 周、第 2 周……连续计数，本 App 的课表与空闲教室查询都按教学周工作。",
                "单双周：如果课程只在单周或双周上，它不会出现在每一周；课表必须结合当前教学周查看。",
                "当前周：本 App 根据你设置的“第 1 周周一”开学日期和系统日期推算当前是第几周；日期设置错误时周次也会错。",
                "调休、节假日和临时调课可能改变实际上课安排，以教务和学院最新通知为准。",
            ),
            keywords = "周次 教学周 单周 双周 开学日期 当前周 调课",
            source = "财院通使用说明",
        ),
        EncyclopediaEntry(
            id = "campus-card", book = EncyclopediaBook.CAMPUS, category = "生活服务", title = "校园一卡通",
            summary = "学校电子卡/一卡通服务由官方「慧新e校」H5 提供；本 App 只读展示余额、状态和流水。",
            paragraphs = listOf(
                "本 App 的「校园一卡通」接入学校官方 H5，由你在官方页面自行登录；App 不保存一卡通密码或支付密码。",
                "可只读查看：校园卡余额、卡状态、近期消费流水和充值记录；卡号只显示尾号。",
                "充值、挂失、改密、消费支付仍须去学校官方渠道办理；本 App 不提供这些写操作。",
                "登录令牌加密保存在本机，后续可自动只读刷新；退出登录或令牌失效即清除。",
            ),
            keywords = "一卡通 校园卡 饭卡 余额 消费 充值 挂失 慧新e校 yktwx2",
            source = "财院通使用说明 · 慧新e校官方服务",
        ),
        EncyclopediaEntry(
            id = "campus-water", book = EncyclopediaBook.CAMPUS, category = "生活服务", title = "慧生活798与水卡账单",
            summary = "慧生活798 是独立生活服务平台，和学校一卡通、胖乖都不是同一账号；本 App 只读查余额、设备和账单。",
            paragraphs = listOf(
                "慧生活798（i.ilife798.com）是第三方生活服务平台。本 App 用你本人手机号+短信登录，图形验证码由你人工输入，不自动识别。",
                "本 App 只读展示：平台钱包余额、常用设备与运行状态、最近水卡消费账单。",
                "平台返回的设备/账单类型取决于你账号绑定的设备。例如你的账号当前返回的是洗浴/热水龙头设备和账单，所以本 App 使用中性的「水卡消费记录」，不把它们冒充直饮水。",
                "不提供自动签到、积分任务、启动取水、充值或支付。",
            ),
            keywords = "慧生活798 直饮水 热水 淋浴 水卡 余额 账单 智慧",
            source = "财院通使用说明 · 慧生活798公开平台",
        ),
        EncyclopediaEntry(
            id = "campus-laundry", book = EncyclopediaBook.CAMPUS, category = "生活服务", title = "胖乖生活与洗衣房",
            summary = "胖乖生活是第三方洗衣服务平台，和慧生活798账号独立；本 App 只读查余额、洗衣订单和空闲洗衣机。",
            paragraphs = listOf(
                "胖乖生活（userapi.qiekj.com）用于学校自助洗衣等设备。本 App 用手机号+短信登录，账号与慧生活798独立。",
                "可只读查看：胖乖账户余额、我的洗衣订单、各洗衣房机器空闲数量与空闲编号。",
                "胖乖订单表混合饮水、洗衣等业务，本 App 只保留洗衣/烘干/脱水/洗鞋类，饮水订单不会混进洗衣房。",
                "洗衣房按雅苑、静苑、馨苑等片区展示，默认按最近一笔洗衣订单识别常用房；页面可见时每 30 秒只读刷新。",
                "本 App 不预约、不启动、不取消、不付款、不领取优惠券或做积分任务；实际洗衣请用胖乖生活官方渠道。",
            ),
            keywords = "胖乖 胖乖生活 洗衣房 洗衣机 烘干 脱水 洗鞋 空闲 预约 付款",
            source = "财院通使用说明 · 胖乖生活公开平台",
        ),
        EncyclopediaEntry(
            id = "campus-xuexitong", book = EncyclopediaBook.CAMPUS, category = "学习工具", title = "学习通（超星）",
            summary = "常用在线学习平台，用于课程作业、考试通知与学习通知；本 App 只读聚合。",
            paragraphs = listOf(
                "学习通是超星提供的在线学习平台，学校部分课程会通过它发布作业、考试或通知。",
                "本 App 只读聚合学习通的作业、考试、学习通知和待处理信息，并区分未完成/已过期与已完成/已结束。",
                "本 App 不代签到、不代交作业、不刷课；如遇平台验证码、登录过期或页面改版，需要你重新登录或等适配。",
            ),
            keywords = "学习通 超星 作业 考试 通知 待办 签到 网课",
            source = "财院通使用说明",
        ),
        EncyclopediaEntry(
            id = "campus-notices", book = EncyclopediaBook.CAMPUS, category = "校园信息", title = "校园公告去哪里看",
            summary = "学校官网有「通知公告」「学术信息」等栏目；本 App 只读聚合这两栏并支持原文、历史翻页、搜索收藏。",
            paragraphs = listOf(
                "学校官网 www.huel.edu.cn 首页有通知公告、学术动态、校园动态等栏目。",
                "「通知公告」偏学校层面的通知、公告、倡议和办事信息；「学术信息」偏讲座、论坛，列表通常包含主讲人、时间、地点。",
                "本 App 只读聚合官网通知公告和学术信息，可在 App 内看原文；支持加载更多历史页、搜索当前已加载公告、星标收藏。",
                "本 App 不登录校内统一身份认证，不保存登录内容；具体安排以学校官方原文为准。",
            ),
            keywords = "公告 通知 学术 讲座 论坛 官网 搜索 收藏 HUEL",
            source = "学校官网 www.huel.edu.cn · 财院通使用说明",
        ),
    )

    fun entriesFor(book: EncyclopediaBook): List<EncyclopediaEntry> = entries.filter { it.book == book }

    fun search(book: EncyclopediaBook, query: String): List<EncyclopediaEntry> {
        val list = entriesFor(book)
        val q = query.trim()
        if (q.isBlank()) return list
        return list.filter { e ->
            e.title.contains(q, ignoreCase = true) || e.summary.contains(q, ignoreCase = true) ||
                e.keywords.contains(q, ignoreCase = true) || e.category.contains(q, ignoreCase = true) ||
                e.paragraphs.any { it.contains(q, ignoreCase = true) }
        }
    }
}
