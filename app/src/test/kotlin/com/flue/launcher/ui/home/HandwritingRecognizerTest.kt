package com.flue.launcher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * 手写识别器：用几何方式造几条「理想笔迹」，确认最近邻模板挑对了字母。
 *
 * 这不是识别率的证明（真实手写更潦草），而是**回归护栏**：模板或 DTW 一旦被改坏，
 * 这些基础形状会立刻认不出来。
 */
class HandwritingRecognizerTest {

    private fun line(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        steps: Int = 24,
    ): List<HandwritingPoint> = (0..steps).map { index ->
        val t = index.toFloat() / steps
        HandwritingPoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
    }

    private fun circle(cx: Float, cy: Float, r: Float, steps: Int = 40): List<HandwritingPoint> =
        (0..steps).map { index ->
            val rad = (index.toFloat() / steps) * 2f * Math.PI.toFloat()
            HandwritingPoint(cx + r * cos(rad), cy + r * sin(rad))
        }

    @Test
    fun `a vertical stroke reads as l`() {
        assertEquals('l', HandwritingRecognizer.recognize(listOf(line(0.5f, 0.05f, 0.5f, 0.95f))))
    }

    @Test
    fun `a closed loop reads as o`() {
        assertEquals('o', HandwritingRecognizer.recognize(listOf(circle(0.5f, 0.5f, 0.32f))))
    }

    @Test
    fun `a v shape reads as v`() {
        val points = line(0.3f, 0.3f, 0.5f, 0.9f) + line(0.5f, 0.9f, 0.7f, 0.3f).drop(1)
        assertEquals('v', HandwritingRecognizer.recognize(listOf(points)))
    }

    @Test
    fun `a z shape reads as z`() {
        val points = line(0.28f, 0.3f, 0.72f, 0.3f) +
            line(0.72f, 0.3f, 0.3f, 0.85f).drop(1) +
            line(0.3f, 0.85f, 0.75f, 0.85f).drop(1)
        assertEquals('z', HandwritingRecognizer.recognize(listOf(points)))
    }

    @Test
    fun `an empty or tiny scribble is not recognised`() {
        assertNull(HandwritingRecognizer.recognize(emptyList()))
        assertNull(
            HandwritingRecognizer.recognize(
                listOf(listOf(HandwritingPoint(0.5f, 0.5f), HandwritingPoint(0.5f, 0.5f))),
            ),
        )
    }
}
