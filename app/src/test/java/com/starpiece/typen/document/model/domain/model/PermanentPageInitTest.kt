package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow

/**
 * [PermanentPage] init 블록 invariant 단위 테스트.
 *
 * spec §5.1 / §5.2 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-D5** (`ephemeralPageIds` 안 [PageId] 중복 없음)
 * - **I-P3** (`overlays` 의 [ElementId] 유일)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class PermanentPageInitTest {

    private val nonEmptyBounds = RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000))

    private fun newStrokeElement(id: ElementId = ElementId.generate()): StrokeElement =
        testStroke(
            id = id,
            bounds = nonEmptyBounds,
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = 1f,
            points = emptyList()
        )

    // ============================================================
    // happy path
    // ============================================================

    @Test
    fun `PermanentPage with empty ephemeralPageIds and overlays passes`() {
        PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = emptyList()),
            ephemeralPageIds = emptyList()
        )
    }

    @Test
    fun `PermanentPage with distinct ephemeralPageIds passes`() {
        val a = PageId.generate()
        val b = PageId.generate()
        PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = emptyList()),
            ephemeralPageIds = listOf(a, b)
        )
    }

    // ============================================================
    // I-D5: ephemeralPageIds 중복 없음
    // ============================================================

    @Test
    fun `I-D5 init violation when ephemeralPageIds has duplicate`() {
        val duplicate = PageId.generate()
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings.DEFAULT,
                overlays = emptyList(),
                flow = TextFlow(paragraphs = emptyList()),
                ephemeralPageIds = listOf(duplicate, duplicate)
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-D5")
    }

    // ============================================================
    // I-P3: overlays ElementId 유일
    // ============================================================

    @Test
    fun `I-P3 init violation when overlays have duplicate ElementId`() {
        val sharedId = ElementId.generate()
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings.DEFAULT,
                overlays = listOf(newStrokeElement(sharedId), newStrokeElement(sharedId)),
                flow = TextFlow(paragraphs = emptyList()),
                ephemeralPageIds = emptyList()
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-P3")
    }
}
