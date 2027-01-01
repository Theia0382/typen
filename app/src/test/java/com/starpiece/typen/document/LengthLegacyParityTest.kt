package com.starpiece.typen.document

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.domain.geometry.CoordinateSystem
import org.junit.Test

/**
 * 새 환산 멤버가 옛 `CoordinateSystem` 함수와 비트 단위로 같은 결과를 내는지 — 옛 함수를 지우기 전까지만 있는 차등 대조.
 *
 * 기준은 바뀌기 전의 프로덕션 코드다(산식을 테스트에 다시 쓰지 않는다). 값 표는 0 · 음수 · 정의역 경계 · 큰 값 · 소수 · 반 포인트
 * 글자 크기 전체와 환산이 받는 DPI 전형값이다.
 */
class LengthLegacyParityTest {

    private val dpis = listOf(72f, 96f, 120f, 160f, 240f, 280f, 320f, 420f, 480f, 560f, 640f, 800f)
    private val pixels = listOf(0f, 0.5f, 1f, -1f, 0.1f, 100f, 100.1f, 100.5f, -100f, 1920.25f, 2560f, 10_000f, 50_000f, -50_000f, 1e7f)
    private val emus = listOf(0L, 1L, -1L, 6_349L, 6_350L, 12_700L, 285_750L, 914_400L, 10_692_000L, 54_000_000L, -54_000_000L,
        Int.MAX_VALUE.toLong(), 1L shl 40)
    private val halfPointSizes = (1..192).map { it / 2f }
    private val points = listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 7.3f, 10000f) + halfPointSizes
    private val roundedPoints = listOf(0.0, 1.0, -1.0, 6.292, 0.528, -0.528, -3.993, 3.937007874015748e-05, -3.937007874015748e-05,
        0.5279921259842519, -0.5279921259842519, 10_000.0, -10_000.0, 123.456789)

    @Test
    fun `Px toEmu equals pixelToEMU`() {
        for (dpi in dpis) for (p in pixels) {
            assertWithMessage("px=$p dpi=$dpi").that(Px(p).toEmu(dpi).value).isEqualTo(CoordinateSystem.pixelToEMU(p, dpi))
        }
    }

    @Test
    fun `Emu toPx equals emuToPixel bit for bit`() {
        for (dpi in dpis) for (e in emus) {
            assertWithMessage("emu=$e dpi=$dpi").that(Emu(e).toPx(dpi).value.toRawBits())
                .isEqualTo(CoordinateSystem.emuToPixel(e, dpi).toRawBits())
        }
    }

    @Test
    fun `Pt toEmu equals pointToEMU`() {
        for (p in points) {
            assertWithMessage("pt=$p").that(Pt(p).toEmu().value).isEqualTo(CoordinateSystem.pointToEMU(p))
        }
    }

    @Test
    fun `Pt toPx equals pointToPixel bit for bit`() {
        for (dpi in dpis) for (p in points) {
            assertWithMessage("pt=$p dpi=$dpi").that(Pt(p).toPx(dpi).value.toRawBits())
                .isEqualTo(CoordinateSystem.pointToPixel(p, dpi).toRawBits())
        }
    }

    @Test
    fun `Emu fromRoundedPoints equals pointToEMURounded`() {
        for (p in roundedPoints) {
            assertWithMessage("pt=$p").that(Emu.fromRoundedPoints(p).value).isEqualTo(CoordinateSystem.pointToEMURounded(p))
        }
    }

    @Test
    fun `Emu toWholePoints equals emuToPointRounded`() {
        for (e in emus.filter { it >= 0 }) {
            assertWithMessage("emu=$e").that(Emu(e).toWholePoints()).isEqualTo(CoordinateSystem.emuToPointRounded(e))
        }
    }

    @Test
    fun `Pt toTextSizePx equals the PaintPool text size expression bit for bit`() {
        // 옛 자리의 식 그대로(typography/adapter/android/PaintPool.kt 의 configurePaint)
        for (dpi in dpis) for (p in halfPointSizes) {
            assertWithMessage("pt=$p dpi=$dpi").that(Pt(p).toTextSizePx(dpi).value.toRawBits())
                .isEqualTo((p * (dpi / CoordinateSystem.POINTS_PER_INCH)).toRawBits())
        }
    }

    @Test
    fun `Pt toEmuExact over two equals the ShapeStyle half width expression`() {
        // 옛 자리의 식 그대로(document/ShapeStyle.kt 의 LineStyle.outsetEmu)
        for (p in points) {
            assertWithMessage("pt=$p").that((Pt(p).toEmuExact() / 2.0).toRawBits())
                .isEqualTo((p.toDouble() * CoordinateSystem.EMU_PER_PT / 2.0).toRawBits())
        }
    }

    @Test
    fun `constants equal the legacy constants`() {
        assertWithMessage("PER_INCH").that(Emu.PER_INCH).isEqualTo(CoordinateSystem.EMU_PER_INCH)
        assertWithMessage("PER_CM").that(Emu.PER_CM).isEqualTo(CoordinateSystem.EMU_PER_CM)
        assertWithMessage("PER_MM").that(Emu.PER_MM).isEqualTo(CoordinateSystem.EMU_PER_MM)
        assertWithMessage("PER_PT").that(Emu.PER_PT).isEqualTo(CoordinateSystem.EMU_PER_PT)
        assertWithMessage("Pt.PER_INCH").that(Pt.PER_INCH).isEqualTo(CoordinateSystem.POINTS_PER_INCH)
        assertWithMessage("DEFAULT_DPI").that(Px.DEFAULT_DPI).isEqualTo(CoordinateSystem.DEFAULT_DPI)
        assertWithMessage("MIN_DPI").that(Px.MIN_DPI).isEqualTo(CoordinateSystem.MIN_DPI)
        assertWithMessage("MAX_DPI").that(Px.MAX_DPI).isEqualTo(CoordinateSystem.MAX_DPI)
    }
}
