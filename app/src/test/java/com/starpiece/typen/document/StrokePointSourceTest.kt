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

    private val origin = PointEMU(Emu(3_000_000_000L), Emu(-7L))

    @Test
    fun bodySource_addsTheOriginInLong() {
        val source = (StrokeBody(listOf(StrokePoint(Emu(5L), Emu(11L), 0.3f, 0L), StrokePoint(Emu(-2L), Emu(0L), 0.9f, 8L)))).pointSource(origin)

        assertThat(source.size).isEqualTo(2)
        assertThat(source.xEmu(0)).isEqualTo(Emu(3_000_000_005L))
        assertThat(source.yEmu(0)).isEqualTo(Emu(4L))
        assertThat(source.xEmu(1)).isEqualTo(Emu(2_999_999_998L))
        assertThat(source.pressure(1)).isEqualTo(0.9f)
    }

    @Test
    fun lodSource_addsTheOriginAndDequantizesPressure() {
        val lod = ArrayStrokeLod.of(StrokeBody(listOf(StrokePoint(Emu(0L), Emu(0L), 1f, 0L), StrokePoint(Emu(20L), Emu(30L), 0f, 8L))))
        val source = lod.pointSource(origin)

        assertThat(source.size).isEqualTo(2)
        assertThat(source.xEmu(1)).isEqualTo(Emu(3_000_000_020L))
        assertThat(source.yEmu(1)).isEqualTo(Emu(23L))
        assertThat(source.pressure(0)).isEqualTo(1f)
        assertThat(source.pressure(1)).isEqualTo(0f)
    }

    @Test
    fun absoluteSource_returnsPointsAsIs() {
        val source = StrokePointSource.ofAbsolute(listOf(StrokePoint(Emu(42L), Emu(43L), 0.25f, 0L)))

        assertThat(source.size).isEqualTo(1)
        assertThat(source.xEmu(0)).isEqualTo(Emu(42L))
        assertThat(source.yEmu(0)).isEqualTo(Emu(43L))
        assertThat(source.pressure(0)).isEqualTo(0.25f)
    }
}
