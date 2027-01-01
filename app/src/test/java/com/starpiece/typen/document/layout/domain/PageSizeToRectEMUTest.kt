package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * [PageSize.toRectEMU] 단위 테스트 — page-bounds clip extent 의 SSoT.
 *
 * 리터럴은 [PageSize.A4] / [PageSize.A5] companion 값(`PageSettings.kt`)과 독립적으로
 * 손수 기입한다(교차 검산 — production 산식 재유도 아님).
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class PageSizeToRectEMUTest {

    @Test
    fun `A4 toRectEMU returns the effective extent as an origin-zero rect matching independent literal`() {
        val rect = PageSize.A4.toRectEMU()

        assertThat(rect).isEqualTo(RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(7_560_000L), bottom = Emu(10_692_000L)))
    }

    @Test
    fun `A5 toRectEMU returns the effective extent as an origin-zero rect matching independent literal`() {
        val rect = PageSize.A5.toRectEMU()

        assertThat(rect).isEqualTo(RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(5_328_000L), bottom = Emu(7_560_000L)))
    }

    @Test
    fun `toRectEMU reflects the stored extent regardless of width-height relationship`() {
        // width > height 인 Custom PageSize 에도 그대로 반영된다 — 실효 치수 그대로다,
        // 별도 방향 개념이 없다.
        val custom = PageSize(widthEmu = Emu(20_000_000L), heightEmu = Emu(5_000_000L))

        val rect = custom.toRectEMU()

        assertThat(rect).isEqualTo(RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(20_000_000L), bottom = Emu(5_000_000L)))
    }

    @Test
    fun `wide A4 toRectEMU returns effective extent matching independent literal`() {
        val wideA4 = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L))

        val rect = wideA4.toRectEMU()

        assertThat(rect).isEqualTo(RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(10_692_000L), bottom = Emu(7_560_000L)))
    }

    /**
     * `pageBounds ⊇ contentArea` 불변식 — element clip extent([PageSize.toRectEMU]) 는
     * 텍스트 clip extent([com.starpiece.typen.document.LayoutEngine.computeContentArea])
     * 를 항상 완전히 포함한다. `PageSettings` 의 I-P2(`margins` 가 `pageSize` 안에 strict 로
     * fit)가 구조적으로 보장하는 상태이지만, 두 extent 가 서로 다른 소스([PageSize] 원본 /
     * margins 뺄셈)에서 파생되므로 직접 단언으로 봉인한다.
     */
    @Test
    fun `A4 with DEFAULT_40MM pageBounds contains contentArea`() {
        assertPageBoundsContainsContentArea(PageSize.A4)
    }

    @Test
    fun `A5 with DEFAULT_40MM pageBounds contains contentArea`() {
        assertPageBoundsContainsContentArea(PageSize.A5)
    }

    @Test
    fun `wide A4 with DEFAULT_40MM pageBounds contains contentArea`() {
        assertPageBoundsContainsContentArea(PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)))
    }

    private fun assertPageBoundsContainsContentArea(pageSize: PageSize) {
        val pageSettings = PageSettings(pageSize = pageSize, margins = PageMargins.DEFAULT_40MM)
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )

        val pageBounds = pageSize.toRectEMU()
        val contentArea = layoutEngine.computeContentArea(pageSettings)

        assertThat(contentArea.left.value).isAtLeast(pageBounds.left.value)
        assertThat(contentArea.top.value).isAtLeast(pageBounds.top.value)
        assertThat(contentArea.right.value).isAtMost(pageBounds.right.value)
        assertThat(contentArea.bottom.value).isAtMost(pageBounds.bottom.value)
    }
}
