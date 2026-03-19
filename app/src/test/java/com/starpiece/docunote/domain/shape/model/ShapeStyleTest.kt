package com.starpiece.docunote.domain.shape.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test

/**
 * ShapeStyle 및 관련 스타일 타입 단위 테스트 (DOCUNOTE-21 Stage 11)
 *
 * 테스트 범위:
 * - ShapeStyle: 기본값, with* 메서드, DEFAULT 상수, copy
 * - LineStyle: 기본값, 프로퍼티
 * - FillStyle: 기본값, 프로퍼티
 * - LineDash: toDashIntervals()
 * - LineCap, LineJoin, FillType: enum 값 확인
 */
class ShapeStyleTest : BaseTest() {

    // ========================================================================
    // ShapeStyle 기본값 테스트
    // ========================================================================

    @Test
    fun `DEFAULT style has black 2pt solid line and no fill`() {
        val style = ShapeStyle.DEFAULT

        assertThat(style.lineStyle.color).isEqualTo(LineStyle.DEFAULT_BLACK)
        assertThat(style.lineStyle.width).isEqualTo(2.0f)
        assertThat(style.lineStyle.dashPattern).isEqualTo(LineDash.SOLID)
        assertThat(style.lineStyle.capStyle).isEqualTo(LineCap.ROUND)
        assertThat(style.lineStyle.joinStyle).isEqualTo(LineJoin.ROUND)
        assertThat(style.fillStyle.type).isEqualTo(FillType.NONE)
        assertThat(style.fillStyle.alpha).isEqualTo(255)
    }

    @Test
    fun `default constructor equals DEFAULT`() {
        val style = ShapeStyle()

        assertThat(style).isEqualTo(ShapeStyle.DEFAULT)
    }

    // ========================================================================
    // ShapeStyle with* 메서드 테스트
    // ========================================================================

    @Test
    fun `withLineColor changes line color only`() {
        val original = ShapeStyle.DEFAULT
        val red = 0xFFFF0000.toInt()

        val updated = original.withLineColor(red)

        assertThat(updated.lineStyle.color).isEqualTo(red)
        assertThat(updated.lineStyle.width).isEqualTo(original.lineStyle.width)
        assertThat(updated.lineStyle.dashPattern).isEqualTo(original.lineStyle.dashPattern)
        assertThat(updated.fillStyle).isEqualTo(original.fillStyle)
    }

    @Test
    fun `withLineWidth changes line width only`() {
        val original = ShapeStyle.DEFAULT

        val updated = original.withLineWidth(5.0f)

        assertThat(updated.lineStyle.width).isEqualTo(5.0f)
        assertThat(updated.lineStyle.color).isEqualTo(original.lineStyle.color)
        assertThat(updated.fillStyle).isEqualTo(original.fillStyle)
    }

    @Test
    fun `withFillColor sets fill type to SOLID and changes color`() {
        val original = ShapeStyle.DEFAULT
        val blue = 0xFF0000FF.toInt()

        val updated = original.withFillColor(blue)

        assertThat(updated.fillStyle.type).isEqualTo(FillType.SOLID)
        assertThat(updated.fillStyle.color).isEqualTo(blue)
        assertThat(updated.lineStyle).isEqualTo(original.lineStyle)
    }

    @Test
    fun `withFillType changes fill type only`() {
        val original = ShapeStyle.DEFAULT

        val updated = original.withFillType(FillType.SOLID)

        assertThat(updated.fillStyle.type).isEqualTo(FillType.SOLID)
        assertThat(updated.fillStyle.color).isEqualTo(original.fillStyle.color)
        assertThat(updated.lineStyle).isEqualTo(original.lineStyle)
    }

    @Test
    fun `withDashPattern changes dash pattern only`() {
        val original = ShapeStyle.DEFAULT

        val updated = original.withDashPattern(LineDash.DASH)

        assertThat(updated.lineStyle.dashPattern).isEqualTo(LineDash.DASH)
        assertThat(updated.lineStyle.color).isEqualTo(original.lineStyle.color)
        assertThat(updated.lineStyle.width).isEqualTo(original.lineStyle.width)
        assertThat(updated.fillStyle).isEqualTo(original.fillStyle)
    }

    @Test
    fun `chained with calls produce correct result`() {
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()

        val style = ShapeStyle.DEFAULT
            .withLineColor(red)
            .withLineWidth(4.0f)
            .withFillColor(blue)
            .withDashPattern(LineDash.DASH_DOT)

        assertThat(style.lineStyle.color).isEqualTo(red)
        assertThat(style.lineStyle.width).isEqualTo(4.0f)
        assertThat(style.lineStyle.dashPattern).isEqualTo(LineDash.DASH_DOT)
        assertThat(style.fillStyle.type).isEqualTo(FillType.SOLID)
        assertThat(style.fillStyle.color).isEqualTo(blue)
    }

    @Test
    fun `with methods do not mutate original`() {
        val original = ShapeStyle.DEFAULT

        original.withLineColor(0xFFFF0000.toInt())
        original.withLineWidth(10f)
        original.withFillColor(0xFF00FF00.toInt())

        assertThat(original).isEqualTo(ShapeStyle.DEFAULT)
    }

    // ========================================================================
    // LineStyle 테스트
    // ========================================================================

    @Test
    fun `LineStyle default values`() {
        val line = LineStyle()

        assertThat(line.color).isEqualTo(0xFF000000.toInt())
        assertThat(line.width).isEqualTo(2.0f)
        assertThat(line.dashPattern).isEqualTo(LineDash.SOLID)
        assertThat(line.capStyle).isEqualTo(LineCap.ROUND)
        assertThat(line.joinStyle).isEqualTo(LineJoin.ROUND)
    }

    @Test
    fun `LineStyle custom values`() {
        val line = LineStyle(
            color = 0xFFFF0000.toInt(),
            width = 5.0f,
            dashPattern = LineDash.DASH,
            capStyle = LineCap.BUTT,
            joinStyle = LineJoin.MITER
        )

        assertThat(line.color).isEqualTo(0xFFFF0000.toInt())
        assertThat(line.width).isEqualTo(5.0f)
        assertThat(line.dashPattern).isEqualTo(LineDash.DASH)
        assertThat(line.capStyle).isEqualTo(LineCap.BUTT)
        assertThat(line.joinStyle).isEqualTo(LineJoin.MITER)
    }

    @Test
    fun `LineStyle DEFAULT_BLACK is opaque black`() {
        assertThat(LineStyle.DEFAULT_BLACK).isEqualTo(0xFF000000.toInt())
    }

    // ========================================================================
    // FillStyle 테스트
    // ========================================================================

    @Test
    fun `FillStyle default is no fill`() {
        val fill = FillStyle()

        assertThat(fill.type).isEqualTo(FillType.NONE)
        assertThat(fill.color).isEqualTo(0xFFFFFFFF.toInt())
        assertThat(fill.alpha).isEqualTo(255)
    }

    @Test
    fun `FillStyle DEFAULT_WHITE is opaque white`() {
        assertThat(FillStyle.DEFAULT_WHITE).isEqualTo(0xFFFFFFFF.toInt())
    }

    @Test
    fun `FillStyle custom values`() {
        val fill = FillStyle(
            type = FillType.SOLID,
            color = 0xFF00FF00.toInt(),
            alpha = 128
        )

        assertThat(fill.type).isEqualTo(FillType.SOLID)
        assertThat(fill.color).isEqualTo(0xFF00FF00.toInt())
        assertThat(fill.alpha).isEqualTo(128)
    }

    // ========================================================================
    // LineDash.toDashIntervals() 테스트
    // ========================================================================

    @Test
    fun `SOLID toDashIntervals returns null`() {
        assertThat(LineDash.SOLID.toDashIntervals(2.0f)).isNull()
    }

    @Test
    fun `DASH toDashIntervals returns correct intervals`() {
        val intervals = LineDash.DASH.toDashIntervals(2.0f)

        assertThat(intervals).isNotNull()
        assertThat(intervals!!.size).isEqualTo(2)
        assertThat(intervals[0]).isEqualTo(8.0f)  // strokeWidth * 4
        assertThat(intervals[1]).isEqualTo(4.0f)  // strokeWidth * 2
    }

    @Test
    fun `DOT toDashIntervals returns correct intervals`() {
        val intervals = LineDash.DOT.toDashIntervals(3.0f)

        assertThat(intervals).isNotNull()
        assertThat(intervals!!.size).isEqualTo(2)
        assertThat(intervals[0]).isEqualTo(3.0f)  // strokeWidth
        assertThat(intervals[1]).isEqualTo(6.0f)  // strokeWidth * 2
    }

    @Test
    fun `DASH_DOT toDashIntervals returns correct 4-element intervals`() {
        val intervals = LineDash.DASH_DOT.toDashIntervals(2.0f)

        assertThat(intervals).isNotNull()
        assertThat(intervals!!.size).isEqualTo(4)
        assertThat(intervals[0]).isEqualTo(8.0f)   // strokeWidth * 4
        assertThat(intervals[1]).isEqualTo(4.0f)   // strokeWidth * 2
        assertThat(intervals[2]).isEqualTo(2.0f)   // strokeWidth
        assertThat(intervals[3]).isEqualTo(4.0f)   // strokeWidth * 2
    }

    // ========================================================================
    // enum 값 확인 테스트
    // ========================================================================

    @Test
    fun `LineCap has 3 values`() {
        assertThat(LineCap.entries).hasSize(3)
        assertThat(LineCap.entries).containsExactly(
            LineCap.BUTT, LineCap.ROUND, LineCap.SQUARE
        )
    }

    @Test
    fun `LineJoin has 3 values`() {
        assertThat(LineJoin.entries).hasSize(3)
        assertThat(LineJoin.entries).containsExactly(
            LineJoin.MITER, LineJoin.ROUND, LineJoin.BEVEL
        )
    }

    @Test
    fun `LineDash has 4 values`() {
        assertThat(LineDash.entries).hasSize(4)
        assertThat(LineDash.entries).containsExactly(
            LineDash.SOLID, LineDash.DASH, LineDash.DOT, LineDash.DASH_DOT
        )
    }

    @Test
    fun `FillType has 2 values`() {
        assertThat(FillType.entries).hasSize(2)
        assertThat(FillType.entries).containsExactly(
            FillType.NONE, FillType.SOLID
        )
    }

    // ========================================================================
    // data class copy 테스트
    // ========================================================================

    @Test
    fun `ShapeStyle copy preserves unchanged fields`() {
        val original = ShapeStyle(
            lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = 3.0f),
            fillStyle = FillStyle(type = FillType.SOLID, color = 0xFF00FF00.toInt())
        )
        val copied = original.copy(
            lineStyle = original.lineStyle.copy(width = 5.0f)
        )

        assertThat(copied.lineStyle.color).isEqualTo(0xFFFF0000.toInt())
        assertThat(copied.lineStyle.width).isEqualTo(5.0f)
        assertThat(copied.fillStyle).isEqualTo(original.fillStyle)
    }
}
