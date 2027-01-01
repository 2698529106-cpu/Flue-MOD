package com.flue.launcher.ui.style.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flue.launcher.ui.style.flueLoadingIndicatorVisualSize
import com.flue.launcher.ui.theme.LauncherTheme
import com.flue.launcher.ui.theme.UiStyle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator as MiuixInfiniteProgressIndicator

/** COUI 加载指示器：沿用 miuix 的环绕圆点（COUI 与 Miuix 同源），尺寸与 Apple/MIUIX 分开。 */
@Composable
internal fun CouiStyleLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp,
    color: Color,
) {
    MiuixInfiniteProgressIndicator(
        modifier = modifier,
        color = color,
        size = size,
    )
}

/** COUI 下拉刷新：圆盘 + 蓝色刷新图标，进度旋转。 */
@Composable
internal fun CouiStyleRefreshIndicator(
    progress: Float,
    refreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val style = LauncherTheme.style
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(style.cardColor),
        contentAlignment = Alignment.Center,
    ) {
        if (refreshing) {
            CouiStyleLoadingIndicator(
                modifier = Modifier,
                size = flueLoadingIndicatorVisualSize(17.dp, UiStyle.COUI),
                color = style.secondaryTextColor,
            )
        } else {
            Icon(
                imageVector = MiuixIcons.Refresh,
                contentDescription = null,
                tint = style.accentColor,
                modifier = Modifier
                    .size(17.dp)
                    .graphicsLayer { rotationZ = progress.coerceIn(0f, 1f) * 270f },
            )
        }
    }
}
