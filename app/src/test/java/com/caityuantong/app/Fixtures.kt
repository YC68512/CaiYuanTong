package com.caityuantong.app

/**
 * 离线测试夹具加载器。
 *
 * 夹具放在 `app/src/test/resources/fixtures/` 下，内容是按解析器契约整理过的脱敏/构造样本，
 * 用来把「官方返回长什么样 → 解析出什么」固定成回归测试。拿到新的真实返回（务必先脱敏：
 * 去掉学号、姓名、Cookie、令牌、订单号等）时，直接替换同名文件再跑测试，就能看出解析是否还匹配。
 */
object Fixtures {
    fun text(name: String): String =
        Fixtures::class.java.classLoader?.getResourceAsStream("fixtures/$name")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("缺少测试夹具 fixtures/$name（应位于 app/src/test/resources/fixtures/）")
}
