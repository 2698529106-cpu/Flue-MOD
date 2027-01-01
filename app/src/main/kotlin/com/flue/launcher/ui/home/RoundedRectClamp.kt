package com.flue.launcher.ui.home

import androidx.compose.ui.geometry.Offset
import kotlin.math.hypot

/**
 * 把点夹进「内缩了 margin 的圆角矩形」——悬浮球用它保证拖不出桌面设置的圆角范围。
 *
 * 圆角用四分之一圆来判定：进入角区（距角心 < 半径）时若超出圆就把它投回圆周上。
 */
internal fun clampPointToRoundedRect(
    point: Offset,
    width: Float,
    height: Float,
    cornerRadius: Float,
    margin: Float,
): Offset {
    if (width <= 0f || height <= 0f) return point
    val inset = margin.coerceAtLeast(0f)
    val left = inset
    val top = inset
    val right = (width - inset).coerceAtLeast(left)
    val bottom = (height - inset).coerceAtLeast(top)
    val r = (cornerRadius.coerceIn(0f, minOf(width, height) / 2f) - inset).coerceAtLeast(0f)

    var x = point.x.coerceIn(left, right)
    var y = point.y.coerceIn(top, bottom)
    if (r <= 0f) return Offset(x, y)

    fun clampCorner(cx: Float, cy: Float, inX: Boolean, inY: Boolean) {
        if (!inX || !inY) return
        val dx = x - cx
        val dy = y - cy
        val d = hypot(dx, dy)
        if (d > r && d > 0f) {
            x = cx + dx / d * r
            y = cy + dy / d * r
        }
    }
    clampCorner(left + r, top + r, x < left + r, y < top + r)
    clampCorner(right - r, top + r, x > right - r, y < top + r)
    clampCorner(left + r, bottom - r, x < left + r, y > bottom - r)
    clampCorner(right - r, bottom - r, x > right - r, y > bottom - r)
    return Offset(x, y)
}
