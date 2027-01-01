package com.flue.launcher.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flue.launcher.R
import com.flue.launcher.ui.theme.LauncherTheme

/**
 * 首次启动引导：两步选择，选完直接进桌面。
 *
 * 1. 屏幕形状（方屏 / 圆屏）—— 选完自动进下一步；
 * 2. 实体按键数量（1 个 / 2 个及以上）—— 选 1 个会开启「三击电源键呼出菜单」，
 *    并允许用悬浮球唤醒（悬浮球默认关闭，可在设置里打开）。
 *
 * 引导本身不做任何持久化，落盘由调用方在 [onFinish] 里统一处理。
 */
@Composable
fun OnboardingOverlay(
    onPickSquareScreen: () -> Unit,
    onPickRoundScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LauncherTheme.style
    // 进场：淡入 + 轻微上浮；选中后先播一段退场再真正落地设置。
    val cardScope = rememberCoroutineScope()
    val appear = remember { Animatable(0f) }
    val leaving = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
    }
    fun pick(action: () -> Unit) {
        if (leaving.value > 0f) return
        cardScope.launch {
            leaving.animateTo(1f, tween(durationMillis = 220, easing = FastOutLinearInEasing))
            action()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = appear.value * (1f - leaving.value)
                val scale = 0.92f + 0.08f * appear.value - 0.04f * leaving.value
                scaleX = scale
                scaleY = scale
                translationY = (1f - appear.value) * 24f
            }
            .background(style.screenBackground)
            // 引导期间吞掉所有触摸，避免误触到底下的桌面。
            .clickable(indication = null, interactionSource = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(style.cardShape)
                .background(style.cardColor.copy(alpha = 0.96f))
                .padding(horizontal = 14.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Title(stringResource(R.string.onboarding_screen_title))
            Option(stringResource(R.string.onboarding_screen_square), style) {
                pick(onPickSquareScreen)
            }
            Option(stringResource(R.string.onboarding_screen_round), style) {
                pick(onPickRoundScreen)
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    val style = LauncherTheme.style
    Text(
        text = text,
        color = style.titleColor,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun Option(
    label: String,
    style: com.flue.launcher.ui.theme.LauncherStyle,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(percent = 50))
            .background(style.accentColor.copy(alpha = 0.18f))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = style.titleColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** 悬浮球：贴边的一颗小圆点，点一下呼出菜单。 */
@Composable
fun FloatingMenuBall(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 与菜单栏正下方「应用列表」共用同一枚上传图标；圆钮由这里裁圆。
    Image(
        painter = painterResource(R.drawable.quick_menu_apps),
        contentDescription = stringResource(R.string.settings_floating_menu_ball),
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    )
}
