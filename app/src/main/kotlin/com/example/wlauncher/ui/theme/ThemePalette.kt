package com.flue.launcher.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * 主题强调色预设。
 *
 * 枚举名是**持久化值**（`ThemePalette.valueOf(存的字符串)`），改名等于把老用户的
 * 选择静默重置回默认档，所以对外名字只放在文案层改。
 */
enum class ThemePalette {
    /** 跟随当前界面风格自己的配色（改动前的行为，默认值）。 */
    DEFAULT,
    SAKURA,
    RAIN,
    /** 星紫：紫罗兰主色 + 暖杏强调。 */
    STAR_PURPLE;

    /** 该预设对应的字面值；[DEFAULT] 没有覆盖色，返回 `null`。 */
    fun colors(darkMode: Boolean): PaletteColors? = when (this) {
        DEFAULT -> null
        SAKURA -> if (darkMode) SakuraDark else SakuraLight
        RAIN -> if (darkMode) RainDark else RainLight
        STAR_PURPLE -> if (darkMode) StarPurpleDark else StarPurpleLight
    }
}

/**
 * 默认强调色预设（老师最新指定：星紫）。
 *
 * 与 [ThemePalette.DEFAULT] 区分：DEFAULT 是「不覆盖、跟随界面风格」这一档本身，
 * 而这里决定的是**没存过值时选哪一档**。两者不再相等，别再混用。
 */
val DEFAULT_THEME_PALETTE: ThemePalette = ThemePalette.RAIN

fun themePaletteFromPreference(raw: String?): ThemePalette =
    raw?.let { value -> runCatching { ThemePalette.valueOf(value) }.getOrNull() } ?: DEFAULT_THEME_PALETTE

/**
 * 一套强调色预设的六个色阶。
 *
 * 顺序与设计稿一致：背景 / 卡片 / 主色 / 次色 / 强调 / 文字。
 * 落到 [LauncherStyle] 时各令牌的归属见 [withPalette]。
 */
data class PaletteColors(
    val background: Color,
    val card: Color,
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val text: Color,
)

// ---- 柔樱 -----------------------------------------------------------------

private val SakuraLight = PaletteColors(
    background = Color(0xFFFDF5F6),
    card = Color(0xFFFFFFFF),
    primary = Color(0xFFE57A8E),
    secondary = Color(0xFFF4B8C4),
    // 强调与柔雨浅色互换过（柔樱取暖橙、柔雨取浅蓝），这是老师定的：
    // 每套预设整体保持一个色温，不要在粉色界面里跳一块冷蓝。别再"按设计稿改回去"。
    accent = Color(0xFFE07A48),
    text = Color(0xFF332226),
)

private val SakuraDark = PaletteColors(
    background = Color(0xFF1C1315),
    card = Color(0xFF2B1E21),
    primary = Color(0xFFF299AA),
    secondary = Color(0xFFB86B7B),
    accent = Color(0xFFF2996B),
    text = Color(0xFFF7EBEE),
)

// ---- 星紫 -----------------------------------------------------------------

private val StarPurpleLight = PaletteColors(
    background = Color(0xFFF6F4FA),
    card = Color(0xFFFFFFFF),
    primary = Color(0xFF6B46C1),
    secondary = Color(0xFFA78BFA),
    // 强调改回紫色系：原稿写的是暖杏 #F6AD55，但那作为开关/选中态的填充色
    // 在紫调界面里是两块完全不搭的颜色。整族紫（主色深紫、次色浅紫、强调亮紫）更稳。
    accent = Color(0xFF8B5CF6),
    text = Color(0xFF1E1B2E),
)

private val StarPurpleDark = PaletteColors(
    background = Color(0xFF0F0D18),
    card = Color(0xFF1A1628),
    primary = Color(0xFF9F7AEA),
    secondary = Color(0xFF6B46C1),
    accent = Color(0xFFB794F6),
    text = Color(0xFFE9E5F5),
)

// ---- 柔雨 -----------------------------------------------------------------

private val RainLight = PaletteColors(
    background = Color(0xFFF2F4F8),
    card = Color(0xFFFFFFFF),
    primary = Color(0xFF364B8A),
    secondary = Color(0xFF7E8EC2),
    // 强调改深蓝（老师定的）：原先是浅蓝 #55B7E6，作为开关/选中态的填充色偏轻，
    // 在浅色卡片上不够"压得住"；深蓝 #23408F 与主色 #364B8A 同族但更沉。
    accent = Color(0xFF23408F),
    text = Color(0xFF181D2B),
)

private val RainDark = PaletteColors(
    background = Color(0xFF10131C),
    card = Color(0xFF1A1F2E),
    primary = Color(0xFF7D94DB),
    secondary = Color(0xFF485D99),
    // 深色模式下同样收成深蓝（比原来的 #7CCBF2 沉一档），保证白字填充仍有对比。
    accent = Color(0xFF4C6EDB),
    text = Color(0xFFE6EAF5),
)

/**
 * 把一套六个色阶铺到 [LauncherStyle] 上，形状 / 动效 / 玻璃配方原样保留。
 *
 * 归属取舍：
 * - **背景 / 卡片 / 文字**直接对位，这是三个读起来最明显的令牌，必须逐位命中设计稿。
 * - **主色**给 [LauncherStyle.accentColor]（页标题、动作行标题、选中文字、强调图标），
 *   同时 `WatchColors.ActiveCyan` 也指向它 —— 那批零散取色点原本就代表「强调」。
 *   这一条是最容易搞反的：设置页的标题用的是 `accentColor`，如果接的是「强调」
 *   那一档，柔樱会整页发蓝、柔雨会整页发红，和设计稿的「粉字 / 蓝字」正好对调。
 * - **强调**给开关开态与选中底色（[LauncherStyle.positiveColor] /
 *   [LauncherStyle.selectedCardColor]）：它负责「填充」，主色负责「前景」。
 * - **次色**给描边（[LauncherStyle.outlineColor]）：它最淡，做分隔线不会抢内容。
 *
 * 没有画分配色档的地方一律从这六个色推：按压色 = 卡片向文字混一点，
 * 次级文字 = 文字降透明度，应用列表底衬 = 卡片带一点透明（保留能透出背景图的能力）。
 */
fun LauncherStyle.withPalette(colors: PaletteColors, darkMode: Boolean): LauncherStyle {
    val pressed = lerp(colors.card, colors.text, if (darkMode) 0.10f else 0.06f)
    val scrim = if (darkMode) 0.92f else 0.94f
    return copy(
        screenBackground = colors.background,
        screenScrim = Brush.verticalGradient(
            listOf(
                colors.accent.copy(alpha = if (darkMode) 0.10f else 0.06f),
                Color.Transparent,
                colors.background.copy(alpha = scrim),
            )
        ),
        cardColor = colors.card,
        pressedCardColor = pressed,
        selectedCardColor = colors.accent.copy(alpha = if (darkMode) 0.28f else 0.18f),
        outlineColor = colors.secondary.copy(alpha = if (darkMode) 0.34f else 0.30f),
        titleColor = colors.text,
        bodyColor = colors.text,
        secondaryTextColor = colors.text.copy(alpha = 0.62f),
        // 前景强调 = 主色；填充强调（开关 / 选中）= 强调。见上方归属说明。
        accentColor = colors.primary,
        highlightColor = colors.accent,
        secondaryColor = colors.secondary,
        positiveColor = colors.accent,
        topBarChipColor = colors.card,
        topBarTextColor = colors.text,
        // 应用列表底衬刻意留一点透明：K 那批背景图功能靠它透出来，换成不透明会整片盖掉。
        appListBaseColor = colors.card.copy(alpha = if (darkMode) 0.88f else 0.92f),
        appListFadeColor = colors.background.copy(alpha = if (darkMode) 0.86f else 0.92f),
        appListPressedOverlay = colors.text.copy(alpha = 0.06f),
    )
}

/**
 * 强调色档位下的 Material3 配色。
 *
 * 不用 `dynamicColor`：Flue 的表盘/市场/编辑器里有大量直接读 `MaterialTheme.colorScheme`
 * 的组件，要让它们跟主界面同一个色，只能把六个色阶显式映射过去。
 */
fun paletteColorScheme(colors: PaletteColors, darkMode: Boolean) =
    if (darkMode) {
        androidx.compose.material3.darkColorScheme(
            primary = colors.primary,
            onPrimary = colors.background,
            primaryContainer = colors.primary.copy(alpha = 0.32f),
            onPrimaryContainer = colors.text,
            secondary = colors.accent,
            onSecondary = colors.background,
            secondaryContainer = colors.accent.copy(alpha = 0.28f),
            onSecondaryContainer = colors.text,
            tertiary = colors.accent,
            onTertiary = colors.background,
            background = colors.background,
            onBackground = colors.text,
            surface = colors.card,
            onSurface = colors.text,
            surfaceVariant = colors.card,
            onSurfaceVariant = colors.text.copy(alpha = 0.72f),
            outline = colors.secondary,
            outlineVariant = colors.secondary.copy(alpha = 0.45f),
        )
    } else {
        androidx.compose.material3.lightColorScheme(
            primary = colors.primary,
            onPrimary = Color.White,
            primaryContainer = colors.primary.copy(alpha = 0.18f),
            onPrimaryContainer = colors.text,
            secondary = colors.accent,
            onSecondary = Color.White,
            secondaryContainer = colors.accent.copy(alpha = 0.20f),
            onSecondaryContainer = colors.text,
            tertiary = colors.accent,
            onTertiary = Color.White,
            background = colors.background,
            onBackground = colors.text,
            surface = colors.card,
            onSurface = colors.text,
            surfaceVariant = colors.card,
            onSurfaceVariant = colors.text.copy(alpha = 0.72f),
            outline = colors.secondary,
            outlineVariant = colors.secondary.copy(alpha = 0.45f),
        )
    }
