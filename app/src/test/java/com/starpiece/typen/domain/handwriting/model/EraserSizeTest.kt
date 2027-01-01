package com.starpiece.typen.domain.handwriting.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.Emu

/**
 * [EraserSize] — 지우개 크기 값에서 반경 · 지름 · 필압 반경을 내는 산식.
 *
 * 기대값은 손으로 계산한 리터럴이다(1pt = 12,700 EMU). 테스트 안에서 산식을 다시 계산하지 않는다.
 *
 * | ID | 입력 | 기대 |
 * |----|------|------|
 * | G1-1a | 크기 15 반경 | 30pt |
 * | G1-1b | 크기 15 · 1 · 20 지름 | 60 · 4 · 80pt (DRAW 탭 라벨 범위) |
 * | G1-1c | 크기 15 · 필압 미반영 | 381,000 EMU (30pt — 현행 지우개 크기) |
 * | G1-1d | 크기 10 · 필압 0.5 | 152,400 EMU (20pt × 0.6 = 12pt) |
 * | G1-1e | 크기 10 · 필압 0 · 1 | 50,800 (4pt) · 254,000 EMU (20pt) |
 * | G1-1f | 크기 10 · 필압 1.5 · −0.2 (범위 밖) | 254,000 · 50,800 EMU (0..1 로 잘림) |
 */
class EraserSizeTest : BaseTest() {

    @Test
    fun `G1-1a radius is twice the size value`() {
        assertThat(EraserSize.radiusPt(Pt(15f))).isEqualTo(Pt(30f))
    }

    @Test
    fun `G1-1b diameter label spans 4 to 80 pt and is 60 pt at the default size`() {
        assertThat(EraserSize.diameterPt(Pt(15f))).isEqualTo(Pt(60f))
        assertThat(EraserSize.diameterPt(Pt(1f))).isEqualTo(Pt(4f))
        assertThat(EraserSize.diameterPt(Pt(20f))).isEqualTo(Pt(80f))
    }

    @Test
    fun `G1-1c radius without pressure keeps the current eraser size`() {
        assertThat(EraserSize.radiusEmu(Pt(15f), null)).isEqualTo(Emu(381_000L))
    }

    @Test
    fun `G1-1d half pressure scales the radius by 0_6`() {
        assertThat(EraserSize.radiusEmu(Pt(10f), 0.5f)).isEqualTo(Emu(152_400L))
    }

    @Test
    fun `G1-1e pressure 0 and 1 give the minimum factor and the full radius`() {
        assertThat(EraserSize.radiusEmu(Pt(10f), 0f)).isEqualTo(Emu(50_800L))
        assertThat(EraserSize.radiusEmu(Pt(10f), 1f)).isEqualTo(Emu(254_000L))
    }

    @Test
    fun `G1-1f out of range pressure is clamped`() {
        assertThat(EraserSize.radiusEmu(Pt(10f), 1.5f)).isEqualTo(Emu(254_000L))
        assertThat(EraserSize.radiusEmu(Pt(10f), -0.2f)).isEqualTo(Emu(50_800L))
    }
}
