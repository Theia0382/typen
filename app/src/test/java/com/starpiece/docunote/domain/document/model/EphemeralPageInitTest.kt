package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [EphemeralPage] init 블록 invariant 단위 테스트.
 *
 * spec v0.2 §5.4 / §5.6 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-EP1** (`overlays.isEmpty()`)
 * - **I-EP3** ([FlowRange] 의 `startParaIndex <= endParaIndex` — [FlowRange] init 검증)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class EphemeralPageInitTest {

    private val nonEmptyBounds = RectEMU(0, 0, 100_000, 100_000)

    // ============================================================
    // I-EP1: overlays.isEmpty()
    // ============================================================

    @Test
    fun `EphemeralPage with empty overlays passes init`() {
        // happy path — init 통과
        EphemeralPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0)
        )
    }

    @Test
    fun `I-EP1 init violation when overlays is non-empty`() {
        val element = StrokeElement(
            id = ElementId.generate(),
            bounds = nonEmptyBounds,
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = 1f,
            points = emptyList()
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            EphemeralPage(
                id = PageId.generate(),
                pageSettings = PageSettings.DEFAULT,
                overlays = listOf(element),    // I-EP1 위반 — overlay 0 강제
                flowRange = FlowRange(0, 0)
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-EP1")
    }

    // ============================================================
    // I-EP3: FlowRange start <= end
    // ============================================================

    @Test
    fun `FlowRange with start equal to end passes init`() {
        // start == end (빈 viewport) — 허용
        FlowRange(startParaIndex = 3, endParaIndex = 3)
    }

    @Test
    fun `FlowRange with start less than end passes init`() {
        FlowRange(startParaIndex = 0, endParaIndex = 5)
    }

    @Test
    fun `I-EP3 init violation when start greater than end`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            FlowRange(startParaIndex = 5, endParaIndex = 3)    // I-EP3 위반
        }
        assertThat(ex.invariantId).isEqualTo("I-EP3")
    }
}
