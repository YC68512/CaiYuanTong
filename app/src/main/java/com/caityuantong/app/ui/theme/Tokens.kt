package com.caityuantong.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * 设计令牌（Token）。
 *
 * 目的：把散落在各页面里的「魔法数字」收进一处，先以当前实际数值落位（P0 视觉零变化），
 * 之后调整视觉时只改这里一个值，全部页面同步生效（P1 起的统一化靠它）。
 *
 * 使用约定：
 *  - 页面/卡片外边距用 [Space.page]，卡片内边距用 [Space.cardInner]；
 *  - 卡片用 [Shapes.card]，内嵌控件（输入框/次级按钮/标签块）用 [Shapes.field] 或 [Shapes.tile]；
 *  - 主操作按钮用 [Shapes.button]；
 *  - 可点控件最小点击区不小于 [Control.minTouch]（48dp，无障碍要求）。
 */
object Space {
    /** 2dp：紧凑徽标内缝隙。 */
    val xxs = 2.dp

    /** 4dp。 */
    val xs = 4.dp

    /** 6dp：行内小间隙（标题与副标题之间）。 */
    val gap = 6.dp

    /** 8dp：段落间距、卡片纵向外边距。 */
    val s = 8.dp

    /** 10dp：胶囊/标签内水平留白、图标与文字间距。 */
    val chip = 10.dp

    /** 12dp：区块内间距。 */
    val m = 12.dp

    /** 16dp：页面左右边距、卡片内边距。 */
    val l = 16.dp

    /** 20dp：页头（Header）左右边距。 */
    val xl = 20.dp

    /** 24dp：页面底部留白、大区块间距。 */
    val xxl = 24.dp

    /** 28dp：空态内边距。 */
    val xxxl = 28.dp

    /** 页面左右边距。 */
    val page = l

    /** 页头左右边距（与卡片边距区分，保持视觉呼吸感）。 */
    val pageWide = xl

    /** 卡片内容内边距。 */
    val cardInner = l
}

/** 圆角与形状。 */
object Shapes {
    /** 胶囊：百分比圆角，随高度自适应。 */
    val pill: Shape = RoundedCornerShape(50)

    /** 对话框面板圆角。 */
    val dialog: Shape = RoundedCornerShape(24.dp)

    /** 卡片大圆角。 */
    val card: Shape = RoundedCornerShape(20.dp)

    /** 大块容器（卡片里的大块、图标底、快递/洗衣信息块）。 */
    val panel: Shape = RoundedCornerShape(16.dp)

    /** 主/次按钮圆角。 */
    val button: Shape = RoundedCornerShape(14.dp)

    /** 输入框、提示条、列表行（内嵌控件）圆角。 */
    val field: Shape = RoundedCornerShape(12.dp)

    /** 宫格/列表行圆角。 */
    val tile: Shape = RoundedCornerShape(10.dp)

    /** 小徽标圆角。 */
    val badge: Shape = RoundedCornerShape(8.dp)
}

/**
 * 悬浮胶囊底栏的几何尺寸。
 *
 * 底栏本身与四页底部留白（[Bar.height] + [Bar.bottomGap] + 导航条 + [Bar.breathe]）共用同一组值，
 * 改底栏高度时两处会一起变，不会出现留白算错、最后一张卡片被挡住的情况。
 */
object Bar {
    /** 底栏左右各留的边距。 */
    val sideInset = 16.dp

    /** 胶囊高度。 */
    val height = 58.dp

    /** 离系统导航栏的间距。 */
    val bottomGap = 12.dp

    /** 内容滚到底时，最后一张卡片与底栏之间的呼吸。 */
    val breathe = 8.dp

    /** 背景模糊半径（仅 Android 12+ 生效）。 */
    val blurRadius = 18.dp
}

/** 阴影层级：以「能看出层级、又不抢镜」为准，P1 起统一压低。 */
object Elevation {
    /** 卡片（默认）。 */
    val card = 1.dp

    /** 悬浮底栏。 */
    val bar = 8.dp

    /** 弹层。 */
    val sheet = 6.dp
}

/** 描边粗细。 */
object Stroke {
    /** 发丝描边：卡片、分隔。 */
    val hairline = 1.dp

    /** 强调描边：选中/重点块。 */
    val strong = 1.5.dp
}

/** 控件尺寸。 */
object Control {
    /** 最小可点击区域（无障碍：不小于 48dp）。 */
    val minTouch = 48.dp

    /** 表单控件高度。 */
    val field = 48.dp

    /** 常规按钮高度。 */
    val button = 40.dp

    /** 标签/胶囊高度。 */
    val chip = 28.dp

    /** 图标按钮热点。 */
    val iconButton = 40.dp
}

/** 动效时长（毫秒）与曲率约定，供 animate*AsState / spring 使用。 */
object Motion {
    /** 状态切换、淡入淡出。 */
    const val fast = 140

    /** 展开/折叠、滑块移动。 */
    const val medium = 240

    /** 页面切换。 */
    const val slow = 320
}