package com.caityuantong.app.data.office

/** 学校官网公开的服务入口。只收录 huel.edu.cn 官方域名，不在 App 内代理登录。 */
data class OfficialService(
    val id: String,
    val category: String,
    val title: String,
    val description: String,
    val url: String,
) {
    val host: String get() = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
}

object OfficialServices {
    val categories = listOf("办事服务", "学习教务", "校园账号")

    val entries: List<OfficialService> = listOf(
        OfficialService(
            "ehall", "办事服务", "网上办事大厅",
            "学校统一身份认证入口，办理线上业务", "https://cas.huel.edu.cn/cas/login",
        ),
        OfficialService(
            "personal-center", "办事服务", "个人服务中心",
            "个人事务与综合服务入口", "https://info.huel.edu.cn/zfca/login",
        ),
        OfficialService(
            "feedback", "办事服务", "接诉即办",
            "校园诉求与建议反馈平台", "https://jsjb.huel.edu.cn/service/cas?type=pc",
        ),
        OfficialService(
            "information", "办事服务", "信息公开",
            "学校公开信息与校务公开", "https://xxgk.huel.edu.cn/",
        ),
        OfficialService(
            "oa", "办事服务", "协同办公系统",
            "学校协同办公入口（主要面向教职工）", "https://oa.huel.edu.cn/",
        ),
        OfficialService(
            "jwxt", "学习教务", "教务管理系统",
            "课表、成绩、选课等教务服务", "https://xk.huel.edu.cn/jwglxt/xtgl/login_slogin.html",
        ),
        OfficialService(
            "calendar", "学习教务", "校历",
            "查看学校教学日历与时间安排", "https://jw.huel.edu.cn/xxnl.htm",
        ),
        OfficialService(
            "library", "学习教务", "图书馆",
            "馆藏书目、电子资源与借阅服务", "https://lib.huel.edu.cn/",
        ),
        OfficialService(
            "teaching-quality", "学习教务", "教学质量管理平台",
            "教学评价与质量管理", "https://jxpj.huel.edu.cn/",
        ),
        OfficialService(
            "research", "学习教务", "科研管理系统",
            "科研项目与成果管理（主要面向教师和科研人员）", "https://kyfzbkyglxt.huel.edu.cn/userAction!to_login.action",
        ),
        OfficialService(
            "student-affairs", "校园账号", "学工系统",
            "学生工作相关事务入口", "https://xsxt.huel.edu.cn/login",
        ),
        OfficialService(
            "mail", "校园账号", "电子邮件",
            "学校官方邮箱", "https://mail.huel.edu.cn/",
        ),
    )

    fun byCategory(): List<Pair<String, List<OfficialService>>> =
        categories.map { c -> c to entries.filter { it.category == c } }.filter { it.second.isNotEmpty() }
}
