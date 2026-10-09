package com.starpiece.docunote.domain.document.body

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test

/** 점 열의 절대 위치 = 원점 + 상대 좌표(`Long` 덧셈), 필압은 출처 그대로. */
class StrokePointsTest {

    private val origin = PointEMU(3_000_000_000L, -7L)

    @Test
    fun bodySource_addsTheOriginInLong() {
        val source = StrokePoints.of(StrokeBody(listOf(StrokePoint(5L, 11L, 0.3f, 0L), StrokePoint(-2L, 0L, 0.9f, 8L))), origin)

        assertThat(source.size).isEqualTo(2)
        assertThat(source.xEmu(0)).isEqualTo(3_000_000_005L)
        assertThat(source.yEmu(0)).isEqualTo(4L)
        assertThat(source.xEmu(1)).isEqualTo(2_999_999_998L)
        assertThat(source.pressure(1)).isEqualTo(0.9f)
    }

    @Test
    fun lodSource_addsTheOriginAndDequantizesPressure() {
        val lod = LodFactory.strokeLod(StrokeBody(listOf(StrokePoint(0L, 0L, 1f, 0L), StrokePoint(20L, 30L, 0f, 8L))))
        val source = StrokePoints.of(lod, origin)

        assertThat(source.size).isEqualTo(2)
        assertThat(source.xEmu(1)).isEqualTo(3_000_000_020L)
        assertThat(source.yEmu(1)).isEqualTo(23L)
        assertThat(source.pressure(0)).isEqualTo(1f)
        assertThat(source.pressure(1)).isEqualTo(0f)
    }

    @Test
    fun absoluteSource_returnsPointsAsIs() {
        val source = StrokePoints.ofAbsolute(listOf(StrokePoint(42L, 43L, 0.25f, 0L)))

        assertThat(source.size).isEqualTo(1)
        assertThat(source.xEmu(0)).isEqualTo(42L)
        assertThat(source.yEmu(0)).isEqualTo(43L)
        assertThat(source.pressure(0)).isEqualTo(0.25f)
    }
}
