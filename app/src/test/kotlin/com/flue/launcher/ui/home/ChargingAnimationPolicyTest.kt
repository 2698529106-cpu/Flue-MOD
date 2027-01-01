package com.flue.launcher.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 充电动画的触发条件。
 *
 * 这里是「动画什么时候该弹」的唯一定义：只在插电的上升沿弹一次，开关关掉一律不弹。
 * 写错的两种后果都很难在真机上发现 —— 每回桌面都重弹（把「状态」当「事件」），
 * 或者插上电什么都不发生（漏了上升沿）。
 */
class ChargingAnimationPolicyTest {

    @Test
    fun `plugging in while enabled shows the animation once`() {
        assertTrue(
            shouldShowChargingAnimation(wasCharging = false, charging = true, enabled = true),
        )
    }

    @Test
    fun `staying plugged in does not replay the animation`() {
        assertFalse(
            shouldShowChargingAnimation(wasCharging = true, charging = true, enabled = true),
        )
    }

    @Test
    fun `unplugging never shows the animation`() {
        assertFalse(
            shouldShowChargingAnimation(wasCharging = true, charging = false, enabled = true),
        )
        assertFalse(
            shouldShowChargingAnimation(wasCharging = false, charging = false, enabled = true),
        )
    }

    @Test
    fun `disabled switch suppresses even the rising edge`() {
        assertFalse(
            shouldShowChargingAnimation(wasCharging = false, charging = true, enabled = false),
        )
    }

    @Test
    fun `unknown battery percent is represented as minus one`() {
        // 读不到电量时不画数字，只留「充电中」；用 -1 而不是 0 区分「0%」。
        assertTrue(ChargingState().percent == -1)
        assertFalse(ChargingState().charging)
    }
}
