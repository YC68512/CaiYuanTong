package com.caityuantong.app.ui

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 未选中态的线框图标；选中时换成 TabItem 里的实心图标。 */
private val OUTLINED_ICONS: Map<String, androidx.compose.ui.graphics.vector.ImageVector> = mapOf(
    "course" to Icons.Outlined.DateRange,
    "study" to Icons.Outlined.Star,
    "life" to Icons.Outlined.Home,
    "me" to Icons.Outlined.Person,
)

/** 底栏尺寸：悬浮胶囊，左右 16dp，高 58dp，离手势条 12dp。 */
private val BarSideInset = 16.dp
private val BarHeight = 58.dp
private val BarBottomGap = 12.dp
private val BarBlurRadius = 18.dp

/**
 * 悬浮玻璃胶囊底栏：
 *  - 左右各 16dp、高 58dp、四角全圆，底部离系统导航栏 12dp；底栏外侧与下方露出页面背景；
 *  - 只在胶囊内部绘制，不铺到屏幕边缘、也不进入系统导航区（避免与系统导航栏背景叠成两层）；
 *  - 玻璃质感 = 背景模糊（Android 12+）+ 0.88 高不透明色膜 + 顶部 2dp 高光；可读性优先；
 *  - 选中项：实心图标 + 主色柔光胶囊；reduceMotion 时全部瞬时。
 */
@Composable
fun CapsuleBottomBar(
    tabs: List<TabItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = false,
    backdrop: GraphicsLayer? = null,
) {
    val dark = isDarkUi()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val shape = RoundedCornerShape(50)
    val density = LocalDensity.current
    val blurPx = with(density) { BarBlurRadius.toPx() }
    // 底栏在窗口中的位置：录制层的坐标以窗口左上角为原点，绘制时要平移回来，否则会显示成屏幕左上角的内容
    var barTopLeft by remember { mutableStateOf(Offset.Zero) }

    // 色膜：浅色 0.88 / 深色 0.86；比设计稿更不透明，保证 11sp 标签在任何内容上都能读清
    val tintAlpha = if (dark) 0.86f else 0.88f
    val tint = MaterialTheme.colorScheme.surface.copy(alpha = tintAlpha)
    val highlight = Color.White.copy(alpha = if (dark) 0.12f else 0.55f)

    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = BarSideInset)
            .padding(bottom = navBottom + BarBottomGap)
            .onGloballyPositioned { coords ->
                val p = coords.positionInWindow()
                barTopLeft = Offset(p.x.toFloat(), p.y.toFloat())
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(BarHeight)
                .shadow(10.dp, shape, clip = false)
                .clip(shape),
        ) {
            // ① 背景模糊：把底栏之下的内容副本模糊后铺在胶囊里（仅 Android 12+）
            if (backdrop != null && Build.VERSION.SDK_INT >= 31) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            renderEffect = RenderEffect
                                .createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                                .asComposeRenderEffect()
                        }
                        .drawBehind {
                            translate(-barTopLeft.x, -barTopLeft.y) { drawLayer(backdrop) }
                        },
                )
            }
            // ② 色膜：高不透明度，压住模糊层保证文字可读
            Box(Modifier.matchParentSize().background(tint))
            // ③ 顶部高光：2dp 渐变白线，玻璃切边的受光
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(0f to highlight, 1f to Color.Transparent),
                            size = Size(size.width, 2.dp.toPx()),
                        )
                    },
            )
            // ④ 前景：选中柔光胶囊 + 四项
            BoxWithConstraints(Modifier.fillMaxWidth().height(BarHeight)) {
                val selectedIndex = tabs.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
                val tabWidth = maxWidth / tabs.size
                val indicatorX by animateDpAsState(
                    targetValue = tabWidth * selectedIndex,
                    animationSpec = if (reduceMotion) snap()
                    else spring(dampingRatio = 0.72f, stiffness = 520f),
                    label = "capsuleIndicatorX",
                )
                // 选中柔光：主色薄染 + 顶部白光，比色膜略亮一点点
                Box(
                    Modifier.offset(x = indicatorX).width(tabWidth).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .padding(horizontal = 8.dp)
                            .fillMaxWidth()
                            .height(42.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.18f else 0.10f),
                                RoundedCornerShape(50),
                            )
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (dark) 0.08f else 0.34f),
                                        Color.Transparent,
                                    ),
                                ),
                                RoundedCornerShape(50),
                            ),
                    )
                }
                Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                    tabs.forEachIndexed { index, item ->
                        val selected = index == selectedIndex
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(
                            targetValue = if (pressed && !reduceMotion) 0.97f else 1f,
                            animationSpec = tween(if (reduceMotion) 0 else 180),
                            label = "tabPress",
                        )
                        // 选中文字：浅色用主色；深色主色对深底对比不足，改用 onSurface 保 4.5:1
                        val tintColor = if (selected) {
                            if (dark) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                                .clickable(interactionSource = interaction, indication = null) { onSelect(item.key) }
                                .semantics {
                                    role = Role.Tab
                                    this.selected = selected
                                    contentDescription = item.label
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = if (selected) item.icon else OUTLINED_ICONS[item.key] ?: item.icon,
                                    contentDescription = null,
                                    tint = tintColor,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    item.label,
                                    color = tintColor,
                                    fontSize = 11.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}