package com.starpiece.typen.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test

/**
 * [DrawingYieldWindow.isOpen] — 첫 down 뒤 100 ms 이하이고 그리는 손가락이 첫 down 위치에서 slop(여기서 8 px)을 넘지
 * 않았으면 열려 있다. 거리는 유클리드다.
 *
 * | 경과 ms | 첫 down → 이 프레임 위치 | 기대 |
 * |---|---|---|
 * | 0 | (0,0) → (0,0) | 열림 |
 * | 100 | (0,0) → (8,0) — 거리 = slop | 열림(경계 포함) |
 * | 101 | (0,0) → (0,0) | 닫힘(시간) |
 * | 0 | (0,0) → (8.01,0) | 닫힘(이동) |
 * | 0 | (0,0) → (6,7) — 거리 √85 ≈ 9.22, 축별 최대 7 | 닫힘(축별 최대로 재면 열림이 된다) |
 *
 * [DrawingYieldWindow.isOpenForLasso] — 올가미 경로의 창은 시간만 본다: 50 · 100 ms 열림, 101 ms 닫힘. 같은 50 ms 에 slop 을 넘은
 * 위치면 [DrawingYieldWindow.isOpen] 은 닫힘이다(대조).
 */
class DrawingYieldWindowTest : BaseTest() {

    private val slop = 8f
    private val origin = PointPx(Px(0f), Px(0f))

    @Test
    fun `같은 프레임 제자리는 열려 있다`() {
        assertThat(DrawingYieldWindow.isOpen(0L, origin, PointPx(Px(0f), Px(0f)), Px(slop))).isTrue()
    }

    @Test
    fun `경과 100 ms 와 거리 slop 은 경계에 포함되어 열려 있다`() {
        assertThat(DrawingYieldWindow.isOpen(100L, origin, PointPx(Px(8f), Px(0f)), Px(slop))).isTrue()
    }

    @Test
    fun `경과 101 ms 면 닫힌다`() {
        assertThat(DrawingYieldWindow.isOpen(101L, origin, PointPx(Px(0f), Px(0f)), Px(slop))).isFalse()
    }

    @Test
    fun `slop 을 조금이라도 넘으면 닫힌다`() {
        assertThat(DrawingYieldWindow.isOpen(0L, origin, PointPx(Px(8.01f), Px(0f)), Px(slop))).isFalse()
    }

    @Test
    fun `대각 이동은 유클리드 거리로 잰다`() {
        assertThat(DrawingYieldWindow.isOpen(0L, origin, PointPx(Px(6f), Px(7f)), Px(slop))).isFalse()
    }

    @Test
    fun `올가미 창은 slop 을 넘어도 시간 안이면 열려 있다`() {
        assertThat(DrawingYieldWindow.isOpen(50L, origin, PointPx(Px(9f), Px(0f)), Px(slop))).isFalse()
        assertThat(DrawingYieldWindow.isOpenForLasso(50L)).isTrue()
        assertThat(DrawingYieldWindow.isOpenForLasso(100L)).isTrue()
    }

    @Test
    fun `올가미 창도 101 ms 면 닫힌다`() {
        assertThat(DrawingYieldWindow.isOpenForLasso(101L)).isFalse()
    }

    @Test
    fun `창 시간 한도는 100 ms 다`() {
        assertThat(DrawingYieldWindow.WINDOW_MILLIS).isEqualTo(100L)
    }
}
