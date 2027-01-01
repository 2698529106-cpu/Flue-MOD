package com.flue.launcher.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flue.launcher.R
import com.flue.launcher.ui.common.glassSurface
import com.flue.launcher.ui.style.FlueButton
import com.flue.launcher.ui.style.FlueSlider
import com.flue.launcher.ui.theme.LauncherTheme
import com.flue.launcher.viewmodel.LauncherViewModel
import kotlin.math.roundToInt

/**
 * COUI（ColorOS 17）风格的首次使用引导，两步：
 *  1. 全局 UI 大小 —— 50–150%，设好点「确定」继续；
 *  2. 遮罩圆角 —— 0–120dp，设好点「确定」进入桌面。
 *
 * 步骤切换有横向滑动 + 淡入淡出过渡；整层进场也有淡入 + 轻微放大。
 */
@Composable
fun CouiOnboardingOverlay(
    vm: LauncherViewModel,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LauncherTheme.style
    var step by remember { mutableIntStateOf(0) }
    val uiScale by vm.globalUiScalePercent.collectAsStateWithLifecycle()
    val cornerRadius by vm.overlayMaskCornerRadiusDp.collectAsStateWithLifecycle()
    val screenShape by vm.screenShapeOverride.collectAsStateWithLifecycle()
    // 每个界面停留 3 秒后「继续」才可点击。
    var continueReady by remember { mutableStateOf(false) }
    LaunchedEffect(step) {
        continueReady = false
        kotlinx.coroutines.delay(3000)
        continueReady = true
    }

    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = appear.value
                val s = 0.96f + 0.04f * appear.value
                scaleX = s
                scaleY = s
            }
            .background(androidx.compose.ui.graphics.Color.White)
            // 引导期间吞掉所有触摸，避免误触到底下的桌面。
            .clickable(indication = null, interactionSource = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 圆角设置直接作用在屏幕边缘：按当前圆角裁切整屏，圆角外露白。
                .clip(RoundedCornerShape(cornerRadius.dp))
                .background(style.screenBackground)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            // 步骤指示点
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(2) { index ->
                    Box(
                        Modifier
                            .width(if (index == step) 22.dp else 8.dp)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == step) style.accentColor
                                else style.secondaryTextColor.copy(alpha = 0.28f)
                            )
                    )
                }
            }
            Text(
                text = stringResource(R.string.onboarding_coui_step_fmt, step + 1, 2),
                color = style.secondaryTextColor,
                fontSize = 11.sp,
            )

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState > initialState
                    (
                        slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) {
                            if (forward) it else -it
                        } + fadeIn(tween(200))
                        ) togetherWith (
                        slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) {
                            if (forward) -it / 4 else it / 4
                        } + fadeOut(tween(140))
                        )
                },
                label = "coui_onboarding_step",
                modifier = Modifier.fillMaxWidth(),
            ) { current ->
                if (current == 0) {
                    CouiOnboardingCard(
                        title = stringResource(R.string.onboarding_coui_ui_scale_title),
                        description = stringResource(R.string.onboarding_coui_ui_scale_desc),
                        valueText = "$uiScale%",
                        minLabel = stringResource(R.string.onboarding_coui_small),
                        maxLabel = stringResource(R.string.onboarding_coui_large),
                        header = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    com.flue.launcher.ui.common.FlueScreenShape.SQUARE to
                                        R.string.onboarding_screen_square,
                                    com.flue.launcher.ui.common.FlueScreenShape.ROUND to
                                        R.string.onboarding_screen_round,
                                ).forEach { (shape, labelRes) ->
                                    val selected = screenShape == shape
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(percent = 50))
                                            .background(
                                                if (selected) style.accentColor.copy(alpha = 0.20f)
                                                else style.secondaryTextColor.copy(alpha = 0.10f)
                                            )
                                            .clickable { vm.setScreenShapeOverride(shape) }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(labelRes),
                                            color = if (selected) style.accentColor else style.titleColor,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        },
                    ) {
                        FlueSlider(
                            value = uiScale.toFloat(),
                            onValueChange = { vm.setGlobalUiScalePercent(it.roundToInt()) },
                            modifier = Modifier.fillMaxWidth(),
                            valueRange = 50f..150f,
                            steps = 19,
                        )
                    }
                } else {
                    CouiOnboardingCard(
                        title = stringResource(R.string.onboarding_coui_corner_title),
                        description = stringResource(R.string.onboarding_coui_corner_desc),
                        valueText = "${cornerRadius}dp",
                        minLabel = "0",
                        maxLabel = "120",
                    ) {
                        FlueSlider(
                            value = cornerRadius.toFloat(),
                            onValueChange = { vm.setOverlayMaskCornerRadiusDp(it.roundToInt()) },
                            modifier = Modifier.fillMaxWidth(),
                            valueRange = 0f..120f,
                            steps = 0,
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CouiOnboardingGlassButton(
                    text = stringResource(R.string.onboarding_coui_back),
                    onClick = { if (step > 0) step = 0 },
                    modifier = Modifier.weight(1f),
                    enabled = step > 0,
                )
                CouiOnboardingGlassButton(
                    text = stringResource(R.string.onboarding_coui_continue),
                    onClick = { if (step == 0) step = 1 else onFinish() },
                    modifier = Modifier.weight(1f),
                    enabled = continueReady,
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun CouiOnboardingCard(
    title: String,
    description: String,
    valueText: String,
    minLabel: String,
    maxLabel: String,
    header: (@Composable () -> Unit)? = null,
    slider: @Composable () -> Unit,
) {
    val style = LauncherTheme.style
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(style.cardShape)
            .background(style.cardColor.copy(alpha = 0.96f))
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = style.titleColor,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = description,
            color = style.secondaryTextColor,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        header?.invoke()
        Spacer(Modifier.height(4.dp))
        Text(
            text = valueText,
            color = style.accentColor,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
        )
        slider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(minLabel, color = style.secondaryTextColor, fontSize = 11.sp)
            Text(maxLabel, color = style.secondaryTextColor, fontSize = 11.sp)
        }
    }
}

/** 引导底部按钮：浅色玻璃底 + 玻璃高光包边。 */
@Composable
private fun CouiOnboardingGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
) {
    val style = LauncherTheme.style
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .then(if (!enabled) Modifier.graphicsLayer { alpha = 0.45f } else Modifier)
            .glassSurface(
                shape,
                if (primary) style.glassThick else style.glass,
                highlightEnabled = true,
            )
            .clickable(
                enabled = enabled,
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            ) { onClick() }
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (primary) style.accentColor else style.titleColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
