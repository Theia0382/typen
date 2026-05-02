package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [ShapeElement] init 블록 invariant 단위 테스트.
 *
 * spec v0.2 §5.8 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-PE1** (`bounds.width > 0 && bounds.height > 0`)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class ShapeElementInitTest {

    private val sampleGeometry = ShapeGeometry(
        vertices = listOf(
            PointEMU(0, 0),
            PointEMU(100_000, 100_000)
        )
    )

    private fun newShape(bounds: RectEMU): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        shapeType = ShapeType.LINE,
        geometry = sampleGeometry,
        style = ShapeStyle.DEFAULT
    )

    @Test
    fun `ShapeElement with positive bounds passes init`() {
        newShape(RectEMU(0, 0, 100_000, 100_000))
    }

    @Test
    fun `I-PE1 init violation when bounds is zero-area`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(0, 0, 0, 0))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero width`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(left = 100, top = 0, right = 100, bottom = 100_000))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero height`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(left = 0, top = 100, right = 100_000, bottom = 100))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }
}
