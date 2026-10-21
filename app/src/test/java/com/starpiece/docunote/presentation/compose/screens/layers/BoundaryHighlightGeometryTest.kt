package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.layout.PageSide
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.layout.screenLengthToContentPx
import org.junit.Test

/**
 * 경계 막힘 하이라이트의 기하 — 접촉 구간 [contactSpanEmu] 와 네온 사각형 [neonEdgeRects].
 *
 * 페이지 A4 세로 `(0, 0)-(7 560 000, 10 692 000)` EMU. dpi 72 에서 1 px = 12 700 EMU 이라 페이지는 595.2756 × 841.8898 px 다.
 * 화면 규격은 density 2 · 배율 0.5 에서 코어 3 dp → 12 px, 빛 16 dp → 64 px, 퍼짐 48 dp → 192 px. 기대값은 수기 리터럴이다.
 */
class BoundaryHighlightGeometryTest {

    private val a4 = RectEMU(0L, 0L, 7_560_000L, 10_692_000L)
    private val origin = PointPx(100f, 200f)
    private val tolerance = 0.001f

    // ==================== contactSpanEmu ====================

    @Test
    fun `contactSpan - 오른쪽 변은 접촉 경계의 세로 범위다`() {
        val span = contactSpanEmu(RectEMU(6_000_000L, 2_000_000L, 7_560_000L, 3_000_000L), a4, PageSide.RIGHT)

        assertThat(span).isEqualTo(2_000_000L..3_000_000L)
    }

    @Test
    fun `contactSpan - 페이지 위로 걸친 경계는 페이지 변 안으로 자른다`() {
        val span = contactSpanEmu(RectEMU(6_000_000L, -500_000L, 7_560_000L, 1_000_000L), a4, PageSide.RIGHT)

        assertThat(span).isEqualTo(0L..1_000_000L)
    }

    @Test
    fun `contactSpan - 페이지 변 범위 밖 경계는 가까운 끝의 길이 0 구간이다`() {
        val span = contactSpanEmu(RectEMU(6_000_000L, -900_000L, 7_560_000L, -100_000L), a4, PageSide.LEFT)

        assertThat(span).isEqualTo(0L..0L)
    }

    @Test
    fun `contactSpan - 위 변은 접촉 경계의 가로 범위다`() {
        val span = contactSpanEmu(RectEMU(1_000_000L, -200_000L, 2_000_000L, 800_000L), a4, PageSide.TOP)

        assertThat(span).isEqualTo(1_000_000L..2_000_000L)
    }

    // ==================== neonEdgeRects ====================

    @Test
    fun `화면 규격 환산 - density 2 배율 0점5 에서 3 16 48 dp 는 12 64 192 px`() {
        assertThat(screenLengthToContentPx(BoundaryHighlightStyle.CORE_WIDTH_DP * 2f, 0.5f)).isEqualTo(12f)
        assertThat(screenLengthToContentPx(BoundaryHighlightStyle.GLOW_WIDTH_DP * 2f, 0.5f)).isEqualTo(64f)
        assertThat(screenLengthToContentPx(BoundaryHighlightStyle.SPREAD_DP * 2f, 0.5f)).isEqualTo(192f)
    }

    /**
     * 오른쪽 변 — 변 x = 100 + 595.2756 = 695.2756. 코어 695.2756 ~ 707.2756, 빛 707.2756 ~ 771.2756. 구간 2 000 000 ~ 3 000 000
     * EMU = 157.4803 ~ 236.2205 px → 357.4803 ~ 436.2205. 퍼짐 192 를 넓히면 165.4803 ~ 628.2205 이고, 페이지 위 변 200 에서
     * 잘린다.
     */
    @Test
    fun `neonEdgeRects - 오른쪽 변은 용지 바깥 오른쪽으로 코어와 빛을 둔다`() {
        val rects = neonEdgeRects(origin, a4, PageSide.RIGHT, 2_000_000L..3_000_000L, 72f, 12f, 64f, 192f)

        assertRect(rects.core, RectPx(695.2756f, 200f, 707.2756f, 628.2205f))
        assertRect(rects.glow, RectPx(707.2756f, 200f, 771.2756f, 628.2205f))
        assertThat(rects.alongEdgeIsVertical).isTrue()
        assertThat(rects.fadeInStart).isWithin(tolerance).of(165.4803f)
        assertThat(rects.solidStart).isWithin(tolerance).of(357.4803f)
        assertThat(rects.solidEnd).isWithin(tolerance).of(436.2205f)
        assertThat(rects.fadeOutEnd).isWithin(tolerance).of(628.2205f)
        assertThat(rects.glowFrom).isWithin(tolerance).of(707.2756f)
        assertThat(rects.glowTo).isWithin(tolerance).of(771.2756f)
    }

    /** 왼쪽 변 — 변 x = 100. 코어 88 ~ 100, 빛 24 ~ 88(바깥 = 왼쪽), 빛 그라데이션은 88 에서 24 로. */
    @Test
    fun `neonEdgeRects - 왼쪽 변은 용지 바깥 왼쪽으로 둔다`() {
        val rects = neonEdgeRects(origin, a4, PageSide.LEFT, 2_000_000L..3_000_000L, 72f, 12f, 64f, 192f)

        assertRect(rects.core, RectPx(88f, 200f, 100f, 628.2205f))
        assertRect(rects.glow, RectPx(24f, 200f, 88f, 628.2205f))
        assertThat(rects.glowFrom).isWithin(tolerance).of(88f)
        assertThat(rects.glowTo).isWithin(tolerance).of(24f)
    }

    /**
     * 위 변 — 변 y = 200. 코어 188 ~ 200, 빛 124 ~ 188. 구간 1 000 000 ~ 2 000 000 EMU = 78.7402 ~ 157.4803 px → 178.7402 ~
     * 257.4803. 퍼짐을 넓힌 −13.2598 은 페이지 왼쪽 변 100 에서 잘리고 449.4803 은 그대로다.
     */
    @Test
    fun `neonEdgeRects - 위 변은 용지 바깥 위로 두고 변 방향은 가로다`() {
        val rects = neonEdgeRects(origin, a4, PageSide.TOP, 1_000_000L..2_000_000L, 72f, 12f, 64f, 192f)

        assertRect(rects.core, RectPx(100f, 188f, 449.4803f, 200f))
        assertRect(rects.glow, RectPx(100f, 124f, 449.4803f, 188f))
        assertThat(rects.alongEdgeIsVertical).isFalse()
        assertThat(rects.fadeInStart).isWithin(tolerance).of(-13.2598f)
        assertThat(rects.solidStart).isWithin(tolerance).of(178.7402f)
    }

    /** 아래 변 — 변 y = 200 + 841.8898 = 1 041.8898. 코어 1 041.8898 ~ 1 053.8898, 빛 1 053.8898 ~ 1 117.8898. */
    @Test
    fun `neonEdgeRects - 아래 변은 용지 바깥 아래로 둔다`() {
        val rects = neonEdgeRects(origin, a4, PageSide.BOTTOM, 1_000_000L..2_000_000L, 72f, 12f, 64f, 192f)

        assertThat(rects.core.top).isWithin(tolerance).of(1_041.8898f)
        assertThat(rects.core.bottom).isWithin(tolerance).of(1_053.8898f)
        assertThat(rects.glow.top).isWithin(tolerance).of(1_053.8898f)
        assertThat(rects.glow.bottom).isWithin(tolerance).of(1_117.8898f)
    }

    private fun assertRect(actual: RectPx, expected: RectPx) {
        assertThat(actual.left).isWithin(tolerance).of(expected.left)
        assertThat(actual.top).isWithin(tolerance).of(expected.top)
        assertThat(actual.right).isWithin(tolerance).of(expected.right)
        assertThat(actual.bottom).isWithin(tolerance).of(expected.bottom)
    }
}
