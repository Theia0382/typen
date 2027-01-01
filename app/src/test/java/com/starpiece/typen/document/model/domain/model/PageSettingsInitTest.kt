package com.starpiece.typen.document.model.domain.model

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [PageSettings] init 블록 invariant 단위 테스트.
 *
 * spec §5.2 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-P2** (`margins` 의 합이 `pageSize` 안에 fit)
 *   - 조건: `margins.top + margins.bottom < pageSize.heightEmu &&
 *           margins.left + margins.right < pageSize.widthEmu`
 *   - 등호 (`<=`) 가 아닌 strict less (`<`) — 콘텐츠 영역이 0 인 페이지는 무의미.
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class PageSettingsInitTest {

    @Test
    fun `default PageSettings passes init`() {
        // PageSettings.DEFAULT 자체가 valid (A4 + 40mm + Portrait)
        val settings = PageSettings.DEFAULT
        assertThat(settings.pageSize).isEqualTo(PageSize.A4)
    }

    @Test
    fun `PageSettings with margins fitting strictly inside pageSize passes`() {
        PageSettings(
            pageSize = PageSize(widthEmu = Emu(1_000_000L), heightEmu = Emu(2_000_000L)),
            margins = PageMargins(top = Emu(100_000L), right = Emu(100_000L), bottom = Emu(100_000L), left = Emu(100_000L))
        )
    }

    @Test
    fun `I-P2 init violation when vertical margins sum equals pageSize height`() {
        // top + bottom == height → strict less 위반
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            PageSettings(
                pageSize = PageSize(widthEmu = Emu(2_000_000L), heightEmu = Emu(1_000_000L)),
                margins = PageMargins(
                    top = Emu(500_000L),
                    right = Emu(100_000L),
                    bottom = Emu(500_000L),    // top + bottom = 1_000_000L = height
                    left = Emu(100_000L)
                )
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-P2")
    }

    @Test
    fun `I-P2 init violation when horizontal margins sum exceeds pageSize width`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            PageSettings(
                pageSize = PageSize(widthEmu = Emu(1_000_000L), heightEmu = Emu(2_000_000L)),
                margins = PageMargins(
                    top = Emu(100_000L),
                    right = Emu(600_000L),     // left + right = 1_200_000L > width
                    bottom = Emu(100_000L),
                    left = Emu(600_000L)
                )
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-P2")
    }

    @Test
    fun `I-P2 init violation when vertical margins sum exceeds pageSize height`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            PageSettings(
                pageSize = PageSize(widthEmu = Emu(2_000_000L), heightEmu = Emu(1_000_000L)),
                margins = PageMargins(
                    top = Emu(600_000L),       // top + bottom = 1_200_000L > height
                    right = Emu(100_000L),
                    bottom = Emu(600_000L),
                    left = Emu(100_000L)
                )
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-P2")
    }
}
