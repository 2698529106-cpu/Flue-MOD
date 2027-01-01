package com.flue.launcher.ui.theme

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 主题强调色预设。
 *
 * 这里钉的是**设计稿上的六个色阶**：颜色最容易在「顺手调一下」里漂，
 * 而漂了没人会发现 —— 界面只会变得不那么像当初那版稿子。
 */
class ThemePaletteTest {

    @Test
    fun `default palette overrides nothing`() {
        assertNull(ThemePalette.DEFAULT.colors(darkMode = false))
        assertNull(ThemePalette.DEFAULT.colors(darkMode = true))
    }

    @Test
    fun `sakura light matches the design spec`() {
        val colors = ThemePalette.SAKURA.colors(darkMode = false)!!
        assertArgb(0xFFFDF5F6, colors.background)
        assertArgb(0xFFFFFFFF, colors.card)
        assertArgb(0xFFE57A8E, colors.primary)
        assertArgb(0xFFF4B8C4, colors.secondary)
        // 强调与柔雨浅色互换过（老师定的：每套预设保持一个色温）。
        assertArgb(0xFFE07A48, colors.accent)
        assertArgb(0xFF332226, colors.text)
    }

    @Test
    fun `sakura dark matches the design spec`() {
        val colors = ThemePalette.SAKURA.colors(darkMode = true)!!
        assertArgb(0xFF1C1315, colors.background)
        assertArgb(0xFF2B1E21, colors.card)
        assertArgb(0xFFF299AA, colors.primary)
        assertArgb(0xFFB86B7B, colors.secondary)
        assertArgb(0xFFF2996B, colors.accent)
        assertArgb(0xFFF7EBEE, colors.text)
    }

    @Test
    fun `rain light matches the design spec`() {
        val colors = ThemePalette.RAIN.colors(darkMode = false)!!
        assertArgb(0xFFF2F4F8, colors.background)
        assertArgb(0xFFFFFFFF, colors.card)
        assertArgb(0xFF364B8A, colors.primary)
        assertArgb(0xFF7E8EC2, colors.secondary)
        assertArgb(0xFF23408F, colors.accent)
        assertArgb(0xFF181D2B, colors.text)
    }

    @Test
    fun `rain dark matches the design spec`() {
        val colors = ThemePalette.RAIN.colors(darkMode = true)!!
        assertArgb(0xFF10131C, colors.background)
        assertArgb(0xFF1A1F2E, colors.card)
        assertArgb(0xFF7D94DB, colors.primary)
        assertArgb(0xFF485D99, colors.secondary)
        assertArgb(0xFF4C6EDB, colors.accent)
        assertArgb(0xFFE6EAF5, colors.text)
    }

    @Test
    fun `star purple light matches the design spec`() {
        val colors = ThemePalette.STAR_PURPLE.colors(darkMode = false)!!
        assertArgb(0xFFF6F4FA, colors.background)
        assertArgb(0xFFFFFFFF, colors.card)
        assertArgb(0xFF6B46C1, colors.primary)
        assertArgb(0xFFA78BFA, colors.secondary)
        assertArgb(0xFF8B5CF6, colors.accent)
        assertArgb(0xFF1E1B2E, colors.text)
    }

    @Test
    fun `star purple dark matches the design spec`() {
        val colors = ThemePalette.STAR_PURPLE.colors(darkMode = true)!!
        assertArgb(0xFF0F0D18, colors.background)
        assertArgb(0xFF1A1628, colors.card)
        assertArgb(0xFF9F7AEA, colors.primary)
        assertArgb(0xFF6B46C1, colors.secondary)
        assertArgb(0xFFB794F6, colors.accent)
        assertArgb(0xFFE9E5F5, colors.text)
    }

    @Test
    fun `palette only repaints colour tokens and keeps shape and motion`() {
        val base = appleWatchLauncherStyle(darkMode = true)
        val colors = ThemePalette.SAKURA.colors(darkMode = true)!!
        val themed = base.withPalette(colors, darkMode = true)

        assertArgb(0xFF1C1315, themed.screenBackground)
        assertArgb(0xFF2B1E21, themed.cardColor)
        // 前景强调（设置页标题、动作行标题）必须是主色，不是「强调」那一档。
        assertArgb(0xFFF299AA, themed.accentColor)
        assertArgb(0xFFF7EBEE, themed.titleColor)
        assertSame(base.cardShape, themed.cardShape)
        assertSame(base.rowShape, themed.rowShape)
        assertSame(base.pressScaleSpec, themed.pressScaleSpec)
        assertSame(base.uiStyle, themed.uiStyle)
    }

    @Test
    fun `foreground accent is the primary colour and fills use the accent colour`() {
        // 老师实机反馈「柔樱整页发蓝、柔雨整页发红」：设置页标题走 accentColor，
        // 如果那里接的是「强调」，两套预设的前景正好对调。这条钉住前景/填充的分工。
        listOf(ThemePalette.SAKURA, ThemePalette.RAIN, ThemePalette.STAR_PURPLE).forEach { palette ->
            listOf(true, false).forEach { dark ->
                val colors = palette.colors(dark)!!
                val style = appleWatchLauncherStyle(dark).withPalette(colors, dark)
                assertEquals("$palette dark=$dark", colors.primary.toArgb(), style.accentColor.toArgb())
                assertEquals("$palette dark=$dark", colors.accent.toArgb(), style.positiveColor.toArgb())
            }
        }
    }

    @Test
    fun `preference parsing falls back to the default palette for anything unknown`() {
        // 没存过 = 新装用户，落到老师指定的默认档「柔雨」，而不是「跟随界面风格」。
        assertEquals(ThemePalette.RAIN, themePaletteFromPreference(null))
        assertEquals(ThemePalette.RAIN, themePaletteFromPreference(""))
        assertEquals(ThemePalette.RAIN, themePaletteFromPreference("SAKURA_V2"))
        assertEquals(ThemePalette.SAKURA, themePaletteFromPreference("SAKURA"))
        assertEquals(ThemePalette.RAIN, themePaletteFromPreference("RAIN"))
    }

    @Test
    fun `global watch colours follow the palette and reset back`() {
        try {
            WatchColors.setDarkMode(true)
            WatchColors.setPalette(ThemePalette.RAIN.colors(darkMode = true))
            // 前景强调跟随主色（柔雨深色 = #7D94DB），不是橙色强调那一档。
            assertArgb(0xFF7D94DB, WatchColors.ActiveCyan)
            // 次级文字与玻璃底没有设计稿色阶，从「文字」色推：只降透明度，不换色相。
            assertArgb(0xFFE6EAF5, WatchColors.TextSecondary.copy(alpha = 1f))
            assertArgb(0xFFE6EAF5, WatchColors.SurfaceGlass.copy(alpha = 1f))
        } finally {
            // 这是进程级单例，跑完必须复位，否则会污染同 JVM 里的其它测试。
            WatchColors.setPalette(null)
            WatchColors.setDarkMode(true)
        }
        assertArgb(0xFF64D2FF, WatchColors.ActiveCyan)
    }

    private fun assertArgb(expected: Long, actual: androidx.compose.ui.graphics.Color) {
        assertEquals("expected #${expected.toString(16)}", expected.toInt(), actual.toArgb())
    }
}
