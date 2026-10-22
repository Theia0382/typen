package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.layout.PageSide
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.layout.screenLengthToContentPx
import org.junit.Test

/**
 * 경계 막힘 하이라이트의 기하 — 접촉 구간 [contactSpanEmu] 와 빛 선분 [boundaryGlowSegment].
 *
 * 페이지 A4 세로 `(0, 0)-(7 560 000, 10 692 000)` EMU. dpi 72 에서 1 px = 12 700 EMU 이라 페이지는 595.2756 × 841.8898 px 다.
 * 빛 선분 leg 는 페이지 원점 (100, 50) 이라 페이지 사각형이 `(100, 50)-(695.2756, 891.8898)` content px 다. 화면 규격은 density 2 ·
 * 배율 0.5 에서 빛 반지름 24 dp → 96 px. 기대값은 수기 리터럴이다.
 */
class BoundaryHighlightGeometryTest {

    private val a4 = RectEMU(0L, 0L, 7_560_000L, 10_692_000L)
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

    // ==================== boundaryGlowSegment ====================

    private val glowOrigin = PointPx(100f, 50f)

    @Test
    fun `화면 규격 환산 - density 2 배율 0점5 에서 빛 반지름 24 dp 는 96 px`() {
        assertThat(screenLengthToContentPx(BoundaryHighlightStyle.GLOW_RADIUS_DP * 2f, 0.5f)).isEqualTo(96f)
    }

    /** 오른쪽 변 — 구간 2 540 000 ~ 5 080 000 EMU = 200 ~ 400 px → 250 ~ 450. 배율은 그대로 싣는다. */
    @Test
    fun `boundaryGlowSegment - 오른쪽 변은 페이지 사각형 위 접촉 구간의 세로 범위다`() {
        val segment = boundaryGlowSegment(glowOrigin, a4, PageSide.RIGHT, 2_540_000L..5_080_000L, 72f, 0.6f)

        assertRect(segment.rect, RectPx(100f, 50f, 695.2756f, 891.8898f))
        assertThat(segment.side).isEqualTo(PageSide.RIGHT)
        assertThat(segment.from).isWithin(tolerance).of(250f)
        assertThat(segment.to).isWithin(tolerance).of(450f)
        assertThat(segment.alpha).isEqualTo(0.6f)
    }

    /** 위 변 — 구간 1 270 000 ~ 3 810 000 EMU = 100 ~ 300 px → 200 ~ 400 (가로 범위). */
    @Test
    fun `boundaryGlowSegment - 위 변은 접촉 구간의 가로 범위다`() {
        val segment = boundaryGlowSegment(glowOrigin, a4, PageSide.TOP, 1_270_000L..3_810_000L, 72f, 1f)

        assertThat(segment.side).isEqualTo(PageSide.TOP)
        assertThat(segment.from).isWithin(tolerance).of(200f)
        assertThat(segment.to).isWithin(tolerance).of(400f)
    }

    /** 길이 0 구간(경계가 변 범위 밖 — contactSpan 의 가까운 끝) — 시작 · 끝이 같은 점이다(그리기에서 끝 원 하나). */
    @Test
    fun `boundaryGlowSegment - 길이 0 구간은 시작과 끝이 같다`() {
        val segment = boundaryGlowSegment(glowOrigin, a4, PageSide.LEFT, 0L..0L, 72f, 1f)

        assertThat(segment.from).isWithin(tolerance).of(50f)
        assertThat(segment.to).isWithin(tolerance).of(50f)
    }

    private fun assertRect(actual: RectPx, expected: RectPx) {
        assertThat(actual.left).isWithin(tolerance).of(expected.left)
        assertThat(actual.top).isWithin(tolerance).of(expected.top)
        assertThat(actual.right).isWithin(tolerance).of(expected.right)
        assertThat(actual.bottom).isWithin(tolerance).of(expected.bottom)
    }
}
