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
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange

/**
 * [EphemeralPage] init 블록 invariant 단위 테스트.
 *
 * spec §5.4 / §5.5 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-EP1** (`overlays.isEmpty()`)
 * - **I-EP3** ([FlowRange] 의 char-level 사전적 비교 — `(startParaIndex, startCharInPara) <=
 *   (endParaIndex, endCharInPara)` + 4 필드 non-negative — [FlowRange] init 검증)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class EphemeralPageInitTest {

    private val nonEmptyBounds = RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000))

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
            flowRange = FlowRange(0, 0, 0, 0)
        )
    }

    @Test
    fun `I-EP1 init violation when overlays is non-empty`() {
        val element = testStroke(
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
                flowRange = FlowRange(0, 0, 0, 0)
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-EP1")
    }

    // ============================================================
    // I-EP3: FlowRange char-level 사전적 비교 (4 필드)
    // ============================================================

    @Test
    fun `FlowRange empty range at zero passes init`() {
        // start == end (빈 viewport, 0,0) — 허용
        FlowRange(
            startParaIndex = 0,
            startCharInPara = 0,
            endParaIndex = 0,
            endCharInPara = 0
        )
    }

    @Test
    fun `FlowRange empty range at non-zero paragraph passes init`() {
        // start == end at (3, 0) — 허용 (Auto-Disposal 트리거)
        FlowRange(
            startParaIndex = 3,
            startCharInPara = 0,
            endParaIndex = 3,
            endCharInPara = 0
        )
    }

    @Test
    fun `FlowRange same paragraph char range passes init`() {
        // 같은 paragraph 안 char range — 허용
        // (paragraph 한 페이지 초과 케이스, paragraph 안 줄 분할)
        FlowRange(
            startParaIndex = 0,
            startCharInPara = 0,
            endParaIndex = 0,
            endCharInPara = 5
        )
    }

    @Test
    fun `FlowRange paragraph boundary cross passes init`() {
        // (0, 5) ~ (1, 0) — paragraph 경계 cross, valid
        FlowRange(
            startParaIndex = 0,
            startCharInPara = 5,
            endParaIndex = 1,
            endCharInPara = 0
        )
    }

    @Test
    fun `FlowRange start less than end paragraph passes init`() {
        // 정상 paragraph 경계 정렬 (paragraph 0..5)
        FlowRange(
            startParaIndex = 0,
            startCharInPara = 0,
            endParaIndex = 5,
            endCharInPara = 0
        )
    }

    @Test
    fun `I-EP3 init violation when start paragraph greater than end paragraph`() {
        // (5, 0) > (3, 0) — paragraph 인덱스 역전, I-EP3 위반
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            FlowRange(
                startParaIndex = 5,
                startCharInPara = 0,
                endParaIndex = 3,
                endCharInPara = 0
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-EP3")
    }

    @Test
    fun `I-EP3 init violation when same paragraph and start char greater than end char`() {
        // (0, 5) > (0, 3) — 같은 paragraph 안 char offset 역전, I-EP3 위반
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            FlowRange(
                startParaIndex = 0,
                startCharInPara = 5,
                endParaIndex = 0,
                endCharInPara = 3
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-EP3")
    }

    @Test
    fun `I-EP3 init violation when negative startParaIndex`() {
        // startParaIndex 음수 — non-negative 위반, I-EP3
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            FlowRange(
                startParaIndex = -1,
                startCharInPara = 0,
                endParaIndex = 0,
                endCharInPara = 0
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-EP3")
    }

    @Test
    fun `I-EP3 init violation when negative startCharInPara`() {
        // startCharInPara 음수 — non-negative 위반, I-EP3
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            FlowRange(
                startParaIndex = 0,
                startCharInPara = -1,
                endParaIndex = 0,
                endCharInPara = 0
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-EP3")
    }

    @Test
    fun `I-EP3 init violation when negative endParaIndex`() {
        // endParaIndex 음수 — non-negative 위반, I-EP3
        // (사전적 비교에서도 위반이지만 non-negative 가 먼저 검출됨)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = -1,
                endCharInPara = 0
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-EP3")
    }

    @Test
    fun `I-EP3 init violation when negative endCharInPara`() {
        // endCharInPara 음수 — non-negative 위반, I-EP3
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = 0,
                endCharInPara = -1
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-EP3")
    }
}
