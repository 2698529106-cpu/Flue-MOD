package com.flue.launcher.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.flue.launcher.ui.theme.LauncherTheme
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 音量下键呼出的七宫快捷菜单。
 *
 * 布局照老师给的图：中间一列三颗（上 / 中 / 下），左右各两颗，落在中间那三颗的两侧，
 * 整体是「六边形 + 圆心」。每颗从屏幕边缘沿自己的方向飞进来，带一点错峰。
 *
 * 只画图标、不写文字：圆屏上七个标签会挤成一圈，反而看不清。
 * 图标直径按屏幕短边的比例算，圆表小屏自动缩小、方表大屏自动放大。
 */
data class QuickMenuItem(
    val icon: ImageVector,
    val label: String,
    /** 给了位图就优先用位图（彩色圆形图标），否则用 [icon] 的 Material 字形。 */
    val imageRes: Int? = null,
    /** 动态图标（例如中心应用绑定的那个应用的图标）。 */
    val iconBitmap: ImageBitmap? = null,
    // 保持在最后：调用点用尾随 lambda 传 onClick，参数顺序不能动。
    val onSelect: () -> Unit,
)

/** 环上六颗 + 圆心一颗。 */
private const val RING_COUNT = 6
/** 图标直径占屏幕短边的比例。 */
private const val ICON_FRACTION = 0.26f
/** 环形半径占屏幕短边的比例。 */
private const val RING_RADIUS_FRACTION = 0.34f
/** Material 字形在按钮内的占比。 */
private const val GLYPH_FRACTION = 0.46f
/**
 * 位图图标略微溢出版心（1.06）：图里那圈圆的直径只有画布的 98%，
 * 正好铺满时边缘会漏出一条按钮底色的白边；多出的一点点由按钮的圆形裁剪吃掉。
 */
private const val IMAGE_ICON_FRACTION = 1.06f

@Composable
fun QuickRadialMenu(
    visible: Boolean,
    items: List<QuickMenuItem>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** 图标直径占屏幕短边的比例（设置里可调，默认 0.26）。 */
    iconFraction: Float = ICON_FRACTION,
    /** 飞入动画时长（ms），设置里可调。 */
    flyDurationMs: Int = 260,
    /**
     * 落位回弹幅度（0..100）。0 = 到位即停；越大过冲越明显，再弹回来。
     * 实现成缩放的欠阻尼 spring：位置照常 tween 到位，缩放冲过头再回落。
     */
    bouncePercent: Int = 55,
    /**
     * 落位外溢（0..100）：到位之后先朝外侧多走一点点，再收回来。
     * 0 = 不外溢；数值越大，外溢距离越明显。
     */
    overshootPercent: Int = 40,
    /** 按钮透明度（0..1），来自「菜单按钮透明度」滑条。 */
    buttonAlpha: Float = 1f,
    /** 打开菜单前截的当前界面（已模糊）—— 菜单背景直接画它，API 27+ 都可用。 */
    backdropBitmap: android.graphics.Bitmap? = null,
) {
    // 退场也要留在组合里动画：visible 变 false 后先沿原路飞回去，再卸载。
    val exitDurationMs = 220
    var mounted by remember(visible) { mutableStateOf(visible) }
    BackHandler(enabled = true) { onDismiss() }
    val style = LauncherTheme.style
    val density = LocalDensity.current
    // 背景压暗与整体淡入淡出
    val backdrop = remember { Animatable(0f) }
    // 点开某一颗时的过渡：那颗放大淡出，其余一起淡出，播完再真正启动应用。
    var launchingIndex by remember { mutableStateOf<Int?>(null) }
    val launchProgress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            backdrop.animateTo(1f, tween(durationMillis = 180, easing = LinearOutSlowInEasing))
        } else {
            backdrop.animateTo(0f, tween(durationMillis = exitDurationMs, easing = FastOutSlowInEasing))
            mounted = false
        }
    }
    LaunchedEffect(launchingIndex) {
        val index = launchingIndex ?: return@LaunchedEffect
        launchProgress.animateTo(1f, tween(durationMillis = 170, easing = LinearOutSlowInEasing))
        items.getOrNull(index)?.onSelect()
        onDismiss()
        launchingIndex = null
        launchProgress.snapTo(0f)
    }

    if (!visible && !mounted) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = backdrop.value }
            // 点空白处收起；点图标由图标自己消费点击。
            .clickable(indication = null, interactionSource = null) { onDismiss() },
    ) {
        // 背景 = 打开前截到的当前界面 + 模糊（低分辨率，内存小）。
        val shot = backdropBitmap
        if (shot != null && !shot.isRecycled) {
            val shotImage = remember(shot) { shot.asImageBitmap() }
            Image(
                bitmap = shotImage,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (shot != null) 0.28f else 0.42f)))
        val halfW = constraints.maxWidth / 2f
        val halfH = constraints.maxHeight / 2f
        val minSide = minOf(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        // 自适应：图标直径 = 短边 × 0.26，环形半径 = 短边 × 0.34
        // （相邻两颗间距 = 环半径，0.26 < 0.34 所以不会互相压住）
        val itemPx = minSide * iconFraction
        val radiusPx = minSide * RING_RADIUS_FRACTION
        val itemDp = with(density) { itemPx.toDp() }

        items.forEachIndexed { index, item ->
            val isCenter = index == RING_COUNT
            val progress = remember(index) { Animatable(0f) }
            val pop = remember(index) { Animatable(0.6f) }
            val overshoot = remember(index) { Animatable(0f) }
            LaunchedEffect(visible, index) {
                // 错峰：先散开再聚拢，落位有先后。
                delay((flyDurationMs / 9f * index).toLong())
                if (!visible) {
                    // 退场：沿原路飞回去（位置由 progress 推导，所以进度回退即可）。
                    if (overshoot.value != 0f) overshoot.snapTo(0f)
                    launch { pop.animateTo(0.6f, tween(durationMillis = exitDurationMs)) }
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = exitDurationMs, easing = LinearOutSlowInEasing),
                    )
                    return@LaunchedEffect
                }
                // 回弹：阻尼越小过冲越大。0% → 阻尼 1.0（不过冲），100% → 0.35（明显弹一下）。
                val damping = 1f - 0.65f * (bouncePercent.coerceIn(0, 100) / 100f)
                launch {
                    pop.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = damping, stiffness = Spring.StiffnessMedium),
                    )
                }
                // 到位之后再往外溢一点点、再收回原位（圆心那颗没有方向，跳过）。
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = flyDurationMs, easing = LinearOutSlowInEasing),
                )
                if (!isCenter && overshootPercent > 0) {
                    overshoot.animateTo(1f, tween(110, easing = LinearOutSlowInEasing))
                    overshoot.animateTo(0f, tween(150, easing = FastOutSlowInEasing))
                }
            }

            val angleDeg = if (isCenter) 0.0 else 90.0 - 60.0 * index
            // 圆心那颗方向必须是 (0,0)，否则会被当成「环上正右方」甩到右边。
            val dirX = if (isCenter) 0f else cos(Math.toRadians(angleDeg)).toFloat()
            val dirY = if (isCenter) 0f else sin(Math.toRadians(angleDeg)).toFloat()

            val centerX = halfW + dirX * radiusPx
            val centerY = halfH - dirY * radiusPx
            // 起点：同一方向上屏幕外 1.9 倍半径处（圆的从下方飞入）。
            val startX = if (isCenter) halfW else halfW + dirX * radiusPx * 1.9f
            val startY = if (isCenter) halfH + radiusPx * 1.6f else halfH - dirY * radiusPx * 1.9f

            val p = progress.value
            // 外溢距离按环半径的 9% 缩放，0..100% 对应 0..9%。
            val overshootPx = radiusPx * 0.09f * (overshootPercent.coerceIn(0, 100) / 100f) * overshoot.value
            val x = startX + (centerX - startX) * p - itemPx / 2f + dirX * overshootPx
            val y = startY + (centerY - startY) * p - itemPx / 2f - dirY * overshootPx

            Box(
                modifier = Modifier
                    .offset { IntOffset(x.toInt(), y.toInt()) }
                    .size(itemDp)
                    .graphicsLayer {
                        val launch = if (launchingIndex == index) launchProgress.value else 0f
                        // 被点中的那颗放大淡出，其余跟着淡出。
                        alpha = p * (1f - launchProgress.value) *
                            buttonAlpha.coerceIn(0f, 1f)
                        val scale = pop.value * (1f + 0.9f * launch)
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(CircleShape)
                    // 位图图标自带整圆底色；给它再铺一层卡片色会在贴边处形成一圈白边。
                    .background(
                        if (item.imageRes != null || item.iconBitmap != null) Color.Transparent
                        else style.cardColor
                    )
                    .clickable(enabled = launchingIndex == null) {
                        // 先播过渡，启动放在 LaunchedEffect 里，动画结束才调 onSelect。
                        launchingIndex = index
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (item.iconBitmap != null) {
                    // 绑定的是第三方应用：图标铺满整个圆钮，四角由 CircleShape 裁掉。
                    Image(
                        bitmap = item.iconBitmap,
                        contentDescription = item.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(itemDp)
                            .clip(CircleShape),
                    )
                } else if (item.imageRes != null) {
                    // 彩色圆图标本身就是一张完整图：铺满按钮，别再叠 Material 字形。
                    Image(
                        painter = painterResource(item.imageRes),
                        contentDescription = item.label,
                        modifier = Modifier.size(with(density) { (itemPx * IMAGE_ICON_FRACTION).toDp() }),
                    )
                } else {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = style.titleColor,
                        modifier = Modifier.size(with(density) { (itemPx * GLYPH_FRACTION).toDp() }),
                    )
                }
            }
        }
    }
}
