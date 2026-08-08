package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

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
    fun `A4 toRectEMU returns non-swap origin-zero rect matching independent literal`() {
        val rect = PageSize.A4.toRectEMU()

        assertThat(rect).isEqualTo(RectEMU(left = 0L, top = 0L, right = 7_560_000L, bottom = 10_692_000L))
    }

    @Test
    fun `A5 toRectEMU returns non-swap origin-zero rect matching independent literal`() {
        val rect = PageSize.A5.toRectEMU()

        assertThat(rect).isEqualTo(RectEMU(left = 0L, top = 0L, right = 5_328_000L, bottom = 7_560_000L))
    }

    @Test
    fun `toRectEMU is non-swap regardless of width-height relationship`() {
        // width > height 인 Custom PageSize 에도 swap 없이 그대로 반영된다 — PageSize 는
        // orientation 필드가 없어 non-swap 이 타입 구조로 자명함을 봉인한다.
        val custom = PageSize(widthEmu = 20_000_000L, heightEmu = 5_000_000L)

        val rect = custom.toRectEMU()

        assertThat(rect).isEqualTo(RectEMU(left = 0L, top = 0L, right = 20_000_000L, bottom = 5_000_000L))
    }
}
