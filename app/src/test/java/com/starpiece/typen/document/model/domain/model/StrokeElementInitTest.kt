package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.StrokeElement

/**
 * [StrokeElement] init 블록 invariant 단위 테스트.
 *
 * spec §5.8 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-PE1** (`bounds.width > 0 && bounds.height > 0`)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class StrokeElementInitTest {

    private fun newStroke(bounds: RectEMU): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        penType = PenType.PEN,
        color = 0,
        baseWidth = 1f,
        points = emptyList()
    )

    @Test
    fun `StrokeElement with positive bounds passes init`() {
        newStroke(RectEMU(0, 0, 100_000, 100_000))
    }

    @Test
    fun `I-PE1 init violation when bounds is zero-area`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newStroke(RectEMU(0, 0, 0, 0))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero width`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newStroke(RectEMU(left = 100, top = 0, right = 100, bottom = 100_000))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero height`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newStroke(RectEMU(left = 0, top = 100, right = 100_000, bottom = 100))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }
}
