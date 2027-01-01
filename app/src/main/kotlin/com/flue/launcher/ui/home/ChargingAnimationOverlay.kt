package com.flue.launcher.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.flue.launcher.R
import com.flue.launcher.ui.theme.LauncherTheme
import kotlinx.coroutines.launch
import kotlin.math.exp

/** 一次电量广播里读出来的充电快照。[percent] 为 `-1` 表示读不到电量。 */
data class ChargingState(
    val charging: Boolean = false,
    val percent: Int = -1,
    /** 是否插着电（充电中 / 已充满都算）。 */
    val plugged: Boolean = false,
)

/**
 * 是否该在这个瞬间弹出充电动画。
 *
 * 只认「从未充电变成充电」这一条上升沿：动画是事件而不是状态 —— 已经插着电再回到桌面
 * 不该每次重弹。开关关掉时一律不弹。
 */
fun shouldShowChargingAnimation(
    wasCharging: Boolean,
    charging: Boolean,
    enabled: Boolean,
): Boolean = enabled && charging && !wasCharging

private fun chargingStateFrom(intent: Intent?): ChargingState {
    if (intent == null) return ChargingState()
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL ||
        plugged
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
    return ChargingState(charging = charging, percent = percent, plugged = plugged)
}

/**
 * 订阅充电状态。
 *
 * 初值**同步**读粘性广播，而不是等 [DisposableEffect] 里再填：否则首帧永远是「没充电」、
 * 下一帧跳成「充电中」，桌面每次冷启动都会被误判成刚插上电而弹一遍动画。
 */
@Composable
fun rememberChargingState(): ChargingState {
    val context = LocalContext.current
    var state by remember(context) {
        mutableStateOf(
            chargingStateFrom(
                runCatching {
                    context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                }.getOrNull(),
            ),
        )
    }
    DisposableEffect(context) {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                state = chargingStateFrom(intent)
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return state
}

/** 充电动画对外的一份状态：要不要显示、显示多少电、怎么收起。 */
data class ChargingAnimationUi(
    val visible: Boolean = false,
    val percent: Int = -1,
    val dismiss: () -> Unit = {},
)

/**
 * 监听插电上升沿，产出充电动画状态。
 *
 * 抽成 hook 而不是「自己画自己的」，是因为桌面背景要跟着变虚：模糊必须作用在
 * 桌面内容上，而桌面是调用方的兄弟节点，只能由调用方拿着 [ChargingAnimationUi.visible]
 * 自己去改 `Modifier.blur`。
 *
 * 开关关掉时连电量广播都不订阅。
 */
@Composable
fun rememberChargingAnimationUi(enabled: Boolean): ChargingAnimationUi {
    if (!enabled) return ChargingAnimationUi()
    val charging = rememberChargingState()
    var visible by remember { mutableStateOf(false) }
    // 初值取当前状态：已经插着电进入桌面不算「刚插上」。
    var wasCharging by remember { mutableStateOf(charging.charging) }

    LaunchedEffect(charging.charging) {
        if (shouldShowChargingAnimation(wasCharging, charging.charging, enabled)) visible = true
        if (!charging.charging) visible = false
        wasCharging = charging.charging
    }

    return ChargingAnimationUi(
        visible = visible,
        percent = charging.percent,
        dismiss = { visible = false },
    )
}

/**
 * 旋转上浮的花形充电图形 + 居中电量文字。
 *
 * 配色全部取自当前桌面主题：主色做花形渐变、标题色做电量数字、次级文字色做「充电中」。
 * 换强调色预设时这里跟着变，不需要第二套配色表。
 *
 * 出现：淡入 + 上浮 + 轻微放大；点任意位置：淡出。
 */
@Composable
fun ChargingAnimationOverlay(
    visible: Boolean,
    batteryPercent: Int,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** 电量百分比的字号（sp），设置页可调。 */
    percentTextSize: Float = 44f,
    /** true = 圆形描边样式（和边缘光效同一套观感）；false = 原来的花形。 */
    ringStyle: Boolean = false,
) {
    val style = LauncherTheme.style
    val density = LocalDensity.current
    var mounted by remember { mutableStateOf(visible) }
    val fade = remember { Animatable(if (visible) 1f else 0f) }
    val rise = remember { Animatable(if (visible) 1f else 0f) }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            launch {
                rise.animateTo(
                    targetValue = 1f,
                    // 阻尼略低：涨到原尺寸时会轻微过冲再回弹，读起来是「弹出来」而不是「淡出来」。
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
                )
            }
            // 淡入比放大快得多：花形要先「看得见」，再让人看它从极小长到正常大小；
            // 两者同速的话，长出前半程其实还没显影，观感是「凭空出现」。
            fade.animateTo(1f, tween(durationMillis = 180, easing = LinearOutSlowInEasing))
        } else if (mounted) {
            // 消失只做淡出：不再回缩，否则和「点一下就散掉」的直觉不符。
            fade.animateTo(0f, tween(durationMillis = 260, easing = FastOutLinearInEasing))
            mounted = false
        }
    }
    if (!mounted) return

    // 旋转角度用逐帧积分而不是匀速 infiniteTransition：出场时转得快，随后按指数衰减
    // 到一个很慢的匀速（18°/s，约 20 秒一圈），看起来是「转起来了再慢慢稳住」。
    // 直接写死减速曲线做不到这点 —— 减速结束时要么停死、要么从零重新加速。
    val spinAngle = remember { mutableFloatStateOf(0f) }
    // 亮条在花形自身坐标系里的额外相位（见下方扫掠渐变）。
    val streakPhase = remember { mutableFloatStateOf(0f) }
    // 跟着 mounted 而不是 visible：点掉之后还有 260ms 淡出，那段时间旋转要继续，
    // 否则花形会在半空中「定格」再消失。
    LaunchedEffect(mounted) {
        if (!mounted) return@LaunchedEffect
        spinAngle.value = 0f
        streakPhase.value = 0f
        // 快转只维持 0.4s（老师定的），之后按指数衰减到 50°/s 的慢速自转。
        val fastSpinSeconds = 0.4f
        var degreesPerSecond = 720f
        // 亮条在花形自身坐标系里再叠加一份转动：画面上看到的速度 = 自转 + 相位，
        // 恒定为自转的 2 倍；自转慢下来后，亮条仍有 140°/s 的下限。
        var streakDegreesPerSecond = degreesPerSecond * 2f
        var elapsedSeconds = 0f
        var lastFrame = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            val deltaSeconds = ((frame - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastFrame = frame
            elapsedSeconds += deltaSeconds
            if (elapsedSeconds > fastSpinSeconds) {
                degreesPerSecond = (degreesPerSecond * exp(-2.2f * deltaSeconds)).coerceAtLeast(50f)
            }
            spinAngle.value = (spinAngle.value + degreesPerSecond * deltaSeconds) % 360f
            streakPhase.value = (streakPhase.value + streakDegreesPerSecond * deltaSeconds) % 360f
            streakDegreesPerSecond = (degreesPerSecond * 2f).coerceAtLeast(140f)
        }
    }

    val accent = style.accentColor
    val blobTop = lerp(accent, Color.White, 0.18f)
    val blobBottom = lerp(accent, Color.Black, 0.12f)
    // 亮条是**实心长条**：整段同一个不透明度，只在两端各留 0.6% 的过渡当抗锯齿，
    // 不做从亮到透的拖尾 —— 老师明确要「条条」而不是彗星尾巴。
    // 0.07→0.25 占圆周 18%（约 65°），跑起来是一段能看清长度、边界利落的条。
    //
    // 颜色统一取「次色」（老师要求）：柔樱是粉、柔雨是雾蓝；没选预设时等于描边色。
    val streakColor = style.secondaryColor
    val streakBrush = remember(streakColor) {
        Brush.sweepGradient(
            0.000f to Color.Transparent,
            0.064f to Color.Transparent,
            0.070f to streakColor,
            0.244f to streakColor,
            0.250f to Color.Transparent,
            1.000f to Color.Transparent,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .pointerInput(Unit) {
                detectTapGestures { onDismiss() }
            },
        contentAlignment = Alignment.Center,
    ) {
        // 花形背后一圈很淡的主色光晕：浅色主题下花形本身偏淡，没有它边界会糊在背景里。
        Box(
            modifier = Modifier
                .fillMaxWidth(0.98f)
                .aspectRatio(1f)
                .graphicsLayer {
                    val progress = rise.value
                    alpha = 0.55f * progress
                    val glowScale = 0.35f + 0.65f * progress
                    scaleX = glowScale
                    scaleY = glowScale
                }
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.35f), Color.Transparent),
                    ),
                    shape = CircleShape,
                ),
        )

        // 花形本体 + 沿轮廓跑的那条亮边。两层包在同一个缩放/旋转的 Box 里：
        // 亮边必须贴着轮廓走，不能自己单独转。
        Box(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .aspectRatio(1f)
                .graphicsLayer {
                    rotationZ = spinAngle.floatValue
                    val progress = rise.value
                    translationY = (1f - progress) * with(density) { 44.dp.toPx() }
                    // 从原尺寸的 1/12 长到正常大小；弹簧过冲时会略微超过 1 再回落。
                    val scale = 1f / 12f + (11f / 12f) * progress
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            if (ringStyle) {
                // 圆形描边：环体、边缘高光、流动亮条三层，和花形用的是同一套颜色与相位。
                Canvas(Modifier.fillMaxSize()) {
                    val bodyWidth = size.minDimension * 0.13f
                    val ringRadius = size.minDimension / 2f - bodyWidth
                    drawCircle(
                        brush = Brush.verticalGradient(listOf(blobTop, blobBottom)),
                        radius = ringRadius,
                        style = Stroke(width = bodyWidth),
                    )
                    drawCircle(
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.85f),
                                Color.White.copy(alpha = 0.10f),
                            )
                        ),
                        radius = ringRadius,
                        style = Stroke(width = bodyWidth * 0.22f),
                    )
                    rotate(streakPhase.floatValue) {
                        drawCircle(
                            brush = streakBrush,
                            radius = ringRadius,
                            style = Stroke(width = bodyWidth * 0.55f),
                        )
                    }
                }
            } else {
            Image(
                painter = painterResource(R.drawable.charging_blob),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(listOf(blobTop, blobBottom)),
                            blendMode = BlendMode.SrcIn,
                        )
                    },
            )
            // 边缘高光：比流动亮条更细的一圈白边，上亮下暗 —— 读起来是「光打在
            // 边缘上」，和那条会跑的次色长条分工不同，两者不抢。
            Image(
                painter = painterResource(R.drawable.charging_blob_gloss),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.85f),
                                    Color.White.copy(alpha = 0.10f),
                                )
                            ),
                            blendMode = BlendMode.SrcIn,
                        )
                    },
            )
            // 亮边：轮廓那一圈单独烘成一张 alpha 图，扫掠渐变只在它上面显影，
            // 所以亮条永远贴着边缘跑，不会糊到花形内部。
            Image(
                painter = painterResource(R.drawable.charging_blob_ring),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        rotate(degrees = streakPhase.floatValue) {
                            // 旋转后仍要盖满画布，所以画一块以画布中心为心的 3 倍大矩形。
                            drawRect(
                                brush = streakBrush,
                                topLeft = Offset(-size.width, -size.height),
                                size = Size(size.width * 3f, size.height * 3f),
                                blendMode = BlendMode.SrcIn,
                            )
                        }
                    },
            )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                // 前半程是「一颗小点长大」，文字从 35% 才开始显影。
                alpha = ((rise.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
            },
        ) {
            if (batteryPercent >= 0) {
                Text(
                    text = "$batteryPercent%",
                    // 白色：花形是主色渐变，白字在四种预设里都能立住。
                    color = Color.White,
                    fontSize = percentTextSize.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Text(
                text = stringResource(R.string.charging_animation_label),
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 13.sp,
            )
        }
    }
}
