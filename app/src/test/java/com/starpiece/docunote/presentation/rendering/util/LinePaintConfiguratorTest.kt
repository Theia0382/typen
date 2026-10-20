package com.starpiece.docunote.presentation.rendering.util

import android.graphics.DashPathEffect
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.shape.model.LineCap
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineJoin
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.presentation.export.PdfFormat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [LinePaintConfigurator] 단위 테스트 — LineStyle -> Paint 변환 SSoT 검증.
 *
 * 테스트 범위:
 * - pt -> px 두께 변환 (독립 리터럴 기대값 — 산식 비복제):
 *   - 2pt @ 160dpi => 4.444444…px
 *   - 2pt @ 72dpi => 2.0px — "PDF 에서 1pt = 1px = 1 PDF point" 정합의 자동화 anchor
 *     ([PdfFormat.RASTER_DPI] = 72f SSoT 정합)
 * - [LineCap] / [LineJoin] -> [Paint.Cap] / [Paint.Join] 전수 매핑
 * - dash 산식 ([LinePaintConfigurator.dashIntervals] — strokeWidth 배수 간격, 독립 리터럴)
 * - [DashPathEffect] 적용/해제 (SOLID 이면 null)
 * - 풀링 Paint per-call 전 필드 재설정 (속성 누수 차단)
 * - `paint.style` / `isAntiAlias` 비접촉 계약 (호출측 소유)
 */
@RunWith(RobolectricTestRunner::class)
class LinePaintConfiguratorTest : BaseTest() {

    /** strokeWidth float 비교 허용 오차. */
    private val tolerance = 1e-4f

    private fun newStrokePaint(): Paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
    }

    // ─────────────────────────────────────────────────────────────────────────
    // pt -> px 두께 변환 — 독립 리터럴 기대값 (산식 비복제)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `LPC-1 — 2pt @ 160dpi 는 4_444444px 로 변환된다`() {
        val paint = newStrokePaint()

        LinePaintConfigurator.configure(paint, LineStyle(width = 2f), dpi = 160f)

        // 독립 리터럴: 2pt = 2/72 inch, 160dpi => 4.444444…px (산식 재유도 금지).
        assertThat(paint.strokeWidth).isWithin(tolerance).of(4.444444f)
    }

    @Test
    fun `LPC-2 — 2pt @ 72dpi 는 정확히 2_0px — PDF 1pt = 1px anchor`() {
        val paint = newStrokePaint()

        LinePaintConfigurator.configure(
            paint, LineStyle(width = 2f), dpi = PdfFormat.RASTER_DPI
        )

        // PDF DPI SSoT 가 72f 임을 함께 고정 — "PDF 에서 1pt = 1px = 1 PDF point" 정합.
        assertThat(PdfFormat.RASTER_DPI).isEqualTo(72f)
        assertThat(paint.strokeWidth).isEqualTo(2.0f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // color / cap / join 매핑
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `LPC-3 — color 가 Paint 에 적용된다`() {
        val paint = newStrokePaint()

        LinePaintConfigurator.configure(paint, LineStyle(color = 0xFF112233.toInt()), dpi = 160f)

        assertThat(paint.color).isEqualTo(0xFF112233.toInt())
    }

    @Test
    fun `LPC-4 — LineCap 3종이 Paint Cap 으로 전수 매핑된다`() {
        val paint = newStrokePaint()

        LinePaintConfigurator.configure(paint, LineStyle(capStyle = LineCap.BUTT), dpi = 160f)
        assertThat(paint.strokeCap).isEqualTo(Paint.Cap.BUTT)

        LinePaintConfigurator.configure(paint, LineStyle(capStyle = LineCap.ROUND), dpi = 160f)
        assertThat(paint.strokeCap).isEqualTo(Paint.Cap.ROUND)

        LinePaintConfigurator.configure(paint, LineStyle(capStyle = LineCap.SQUARE), dpi = 160f)
        assertThat(paint.strokeCap).isEqualTo(Paint.Cap.SQUARE)
    }

    @Test
    fun `LPC-5 — LineJoin 3종이 Paint Join 으로 전수 매핑된다`() {
        val paint = newStrokePaint()

        LinePaintConfigurator.configure(paint, LineStyle(joinStyle = LineJoin.MITER), dpi = 160f)
        assertThat(paint.strokeJoin).isEqualTo(Paint.Join.MITER)

        LinePaintConfigurator.configure(paint, LineStyle(joinStyle = LineJoin.ROUND), dpi = 160f)
        assertThat(paint.strokeJoin).isEqualTo(Paint.Join.ROUND)

        LinePaintConfigurator.configure(paint, LineStyle(joinStyle = LineJoin.BEVEL), dpi = 160f)
        assertThat(paint.strokeJoin).isEqualTo(Paint.Join.BEVEL)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // dash 산식 — strokeWidth 배수 간격 (독립 리터럴)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `LPC-6 — dashIntervals DASH 는 sw x4, sw x2 간격이다`() {
        // 독립 리터럴: sw=2 기준 DASH => [8, 4].
        assertThat(LinePaintConfigurator.dashIntervals(LineDash.DASH, strokeWidthPx = 2f))
            .usingExactEquality()
            .containsExactly(8f, 4f)
            .inOrder()
    }

    @Test
    fun `LPC-7 — dashIntervals DOT 는 sw, sw x2 간격이다`() {
        // 독립 리터럴: sw=2 기준 DOT => [2, 4].
        assertThat(LinePaintConfigurator.dashIntervals(LineDash.DOT, strokeWidthPx = 2f))
            .usingExactEquality()
            .containsExactly(2f, 4f)
            .inOrder()
    }

    @Test
    fun `LPC-8 — dashIntervals DASH_DOT 는 sw x4, sw x2, sw, sw x2 간격이다`() {
        // 독립 리터럴: sw=2 기준 DASH_DOT => [8, 4, 2, 4].
        assertThat(LinePaintConfigurator.dashIntervals(LineDash.DASH_DOT, strokeWidthPx = 2f))
            .usingExactEquality()
            .containsExactly(8f, 4f, 2f, 4f)
            .inOrder()
    }

    @Test
    fun `LPC-9 — dashIntervals SOLID 는 null 이다`() {
        assertThat(LinePaintConfigurator.dashIntervals(LineDash.SOLID, strokeWidthPx = 2f))
            .isNull()
    }

    @Test
    fun `LPC-10 — configure 는 DASH 에 DashPathEffect 를 적용하고 SOLID 에 null 해제한다`() {
        val paint = newStrokePaint()

        LinePaintConfigurator.configure(
            paint, LineStyle(dashPattern = LineDash.DASH), dpi = 160f
        )
        assertThat(paint.pathEffect).isInstanceOf(DashPathEffect::class.java)

        // 같은 풀링 Paint 재구성 — SOLID 가 이전 DASH 의 pathEffect 를 해제해야 한다.
        LinePaintConfigurator.configure(
            paint, LineStyle(dashPattern = LineDash.SOLID), dpi = 160f
        )
        assertThat(paint.pathEffect).isNull()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 풀링 Paint per-call 전 필드 재설정 + style/antiAlias 비접촉 계약
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `LPC-11 — 풀링 Paint 재구성 시 모든 per-element 속성이 두 번째 스타일로 재설정된다`() {
        val paint = newStrokePaint()

        LinePaintConfigurator.configure(
            paint,
            LineStyle(
                color = 0xFFFF0000.toInt(),
                width = 2f,
                dashPattern = LineDash.DASH,
                capStyle = LineCap.SQUARE,
                joinStyle = LineJoin.BEVEL
            ),
            dpi = 72f
        )

        LinePaintConfigurator.configure(
            paint,
            LineStyle(
                color = 0xFF0000FF.toInt(),
                width = 1f,
                dashPattern = LineDash.SOLID,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            ),
            dpi = 72f
        )

        // 두 번째 스타일 값만 남는다 (첫 스타일 누수 0).
        assertThat(paint.color).isEqualTo(0xFF0000FF.toInt())
        assertThat(paint.strokeWidth).isEqualTo(1.0f)
        assertThat(paint.pathEffect).isNull()
        assertThat(paint.strokeCap).isEqualTo(Paint.Cap.ROUND)
        assertThat(paint.strokeJoin).isEqualTo(Paint.Join.ROUND)
    }

    @Test
    fun `LPC-12 — configure 는 paint style 과 isAntiAlias 를 건드리지 않는다`() {
        // 계약-반대값 초기화 — configure 가 STROKE / antiAlias=true 를 "설정" 하는
        // 비접촉 위반 회귀가 들어오면 본 단언이 RED 가 되도록 관측 가능하게 구성한다
        // (계약 기대값으로 초기화하면 동일-값 설정 회귀를 구분 관측할 수 없다).
        val paint = Paint().apply {
            style = Paint.Style.FILL
            isAntiAlias = false
        }

        LinePaintConfigurator.configure(paint, LineStyle(), dpi = 160f)

        // 호출측 소유 계약 — configure 후에도 호출측이 설정한 값이 그대로 보존된다.
        assertThat(paint.style).isEqualTo(Paint.Style.FILL)
        assertThat(paint.isAntiAlias).isFalse()
    }

    @Test
    fun `LPC-cap-join — 선 끝 · 연결 대응 함수는 세 값씩 대응한다`() {
        assertThat(LinePaintConfigurator.paintCap(LineCap.BUTT)).isEqualTo(Paint.Cap.BUTT)
        assertThat(LinePaintConfigurator.paintCap(LineCap.ROUND)).isEqualTo(Paint.Cap.ROUND)
        assertThat(LinePaintConfigurator.paintCap(LineCap.SQUARE)).isEqualTo(Paint.Cap.SQUARE)
        assertThat(LinePaintConfigurator.paintJoin(LineJoin.MITER)).isEqualTo(Paint.Join.MITER)
        assertThat(LinePaintConfigurator.paintJoin(LineJoin.ROUND)).isEqualTo(Paint.Join.ROUND)
        assertThat(LinePaintConfigurator.paintJoin(LineJoin.BEVEL)).isEqualTo(Paint.Join.BEVEL)
    }
}
