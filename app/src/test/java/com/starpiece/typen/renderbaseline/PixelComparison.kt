package com.starpiece.typen.renderbaseline

import kotlin.math.abs

/** ARGB 화소 격자 — [argb] 는 위에서 아래로, 왼쪽에서 오른쪽으로 놓인다. */
internal class PixelGrid(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(argb.size == width * height) { "화소 수가 크기와 다르다: ${argb.size} != $width x $height" }
    }
}

/**
 * 두 격자의 차이 — 다른 화소가 하나라도 있을 때만 만든다.
 *
 * @property count 다른 화소 수
 * @property left 다른 화소를 모두 담는 가장 작은 사각형. 네 변의 화소를 포함한다
 * @property maxChannelDelta 알파 · 빨강 · 초록 · 파랑 가운데 가장 크게 벌어진 값
 */
internal data class PixelDifference(
    val count: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val maxChannelDelta: Int,
)

/**
 * 두 격자를 화소마다 비교한다 — 같으면 null. 허용 오차가 없다.
 *
 * @throws IllegalArgumentException 크기가 다른 경우
 */
internal fun comparePixels(expected: PixelGrid, actual: PixelGrid): PixelDifference? {
    require(expected.width == actual.width && expected.height == actual.height) {
        "크기가 다르다: ${expected.width} x ${expected.height} != ${actual.width} x ${actual.height}"
    }
    var count = 0
    var left = Int.MAX_VALUE
    var top = Int.MAX_VALUE
    var right = -1
    var bottom = -1
    var maxChannelDelta = 0
    for (i in expected.argb.indices) {
        val before = expected.argb[i]
        val after = actual.argb[i]
        if (before == after) continue
        val x = i % expected.width
        val y = i / expected.width
        count++
        left = minOf(left, x)
        top = minOf(top, y)
        right = maxOf(right, x)
        bottom = maxOf(bottom, y)
        for (shift in 0..24 step 8) {
            maxChannelDelta = maxOf(maxChannelDelta, abs((before ushr shift and 0xFF) - (after ushr shift and 0xFF)))
        }
    }
    return if (count == 0) null else PixelDifference(count, left, top, right, bottom, maxChannelDelta)
}
