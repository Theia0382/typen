package com.starpiece.typen.renderbaseline

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

/** [comparePixels] — 3 × 2 격자에서 손으로 센 수 · 사각형 · 채널 차와 비교한다. */
class PixelComparisonTest {

    private val gray = 0xFF101010.toInt()

    private fun grid(vararg changes: Pair<Int, Int>) =
        PixelGrid(3, 2, IntArray(6) { gray }.also { cells -> changes.forEach { (index, argb) -> cells[index] = argb } })

    @Test
    fun `같은 격자는 차이가 없다`() {
        assertThat(comparePixels(grid(), grid())).isNull()
    }

    @Test
    fun `한 화소의 한 채널이 3 만큼 달라도 자리와 크기를 알려 준다`() {
        // (2, 1) = 1 × 3 + 2 = 5 번째 칸. 빨강 0x10 → 0x13
        assertThat(comparePixels(grid(), grid(5 to 0xFF131010.toInt())))
            .isEqualTo(PixelDifference(count = 1, left = 2, top = 1, right = 2, bottom = 1, maxChannelDelta = 3))
    }

    @Test
    fun `알파만 달라도 다르다`() {
        // (0, 0) — 알파 0xFF → 0xFE
        assertThat(comparePixels(grid(), grid(0 to 0xFE101010.toInt())))
            .isEqualTo(PixelDifference(count = 1, left = 0, top = 0, right = 0, bottom = 0, maxChannelDelta = 1))
    }

    @Test
    fun `사각형은 다른 화소를 모두 담고 채널 차는 가장 큰 값이다`() {
        // (1, 0) 초록 0x10 → 0x20(차 16), (0, 1) 파랑 0x10 → 0x00(차 16) · 빨강 0x10 → 0x50(차 64)
        assertThat(comparePixels(grid(), grid(1 to 0xFF102010.toInt(), 3 to 0xFF501000.toInt())))
            .isEqualTo(PixelDifference(count = 2, left = 0, top = 0, right = 1, bottom = 1, maxChannelDelta = 64))
    }

    @Test
    fun `크기가 다르면 비교하지 않는다`() {
        assertThrows(IllegalArgumentException::class.java) {
            comparePixels(grid(), PixelGrid(2, 3, IntArray(6) { gray }))
        }
    }
}
