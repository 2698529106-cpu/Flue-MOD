package com.flue.launcher.ui.lock

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.flue.launcher.R
import com.flue.launcher.ui.theme.LauncherTheme
import kotlin.math.abs
import kotlin.math.hypot

/** 锁屏密码类型。枚举名是持久化值，别改名。 */
enum class LockType { PIN, PATTERN }

/** 数字密码固定 4 位。 */
const val LOCK_PIN_LENGTH = 4

/**
 * 锁屏界面：盖住整个桌面，未解锁前吞掉所有点击。
 *
 * 两种形态共用一套观感（圆形按键、主题色、错误时抖一下并清空）：
 * - [LockType.PIN]：4 位数字键盘；
 * - [LockType.PATTERN]：3×3 九宫格连线，至少连 4 个点。
 *
 * 校验逻辑放在调用方（ViewModel），这里只负责收集并回调明文。
 */
@Composable
fun LockOverlay(
    visible: Boolean,
    type: LockType,
    errorPulse: Boolean,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LauncherTheme.style
    // 解锁成功后不立刻消失：先播一段「消散」（淡出 + 轻微放大），再卸载。
    var mounted by remember(visible) { mutableStateOf(visible) }
    val presence = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            presence.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        } else if (mounted) {
            presence.animateTo(0f, tween(durationMillis = 1200, easing = LinearOutSlowInEasing))
            mounted = false
        }
    }
    if (!mounted) return
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorPulse) {
        if (errorPulse) {
            shake.snapTo(0f)
            shake.animateTo(1f, tween(durationMillis = 260))
            shake.animateTo(0f, tween(durationMillis = 200))
        }
    }
    val offsetX = if (errorPulse) (shake.value * 12f * (1f - shake.value) * 4f) * -1f else 0f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(style.screenBackground)
            // 锁屏期间吞掉所有触摸，避免误触到下面的桌面。
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            }
            .padding(horizontal = 10.dp)
            .graphicsLayer {
                // 解锁成功后用 1.2 秒慢慢变浅消失（进场则是快速淡入）。
                alpha = presence.value
            },
        contentAlignment = Alignment.Center,
    ) {
        // 键盘 / 九宫格按可用高度分配，屏幕越大按键越大；
        // 整张卡片再夹一道 heightIn，保证永远不超出屏幕可视范围（圆屏四角会被弧切）。
        //
        // 410×480 这类「竖长方形」屏幕上，可用宽度远大于按高度算出来的键盘宽度，
        // 只给 66% 高度会让键盘缩在中间、两边空一大片。这类屏把可用高度放宽到 80%，
        // 按键就由高度主导长到把宽度也吃满。
        val cardPadding = 26.dp
        val isTallScreen = maxHeight > maxWidth * 1.12f
        val padRatio = if (isTallScreen) 0.80f else 0.66f
        val padHeight = minOf(
            maxHeight * padRatio,
            (maxHeight - cardPadding * 2f).coerceAtLeast(80.dp),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                // 跟随设置里的界面风格：卡片底色 + 卡片圆角 + 主题文字色。
                .clip(style.cardShape)
                .background(style.cardColor.copy(alpha = 0.94f))
                .padding(
                    horizontal = if (isTallScreen) 6.dp else 8.dp,
                    vertical = if (isTallScreen) 6.dp else 10.dp,
                ),
        ) {
            Text(
                text = stringResource(
                    if (errorPulse) R.string.lock_wrong_password else R.string.lock_enter_password
                ),
                color = if (errorPulse) Color(0xFFFF6B6B) else style.titleColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Box(modifier = Modifier.fillMaxWidth()) {
                when (type) {
                    LockType.PIN -> PinPad(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(padHeight)
                            .padding(start = offsetX.dp),
                        onSubmit = onSubmit,
                    )
                    LockType.PATTERN -> PatternPad(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(padHeight),
                        onSubmit = onSubmit,
                    )
                }
            }
        }
    }
}

/**
 * 数字键盘：4 位自动提交，输错由调用方清空。
 */
@Composable
fun PinPad(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LauncherTheme.style
    var input by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    LaunchedEffect(input) {
        if (input.length == LOCK_PIN_LENGTH && !submitted) {
            submitted = true
            onSubmit(input)
        }
    }

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        // 按键尺寸跟着可用空间走：横向 3 列 + 两道间距，纵向 4 行 + 指示点那一行。
        val gap = maxWidth * 0.045f
        val dotsHeight = maxWidth * 0.10f
        val byWidth = (maxWidth - gap * 2f) / 3f
        val byHeight = (maxHeight - dotsHeight - gap * 4f) / 4f
        val keySize = minOf(byWidth, byHeight).coerceAtLeast(28.dp)
        val keyTextSize = with(LocalDensity.current) { (keySize.toPx() * 0.42f).toSp() }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(gap * 0.6f),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap * 0.7f)) {
                repeat(LOCK_PIN_LENGTH) { index ->
                    Box(
                        modifier = Modifier
                            .size(keySize * 0.30f)
                            .clip(CircleShape)
                            .background(
                                if (index < input.length) style.accentColor
                                else style.cardColor.copy(alpha = 0.28f)
                            ),
                    )
                }
            }
            listOf("123", "456", "789", "*0#").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap * 0.7f)) {
                    row.forEach { char ->
                        when (char) {
                            '*' -> Box(Modifier.size(keySize))
                            '#' -> KeyCap("⌫", style, keySize, keyTextSize) {
                                if (input.isNotEmpty()) input = input.dropLast(1)
                            }
                            else -> KeyCap(char.toString(), style, keySize, keyTextSize) {
                                if (!submitted && input.length < LOCK_PIN_LENGTH) input += char
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyCap(
    label: String,
    style: com.flue.launcher.ui.theme.LauncherStyle,
    size: androidx.compose.ui.unit.Dp,
    textSize: androidx.compose.ui.unit.TextUnit,
    onClick: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "key_press_scale",
    )
    LaunchedEffect(pressed) {
        if (pressed) {
            delay(90)
            pressed = false
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = 0.75f + 0.25f * pressScale
            }
            .clip(CircleShape)
            .background(style.cardColor.copy(alpha = 0.22f))
            .clickable {
                pressed = true
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = style.titleColor, fontSize = textSize, fontWeight = FontWeight.Medium)
    }
}

/**
 * 九宫格图形密码：按住拖动连线，抬手提交；至少连 4 个点。
 */
@Composable
fun PatternPad(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LauncherTheme.style
    val selected = remember { mutableStateListOf<Int>() }
    var sizePx by remember { mutableStateOf(0f) }
    // 每连上一个点就把这个动画打满再回落：点位「弹一下」、连线「描过去」。
    val connectPulse = remember { Animatable(1f) }
    LaunchedEffect(selected.size) {
        if (selected.isNotEmpty()) {
            connectPulse.snapTo(1.5f)
            connectPulse.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }

    fun indexAt(position: Offset): Int? {
        if (sizePx <= 0f) return null
        val cell = sizePx / 3f
        val column = (position.x / cell).toInt()
        val row = (position.y / cell).toInt()
        if (column !in 0..2 || row !in 0..2) return null
        val centerX = cell * (column + 0.5f)
        val centerY = cell * (row + 0.5f)
        return if (hypot(position.x - centerX, position.y - centerY) <= cell * 0.42f) {
            row * 3 + column
        } else {
            null
        }
    }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
    val side = minOf(maxWidth, maxHeight)
    Box(
        modifier = Modifier
            .size(side)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        selected.clear()
                        indexAt(offset)?.let { selected.add(it) }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        indexAt(change.position)?.let { index ->
                            if (!selected.contains(index)) selected.add(index)
                        }
                    },
                    onDragEnd = {
                        if (selected.size >= 4) onSubmit(selected.joinToString("-"))
                        selected.clear()
                    },
                    onDragCancel = { selected.clear() },
                )
            },
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            sizePx = size.minDimension
            val cell = size / 3f
            // 连线
            for (index in 1 until selected.size) {
                val from = selected[index - 1]
                val to = selected[index]
                drawLine(
                    color = style.accentColor.copy(alpha = 0.85f),
                    start = Offset(cell.width * (from % 3 + 0.5f), cell.height * (from / 3 + 0.5f)),
                    end = Offset(cell.width * (to % 3 + 0.5f), cell.height * (to / 3 + 0.5f)),
                    strokeWidth = size.minDimension * 0.02f * connectPulse.value,
                )
            }
            // 点位
            for (index in 0 until 9) {
                val x = cell.width * (index % 3 + 0.5f)
                val y = cell.height * (index / 3 + 0.5f)
                val active = selected.contains(index)
                // 未连接的点是纯白（老师指定），已连到的点用主题强调色。
                val baseRadius = size.minDimension * (if (active) 0.045f else 0.03f)
                drawCircle(
                    color = if (active) style.accentColor else Color.White,
                    // 刚连上的点会被 connectPulse 放大一下再回落到原尺寸。
                    radius = if (active && index == selected.lastOrNull()) {
                        baseRadius * connectPulse.value
                    } else {
                        baseRadius
                    },
                    center = Offset(x, y),
                )
            }
        }
    }
    }
}

/** 判断两个点是否足够近（测试与几何工具共用）。 */
internal fun isNear(a: Offset, b: Offset, tolerance: Float): Boolean =
    abs(a.x - b.x) <= tolerance && abs(a.y - b.y) <= tolerance
