package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.StrokePointSource
import org.junit.Test
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod

/** 점 열의 절대 위치 = 원점 + 상대 좌표(`Long` 덧셈), 필압은 출처 그대로. */
class StrokePointSourceTest {

    private val origin = PointEMU(3_000_000_000L, -7L)

    @Test
    fun bodySource_addsTheOriginInLong() {
        val source = (StrokeBody(listOf(StrokePoint(5L, 11L, 0.3f, 0L), StrokePoint(-2L, 0L, 0.9f, 8L)))).pointSource(origin)

        assertThat(source.size).isEqualTo(2)
        assertThat(source.xEmu(0)).isEqualTo(3_000_000_005L)
        assertThat(source.yEmu(0)).isEqualTo(4L)
        assertThat(source.xEmu(1)).isEqualTo(2_999_999_998L)
        assertThat(source.pressure(1)).isEqualTo(0.9f)
    }

    @Test
    fun lodSource_addsTheOriginAndDequantizesPressure() {
        val lod = ArrayStrokeLod.of(StrokeBody(listOf(StrokePoint(0L, 0L, 1f, 0L), StrokePoint(20L, 30L, 0f, 8L))))
        val source = lod.pointSource(origin)

        assertThat(source.size).isEqualTo(2)
        assertThat(source.xEmu(1)).isEqualTo(3_000_000_020L)
        assertThat(source.yEmu(1)).isEqualTo(23L)
        assertThat(source.pressure(0)).isEqualTo(1f)
        assertThat(source.pressure(1)).isEqualTo(0f)
    }

    @Test
    fun absoluteSource_returnsPointsAsIs() {
        val source = StrokePointSource.ofAbsolute(listOf(StrokePoint(42L, 43L, 0.25f, 0L)))

        assertThat(source.size).isEqualTo(1)
        assertThat(source.xEmu(0)).isEqualTo(42L)
        assertThat(source.yEmu(0)).isEqualTo(43L)
        assertThat(source.pressure(0)).isEqualTo(0.25f)
    }
}
