package com.flue.launcher.ui.style.coui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flue.launcher.ui.theme.LauncherTheme
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults

/**
 * COUI（ColorOS 17）档控件：独立一套几何与配色，不复用 Apple / MIUIX 的组件。
 *
 * ColorOS 的开关是「圆角胶囊轨道 + 白色圆滑块」，开启为蓝色（#3482FF），关闭为灰；
 * 滑块是细圆轨道 + 白色圆滑块，填充用同一强调色。下面的开关采用手绘（轨道 + 滑块
 * 两个 Box 叠加，spring 驱动），滑块直接使用 miuix 库（COUI 就是 Miuix 的 ColorOS 分支）。
 */

/** 轨道 52×30、滑块 24，行程 22dp —— ColorOS 17 的开关比例。 */
private val COUI_TRACK_WIDTH: Dp = 52.dp
private val COUI_TRACK_HEIGHT: Dp = 30.dp
private val COUI_THUMB: Dp = 24.dp
private val COUI_PADDING: Dp = 3.dp
private val COUI_TRAVEL: Dp = COUI_TRACK_WIDTH - COUI_THUMB - COUI_PADDING * 2

@Composable
internal fun CouiStyleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val style = LauncherTheme.style
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(COUI_TRACK_WIDTH)
            .height(COUI_TRACK_HEIGHT)
            .clip(RoundedCornerShape(COUI_TRACK_HEIGHT / 2))
            .background(
                if (!enabled) style.secondaryTextColor.copy(alpha = 0.18f)
                else if (checked) style.accentColor
                else style.secondaryTextColor.copy(alpha = 0.36f)
            )
            .clickable(
                enabled = enabled,
                indication = null,
                interactionSource = interactionSource,
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(start = COUI_PADDING)
                .size(COUI_THUMB)
                .graphicsLayer {
                    translationX = COUI_TRAVEL.toPx() * if (checked) 1f else 0f
                }
                .background(Color.White, CircleShape),
        )
    }
}

@Composable
internal fun CouiStyleSwitchIndicator(
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pressed: Boolean = false,
) {
    val style = LauncherTheme.style
    val trackColor by animateColorAsState(
        when {
            !enabled -> style.secondaryTextColor.copy(alpha = 0.18f)
            checked -> style.accentColor
            else -> style.secondaryTextColor.copy(alpha = 0.36f)
        },
        label = "coui_switch_track",
    )
    val travel by animateFloatAsState(
        if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 600f),
        label = "coui_switch_thumb",
    )
    Box(
        modifier = modifier
            .width(COUI_TRACK_WIDTH)
            .height(COUI_TRACK_HEIGHT)
            .clip(RoundedCornerShape(COUI_TRACK_HEIGHT / 2))
            .drawBehind { drawRect(trackColor) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(start = COUI_PADDING)
                .size(COUI_THUMB)
                .graphicsLayer {
                    translationX = COUI_TRAVEL.toPx() * travel
                }
                .background(Color.White, CircleShape),
        )
    }
}

/** ColorOS 滑块：20dp 细圆轨道、圆滑块、蓝色填充。 */
private val COUI_SLIDER_HEIGHT: Dp = 20.dp

@Composable
internal fun CouiStyleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val style = LauncherTheme.style
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = { onValueChangeFinished?.invoke() },
        height = COUI_SLIDER_HEIGHT,
        colors = SliderDefaults.sliderColors(
            foregroundColor = style.accentColor,
            backgroundColor = style.pressedCardColor,
        ),
        hapticEffect = if (steps > 0) {
            SliderDefaults.SliderHapticEffect.Step
        } else {
            SliderDefaults.SliderHapticEffect.Edge
        },
    )
}
