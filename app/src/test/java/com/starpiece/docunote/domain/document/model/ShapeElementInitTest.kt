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
 * - **I-SE1** (DOCUNOTE-166 D2=A): `bounds ≈ geometry.calculateBounds()` (epsilon [RectEMU.EPSILON] 허용)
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

    private fun newShape(
        bounds: RectEMU,
        geometry: ShapeGeometry = sampleGeometry
    ): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        shapeType = ShapeType.LINE,
        geometry = geometry,
        style = ShapeStyle.DEFAULT
    )

    // ========================================================================
    // I-PE1 invariant 테스트
    // ========================================================================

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

    // ========================================================================
    // I-SE1 invariant 테스트 (DOCUNOTE-166 D2=A)
    // ========================================================================

    @Test
    fun `I-SE1 passes when bounds exactly matches geometry calculateBounds`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds = 정확히 동일
        newShape(RectEMU(0, 0, 100_000, 100_000))
    }

    @Test
    fun `I-SE1 passes when bounds differs from geometry within epsilon`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds = right + 1 (epsilon padding), bottom + 1 (epsilon padding)
        // abs(100_001 - 100_000) = 1 <= EPSILON (1)
        newShape(RectEMU(0, 0, 100_001, 100_001))
    }

    @Test
    fun `I-SE1 passes with epsilon padding on single-axis`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds = right에만 +1 padding
        newShape(RectEMU(0, 0, 100_001, 100_000))
    }

    @Test
    fun `I-SE1 violation when bounds left exceeds epsilon from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds.left = 2 (deviation = 2 > EPSILON = 1)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(2, 0, 100_000, 100_000))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation when bounds top exceeds epsilon from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds.top = 2 (deviation = 2 > EPSILON = 1)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(0, 2, 100_000, 100_000))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation when bounds right exceeds epsilon from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds.right = 100_002 (deviation = 2 > EPSILON = 1)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(0, 0, 100_002, 100_000))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation when bounds bottom exceeds epsilon from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds.bottom = 100_002 (deviation = 2 > EPSILON = 1)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(0, 0, 100_000, 100_002))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation when bounds entirely different from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds = 완전히 다른 영역
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(500, 500, 1_000, 1_000))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation message contains bounds and geometryBounds`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(10, 10, 100_010, 100_010))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
        assertThat(ex.message).contains("bounds")
        assertThat(ex.message).contains("geometryBounds")
    }

    @Test
    fun `I-SE1 passes with different geometry and matching bounds`() {
        // POLYGON geometry: 3 vertices
        val polygonGeometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(100, 200),
                PointEMU(500, 200),
                PointEMU(300, 600)
            )
        )
        // calculateBounds() = RectEMU(100, 200, 500, 600)
        newShape(
            bounds = RectEMU(100, 200, 500, 600),
            geometry = polygonGeometry
        )
    }

    @Test
    fun `I-SE1 passes for single-point geometry with epsilon padding`() {
        // Single point → calculateBounds() = RectEMU(500, 500, 500, 500)
        // bounds with +1 padding (I-PE1 + I-SE1 동시 만족)
        val singlePointGeometry = ShapeGeometry(
            vertices = listOf(PointEMU(500, 500), PointEMU(500, 500))
        )
        newShape(
            bounds = RectEMU(500, 500, 501, 501),
            geometry = singlePointGeometry
        )
    }

    @Test
    fun `I-PE1 fires before I-SE1 when both are violated`() {
        // bounds = zero area (I-PE1 위반) + geometry 불일치 (I-SE1도 잠재 위반)
        // I-PE1이 init에서 먼저 검증되므로 I-PE1 throw 기대
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(0, 0, 0, 0))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }
}
