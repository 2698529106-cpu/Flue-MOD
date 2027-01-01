package com.flue.launcher.ui.home

import kotlin.math.hypot

/** 手写识别用到的二维点（刻意不用 Compose 的 Offset，方便纯 JVM 单测）。 */
data class HandwritingPoint(val x: Float, val y: Float)

/**
 * 手写字母识别：把用户划出的笔画和一套「理想小写字母」模板做 DTW 比对。
 *
 * 定位是**够用的本地识别**，不联网、不依赖模型文件：
 * - 先把所有点归一化到一个单位框（长边 = 1），消除写多大、写在哪的影响；
 * - 每条笔画按弧长重采样成固定 16 个点，笔画多少决定一部分区分度（i / t / x 这类）；
 * - 多笔画字母允许笔顺不同：模板的每条笔画去匹配「还没被用过的、DTW 最近的那条」；
 * - 最佳匹配的归一化距离超过阈值就返回 null（宁可不跳转，也不要乱跳）。
 *
 * 已知弱点：a / o / d / g、n / h、u / v 这几组形状接近，写得潦草时会互相误判。
 */
object HandwritingRecognizer {

    /** 重采样点数。16 点在手表屏上足够贴合，也不至于让 DTW 变慢。 */
    private const val RESAMPLE_COUNT = 16

    /** 接受阈值：归一化 DTW 距离超过它就当作没认出来。 */
    private const val ACCEPT_THRESHOLD = 0.30f

    /** 归一化后总路径短于它视为误触。 */
    private const val MIN_PATH_LENGTH = 0.45f

    /** 识别结果。 */
    data class Result(val letter: Char, val score: Float)

    /**
     * @param strokes 用户笔画（屏幕像素坐标，多少条都行）
     * @return 识别到的字母；没把握返回 null
     */
    fun recognize(strokes: List<List<HandwritingPoint>>): Char? = recognizeDetailed(strokes)?.letter

    /**
     * 返回**按匹配度排序**的候选字母（最近的在前，只保留过阈值的）。
     *
     * 之所以不直接给一个最佳答案：手写 a / o、n / h 这类相近形状本来就容易互换，
     * 调用方手上有「哪些字母已经绑了应用」这份信息 —— 让它在候选里挑第一个已绑定的，
     * 比强行只认第一名稳妥得多。
     */
    fun ranked(strokes: List<List<HandwritingPoint>>): List<Result> {
        val cleaned = strokes.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return emptyList()
        val normalized = normalize(cleaned) ?: return emptyList()
        var totalLength = 0f
        normalized.forEach { totalLength += pathLength(it) }
        if (totalLength < MIN_PATH_LENGTH) return emptyList()

        val userStrokes = normalized.map { resample(it, RESAMPLE_COUNT) }
        val results = ArrayList<Result>()
        TEMPLATES.forEach { (letter, template) ->
            if (template.size != userStrokes.size) return@forEach
            val normalizedTemplate = normalize(template) ?: return@forEach
            val resampledTemplate = normalizedTemplate.map { resample(it, RESAMPLE_COUNT) }
            val score = matchScore(resampledTemplate, userStrokes)
            if (score <= ACCEPT_THRESHOLD) results += Result(letter, score)
        }
        return results.sortedBy { it.score }
    }

    fun recognizeDetailed(strokes: List<List<HandwritingPoint>>): Result? {
        val cleaned = strokes.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return null

        val normalized = normalize(cleaned) ?: return null
        var totalLength = 0f
        normalized.forEach { totalLength += pathLength(it) }
        if (totalLength < MIN_PATH_LENGTH) return null

        val userStrokes = normalized.map { resample(it, RESAMPLE_COUNT) }

        var best: Result? = null
        TEMPLATES.forEach { (letter, template) ->
            if (template.size != userStrokes.size) return@forEach
            // 模板也必须按它自己的包围盒归一化 —— 否则手写的「写多大」会被拿去和
            // 模板的绝对坐标比较，直上直下的 l 会被判成 c。
            val normalizedTemplate = normalize(template) ?: return@forEach
            val resampledTemplate = normalizedTemplate.map { resample(it, RESAMPLE_COUNT) }
            val score = matchScore(resampledTemplate, userStrokes)
            if (best == null || score < best!!.score) best = Result(letter, score)
        }
        return best?.takeIf { it.score <= ACCEPT_THRESHOLD }
    }

    /**
     * 模板每条笔画去匹配尚未使用的用户笔画，取最近的那个；返回平均距离。
     */
    private fun matchScore(
        template: List<List<HandwritingPoint>>,
        user: List<List<HandwritingPoint>>,
    ): Float {
        val used = BooleanArray(user.size)
        var total = 0f
        template.forEach { templateStroke ->
            var bestIndex = -1
            var bestDistance = Float.MAX_VALUE
            user.forEachIndexed { index, userStroke ->
                if (used[index]) return@forEachIndexed
                val distance = dtw(templateStroke, userStroke)
                if (distance < bestDistance) {
                    bestDistance = distance
                    bestIndex = index
                }
            }
            if (bestIndex < 0) return Float.MAX_VALUE
            used[bestIndex] = true
            total += bestDistance
        }
        return total / template.size.coerceAtLeast(1)
    }

    /** 经典 DTW（等长序列，无窗口限制）。 */
    private fun dtw(a: List<HandwritingPoint>, b: List<HandwritingPoint>): Float {
        val n = a.size
        val m = b.size
        if (n == 0 || m == 0) return Float.MAX_VALUE
        val cost = Array(n) { FloatArray(m) }
        for (i in 0 until n) {
            for (j in 0 until m) {
                val d = hypot(a[i].x - b[j].x, a[i].y - b[j].y)
                cost[i][j] = d + when {
                    i == 0 && j == 0 -> 0f
                    i == 0 -> cost[i][j - 1]
                    j == 0 -> cost[i - 1][j]
                    else -> kotlin.math.min(
                        cost[i - 1][j - 1],
                        kotlin.math.min(cost[i - 1][j], cost[i][j - 1]),
                    )
                }
            }
        }
        // 用路径长度归一化，避免短笔画天然占便宜。
        return cost[n - 1][m - 1] / (n + m)
    }

    /** 把所有点按整体包围盒缩放到「长边 = 1、左上角贴 0」，消除写多大 / 写在哪的影响。 */
    private fun normalize(strokes: List<List<HandwritingPoint>>): List<List<HandwritingPoint>>? {
        val all = strokes.flatten()
        if (all.isEmpty()) return null
        val minX = all.minOf { it.x }
        val maxX = all.maxOf { it.x }
        val minY = all.minOf { it.y }
        val maxY = all.maxOf { it.y }
        val width = maxX - minX
        val height = maxY - minY
        val scale = if (width >= height) width else height
        if (scale <= 0f) return null
        return strokes.map { stroke ->
            stroke.map { HandwritingPoint((it.x - minX) / scale, (it.y - minY) / scale) }
        }
    }

    private fun pathLength(points: List<HandwritingPoint>): Float {
        var total = 0f
        for (index in 1 until points.size) {
            total += hypot(points[index].x - points[index - 1].x, points[index].y - points[index - 1].y)
        }
        return total
    }

    /** 按弧长把一条笔画重采样成 [count] 个等距点。 */
    private fun resample(points: List<HandwritingPoint>, count: Int): List<HandwritingPoint> {
        if (points.isEmpty()) return List(count) { HandwritingPoint(0f, 0f) }
        if (points.size == 1) return List(count) { points[0] }

        val cumulative = FloatArray(points.size)
        for (index in 1 until points.size) {
            cumulative[index] = cumulative[index - 1] +
                hypot(points[index].x - points[index - 1].x, points[index].y - points[index - 1].y)
        }
        val total = cumulative.last()
        if (total <= 0f) return List(count) { points[0] }

        val result = ArrayList<HandwritingPoint>(count)
        var cursor = 1
        for (step in 0 until count) {
            val target = total * step / (count - 1).coerceAtLeast(1)
            while (cursor < points.size - 1 && cumulative[cursor] < target) cursor++
            val previous = cumulative[cursor - 1]
            val span = cumulative[cursor] - previous
            val ratio = if (span <= 0f) 0f else (target - previous) / span
            result += HandwritingPoint(
                points[cursor - 1].x + (points[cursor].x - points[cursor - 1].x) * ratio,
                points[cursor - 1].y + (points[cursor].y - points[cursor - 1].y) * ratio,
            )
        }
        return result
    }
}

// ─────────────────────────── 模板 ───────────────────────────

private fun stroke(vararg points: Pair<Float, Float>): List<HandwritingPoint> =
    points.map { HandwritingPoint(it.first, it.second) }

/**
 * 26 个小写字母的「理想笔迹」。坐标系与归一化后的用户笔迹一致：
 * x 向右、y 向下，范围 0..1。
 */
private val TEMPLATES: Map<Char, List<List<HandwritingPoint>>> = mapOf(
    'a' to listOf(stroke(0.75f to 0.35f, 0.5f to 0.2f, 0.25f to 0.35f, 0.2f to 0.6f, 0.35f to 0.8f, 0.6f to 0.75f, 0.75f to 0.5f, 0.75f to 0.85f)),
    'b' to listOf(
        stroke(0.3f to 0.05f, 0.3f to 0.9f),
        stroke(0.3f to 0.55f, 0.55f to 0.4f, 0.75f to 0.55f, 0.75f to 0.75f, 0.55f to 0.9f, 0.3f to 0.85f),
    ),
    'c' to listOf(stroke(0.78f to 0.25f, 0.55f to 0.12f, 0.28f to 0.22f, 0.2f to 0.5f, 0.3f to 0.78f, 0.58f to 0.88f, 0.8f to 0.75f)),
    'd' to listOf(
        stroke(0.72f to 0.2f, 0.72f to 0.9f),
        stroke(0.72f to 0.55f, 0.5f to 0.38f, 0.28f to 0.5f, 0.22f to 0.7f, 0.35f to 0.86f, 0.6f to 0.85f, 0.72f to 0.7f),
    ),
    'e' to listOf(stroke(0.25f to 0.55f, 0.75f to 0.55f, 0.7f to 0.3f, 0.45f to 0.2f, 0.25f to 0.35f, 0.2f to 0.62f, 0.35f to 0.85f, 0.6f to 0.88f, 0.78f to 0.78f)),
    'f' to listOf(
        stroke(0.6f to 0.1f, 0.42f to 0.15f, 0.35f to 0.4f, 0.35f to 0.9f),
        stroke(0.2f to 0.45f, 0.6f to 0.45f),
    ),
    'g' to listOf(
        stroke(0.72f to 0.35f, 0.5f to 0.2f, 0.28f to 0.35f, 0.25f to 0.6f, 0.45f to 0.75f, 0.7f to 0.62f, 0.72f to 0.32f),
        stroke(0.72f to 0.6f, 0.68f to 0.9f, 0.5f to 1.0f, 0.3f to 0.92f),
    ),
    'h' to listOf(
        stroke(0.3f to 0.05f, 0.3f to 0.9f),
        stroke(0.3f to 0.42f, 0.5f to 0.28f, 0.7f to 0.42f, 0.7f to 0.9f),
    ),
    'i' to listOf(
        stroke(0.5f to 0.35f, 0.5f to 0.85f),
        stroke(0.5f to 0.1f, 0.5f to 0.12f),
    ),
    'j' to listOf(
        stroke(0.55f to 0.35f, 0.55f to 0.85f, 0.42f to 1.0f, 0.25f to 0.92f),
        stroke(0.55f to 0.1f, 0.55f to 0.12f),
    ),
    'k' to listOf(
        stroke(0.3f to 0.05f, 0.3f to 0.9f),
        stroke(0.75f to 0.3f, 0.32f to 0.6f),
        stroke(0.42f to 0.55f, 0.8f to 0.9f),
    ),
    'l' to listOf(stroke(0.5f to 0.05f, 0.5f to 0.9f)),
    'm' to listOf(
        stroke(0.2f to 0.9f, 0.2f to 0.3f, 0.35f to 0.18f, 0.5f to 0.35f, 0.5f to 0.9f),
        stroke(0.5f to 0.35f, 0.65f to 0.18f, 0.8f to 0.35f, 0.8f to 0.9f),
    ),
    'n' to listOf(stroke(0.3f to 0.9f, 0.3f to 0.32f, 0.5f to 0.18f, 0.7f to 0.34f, 0.7f to 0.9f)),
    'o' to listOf(stroke(0.5f to 0.15f, 0.75f to 0.35f, 0.72f to 0.68f, 0.5f to 0.86f, 0.28f to 0.68f, 0.25f to 0.35f, 0.5f to 0.15f)),
    'p' to listOf(
        stroke(0.3f to 0.3f, 0.3f to 1.0f),
        stroke(0.3f to 0.5f, 0.55f to 0.34f, 0.75f to 0.5f, 0.7f to 0.7f, 0.45f to 0.78f, 0.3f to 0.7f),
    ),
    'q' to listOf(
        stroke(0.72f to 0.35f, 0.5f to 0.2f, 0.28f to 0.35f, 0.25f to 0.6f, 0.45f to 0.78f, 0.7f to 0.65f, 0.72f to 0.3f),
        stroke(0.7f to 0.3f, 0.74f to 0.95f),
    ),
    'r' to listOf(
        stroke(0.35f to 0.9f, 0.35f to 0.32f),
        stroke(0.35f to 0.5f, 0.55f to 0.28f, 0.75f to 0.34f),
    ),
    's' to listOf(stroke(0.75f to 0.25f, 0.5f to 0.12f, 0.28f to 0.26f, 0.35f to 0.45f, 0.62f to 0.55f, 0.73f to 0.7f, 0.6f to 0.88f, 0.32f to 0.9f, 0.22f to 0.8f)),
    't' to listOf(
        stroke(0.5f to 0.1f, 0.5f to 0.85f, 0.65f to 0.92f),
        stroke(0.28f to 0.35f, 0.72f to 0.35f),
    ),
    'u' to listOf(stroke(0.3f to 0.28f, 0.3f to 0.7f, 0.45f to 0.88f, 0.65f to 0.8f, 0.7f to 0.28f)),
    'v' to listOf(stroke(0.28f to 0.28f, 0.5f to 0.88f, 0.72f to 0.28f)),
    'w' to listOf(stroke(0.2f to 0.28f, 0.32f to 0.85f, 0.5f to 0.5f, 0.68f to 0.85f, 0.8f to 0.28f)),
    'x' to listOf(
        stroke(0.28f to 0.3f, 0.72f to 0.88f),
        stroke(0.72f to 0.3f, 0.28f to 0.88f),
    ),
    'y' to listOf(
        stroke(0.3f to 0.28f, 0.5f to 0.58f),
        stroke(0.72f to 0.28f, 0.45f to 0.95f, 0.3f to 1.0f),
    ),
    'z' to listOf(stroke(0.28f to 0.3f, 0.72f to 0.3f, 0.3f to 0.85f, 0.75f to 0.85f)),
)
