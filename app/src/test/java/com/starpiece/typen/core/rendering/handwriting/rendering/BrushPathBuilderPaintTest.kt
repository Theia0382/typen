package com.starpiece.typen.core.rendering.handwriting.rendering

import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.Pt

/**
 * [BrushPathBuilder.configureLivePaint] 가 펜 종류 · 색 · 굵기를 Paint 에 옮기는가.
 *
 * 오라클은 손으로 정한 값이다. 144 dpi 에서 1 pt 는 2 px 이므로 굵기 3 pt 는 6 px 이고, 형광펜은 그 3배인 18 px 이다.
 * 넘기는 색의 alpha(0x40)는 쓰이지 않고, 펜 · 필압 펜은 0xFF · 형광펜은 0x80 이 된다.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // 기본 모드의 Paint 는 alpha 를 색에 반영하지 않는다
class BrushPathBuilderPaintTest : BaseTest() {

    private val paint = Paint()

    private fun configure(penType: PenType): Boolean =
        BrushPathBuilder.configureLivePaint(paint, penType, color = 0x40336699, baseWidth = Pt(3f), dpi = 144f)

    @Test
    fun `펜은 넘긴 색과 굵기의 둥근 선이다`() {
        assertThat(configure(PenType.PEN)).isTrue()

        assertThat(paint.style).isEqualTo(Paint.Style.STROKE)
        assertThat(paint.color).isEqualTo(0xFF336699.toInt())
        assertThat(paint.strokeWidth).isWithin(0.001f).of(6f)
        assertThat(paint.strokeCap).isEqualTo(Paint.Cap.ROUND)
        assertThat(paint.strokeJoin).isEqualTo(Paint.Join.ROUND)
    }

    @Test
    fun `형광펜은 세 배 굵기에 반투명이다`() {
        assertThat(configure(PenType.HIGHLIGHTER)).isTrue()

        assertThat(paint.style).isEqualTo(Paint.Style.STROKE)
        assertThat(paint.color).isEqualTo(0x80336699.toInt())
        assertThat(paint.strokeWidth).isWithin(0.001f).of(18f)
    }

    @Test
    fun `필압 펜은 윤곽을 채운다`() {
        assertThat(configure(PenType.PRESSURE_PEN)).isTrue()

        assertThat(paint.style).isEqualTo(Paint.Style.FILL)
        assertThat(paint.color).isEqualTo(0xFF336699.toInt())
    }

    @Test
    fun `지우개는 그리지 않고 Paint 를 건드리지 않는다`() {
        paint.strokeWidth = 7f

        assertThat(configure(PenType.ERASER)).isFalse()

        assertThat(paint.strokeWidth).isEqualTo(7f)
    }
}
