package com.flue.launcher.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset as GeometryOffset
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/**
 * 屏幕边缘的极光光效（音量上键呼出，点一下屏幕消失）。
 *
 * 设计要点：
 * - 颜色取蓝 → 紫 → 粉 → 橙的柔和渐变，顺序贴合「极光 / 霓虹」的观感；
 * - 颜色沿边缘静态铺开（**不旋转**：老师要求光带不转，只做明暗呼吸）；
 * - **出现**：整圈先以「原先 3 倍厚度」的光条亮起，随后外层逐渐消散、厚度收回
 *   正常（2300ms —— 从呼出到完全落定）；
 * - **消失**：沿原路收回到屏幕右侧、距顶部约七分之一处的那一点（圆心扇形裁剪，
 *   张角从 360° 收到 0°）；
 * - 叠了四层描边，从外面很宽很淡的一层到里面很细很亮的一层，模拟「发光的薄雾」
 *   贴着边框，而不是一条硬线；
 * - 呼吸：整体透明度在 0.35~1.0 之间来回，2.4 秒一次；
 * - **不拦截触摸**：手势从 Initial 通道旁听，不 consume 事件，所以底下的滚动、点击
 *   都照常工作，只有"快速点一下"才会把光效关掉。
 */
@Composable
fun EdgeGlowOverlay(
    visible: Boolean,
    cornerRadiusDp: Float,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** 手写识别完成后回调**候选字母（按匹配度排序）**；没认出来不回调。 */
    onLetter: (List<Char>) -> Unit = {},
) {
    var mounted by remember(visible) { mutableStateOf(visible) }
    // 手写轨迹：每条笔画是一串屏幕坐标点。
    val strokes = remember { mutableStateListOf<MutableList<GeometryOffset>>() }
    var strokeVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(strokeVersion) {
        if (strokes.isEmpty()) return@LaunchedEffect
        // 停笔 520ms 才判定，避免把连笔拆成两个字母。
        delay(520)
        val candidates = HandwritingRecognizer.ranked(
            strokes.map { stroke -> stroke.map { HandwritingPoint(it.x, it.y) } }
        ).map { it.letter }
        strokes.clear()
        if (candidates.isNotEmpty()) onLetter(candidates)
    }
    // reveal 只用于退场（从原点看到的扇形收回）；settle 用于出场。
    val reveal = remember { Animatable(0f) }
    /**
     * 出场进度：0 = 刚亮起（厚度 3 倍、外层满亮）；1 = 收敛完成（正常厚度、外层消散）。
     */
    val settle = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            // 出场不再沿边缘铺开：整圈先以 3 倍厚度亮起，再让外层消散回到正常厚度。
            reveal.snapTo(1f)
            settle.snapTo(0f)
            settle.animateTo(1f, tween(durationMillis = 2300, easing = FastOutSlowInEasing))
        } else {
            settle.snapTo(1f)
            reveal.animateTo(0f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
            mounted = false
        }
    }
    if (!visible && !mounted) return

    val transition = rememberInfiniteTransition(label = "edge_glow")
    val breath by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "edge_glow_breath",
    )

    // 蓝、紫、粉、橙 —— 首尾也接回蓝，扫掠渐变不会有硬边界。
    val aurora = remember {
        listOf(
            Color(0xFF4DA3FF),
            Color(0xFF7C5CFF),
            Color(0xFFB86BFF),
            Color(0xFFFF6FB5),
            Color(0xFFFFA24D),
            Color(0xFF4DA3FF),
        )
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                // 手写：把拖拽画成笔画。抬手后交给识别器。
                detectDragGestures(
                    onDragStart = { offset ->
                        strokes += mutableListOf(offset)
                    },
                    onDrag = { change, _ ->
                        strokes.lastOrNull()?.add(change.position)
                        change.consume()
                    },
                    onDragEnd = { strokeVersion++ },
                    onDragCancel = {
                        strokes.clear()
                        strokeVersion++
                    },
                )
            }
            .pointerInput(Unit) {
                // 旁听点击：不消费任何事件，底下的滚动/点击照常工作。
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val down = downEvent.changes.firstOrNull { it.pressed } ?: continue
                        val startedAt = System.currentTimeMillis()
                        val startedAtPosition = down.position
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                val elapsed = System.currentTimeMillis() - startedAt
                                val moved = (change.position - startedAtPosition).getDistance()
                                if (elapsed < 350L && moved < 24f) onDismiss()
                                break
                            }
                        }
                    }
                }
            },
    ) {
        val glowAlpha = breath
        if (glowAlpha <= 0.001f) return@Canvas

        val minSide = min(size.width, size.height)
        val inset = 1.5.dp.toPx()
        // 只沿着屏幕的圆角画（不是整圆）：半径取设置的圆角值，并夹到短边一半内。
        val radiusPx = cornerRadiusDp.dp.toPx().coerceIn(0f, minSide / 2f - inset)
        val center = Offset(size.width / 2f, size.height / 2f)
        val strokeSize = Size(size.width - inset * 2f, size.height - inset * 2f)
        val topLeft = Offset(inset, inset)

        // 出现原点：右侧、距顶部约七分之一处。屏幕坐标 y 向下，atan2 直接给出角度。
        val originDeg = Math.toDegrees(
            atan2(
                size.height / 7f - size.height / 2f,
                size.width / 2f,
            ).toDouble(),
        ).toFloat()

        // 由外到内：宽而淡的光雾 → 细而亮的芯。
        // 第三项标记「外层」：出场时先满亮、随 settle 消散。
        val layers = listOf(
            Triple(26f, 0.10f, true),
            Triple(18f, 0.16f, true),
            Triple(11f, 0.30f, false),
            Triple(5f, 0.80f, false),
        )
        val dissolve = (1f - settle.value).coerceIn(0f, 1f)
        val thickness = 1f + 2f * dissolve

        fun drawGlow() {
            layers.forEach { (widthDp, alpha, outer) ->
                val layerAlpha = if (outer) alpha * dissolve else alpha
                if (layerAlpha <= 0.001f) return@forEach
                val brush = Brush.sweepGradient(
                    colors = aurora.map { it.copy(alpha = it.alpha * layerAlpha * glowAlpha) },
                    center = center,
                )
                drawRoundRect(
                    brush = brush,
                    topLeft = topLeft,
                    size = strokeSize,
                    cornerRadius = CornerRadius(radiusPx),
                    style = Stroke(width = widthDp.dp.toPx() * thickness),
                )
            }
        }

        // 手写痕迹：和光带同一套配色。
        if (strokes.isNotEmpty()) {
            strokes.forEach { stroke ->
                if (stroke.size < 2) return@forEach
                val minX = stroke.minOf { it.x }
                val maxX = stroke.maxOf { it.x }
                val minY = stroke.minOf { it.y }
                val maxY = stroke.maxOf { it.y }
                val path = Path().apply {
                    moveTo(stroke.first().x, stroke.first().y)
                    for (index in 1 until stroke.size) lineTo(stroke[index].x, stroke[index].y)
                }
                drawPath(
                    path = path,
                    brush = Brush.linearGradient(
                        colors = aurora.map { it.copy(alpha = 0.95f) },
                        start = Offset(minX, minY),
                        end = Offset(maxX, maxY),
                    ),
                    style = Stroke(
                        width = 5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }

        val sweep = 360f * reveal.value
        if (sweep > 0.5f && sweep < 359.5f) {
            // 扇形裁剪：只露出从原点到当前张角的那一段，张角随 reveal 涨/收。
            val r = hypot(size.width, size.height)
            val wedge = Path().apply {
                moveTo(center.x, center.y)
                arcTo(
                    Rect(center.x - r, center.y - r, center.x + r, center.y + r),
                    startAngleDegrees = originDeg,
                    sweepAngleDegrees = sweep,
                    forceMoveTo = false,
                )
                close()
            }
            clipPath(wedge) { drawGlow() }
        } else {
            drawGlow()
        }
    }
}
