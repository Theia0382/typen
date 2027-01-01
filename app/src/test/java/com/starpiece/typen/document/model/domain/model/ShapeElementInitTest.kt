package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.model.ShapeElement
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [ShapeElement] init 블록 invariant 단위 테스트.
 *
 * spec §5.8 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-PE1** (`bounds.width > 0 && bounds.height > 0`)
 * - **I-SE1** (D2=A): `bounds ≈ geometry.calculateBounds` (epsilon [RectEMU.EPSILON] 허용)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class ShapeElementInitTest {

    private val sampleGeometry = ShapeGeometry(
        vertices = listOf(
            PointEMU(Emu(0), Emu(0)),
            PointEMU(Emu(100_000), Emu(100_000))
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
        newShape(RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000)))
    }

    @Test
    fun `I-PE1 init violation when bounds is zero-area`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(Emu(0), Emu(0), Emu(0), Emu(0)))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero width`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(left = Emu(100), top = Emu(0), right = Emu(100), bottom = Emu(100_000)))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero height`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(left = Emu(0), top = Emu(100), right = Emu(100_000), bottom = Emu(100)))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    // ========================================================================
    // I-SE1 invariant 테스트 (D2=A)
    // ========================================================================

    @Test
    fun `I-SE1 passes when bounds exactly matches geometry calculateBounds`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds = 정확히 동일
        newShape(RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000)))
    }

    @Test
    fun `I-SE1 passes when bounds differs from geometry within epsilon`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds = right + 1 (epsilon padding), bottom + 1 (epsilon padding)
        // abs(100_001 - 100_000) = 1 <= EPSILON (1)
        newShape(RectEMU(Emu(0), Emu(0), Emu(100_001), Emu(100_001)))
    }

    @Test
    fun `I-SE1 passes with epsilon padding on single-axis`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds = right에만 +1 padding
        newShape(RectEMU(Emu(0), Emu(0), Emu(100_001), Emu(100_000)))
    }

    @Test
    fun `I-SE1 violation when bounds left exceeds epsilon from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds.left = 2 (deviation = 2 > EPSILON = 1)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(Emu(2), Emu(0), Emu(100_000), Emu(100_000)))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation when bounds top exceeds epsilon from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds.top = 2 (deviation = 2 > EPSILON = 1)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(Emu(0), Emu(2), Emu(100_000), Emu(100_000)))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation when bounds right exceeds epsilon from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds.right = 100_002 (deviation = 2 > EPSILON = 1)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(Emu(0), Emu(0), Emu(100_002), Emu(100_000)))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation when bounds bottom exceeds epsilon from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds.bottom = 100_002 (deviation = 2 > EPSILON = 1)
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_002)))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation when bounds entirely different from geometry`() {
        // geometry.calculateBounds() = RectEMU(0, 0, 100_000, 100_000)
        // bounds = 완전히 다른 영역
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(Emu(500), Emu(500), Emu(1_000), Emu(1_000)))
        }
        assertThat(ex.invariantId).isEqualTo("I-SE1")
    }

    @Test
    fun `I-SE1 violation message contains bounds and geometryBounds`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(Emu(10), Emu(10), Emu(100_010), Emu(100_010)))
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
                PointEMU(Emu(100), Emu(200)),
                PointEMU(Emu(500), Emu(200)),
                PointEMU(Emu(300), Emu(600))
            )
        )
        // calculateBounds() = RectEMU(100, 200, 500, 600)
        newShape(
            bounds = RectEMU(Emu(100), Emu(200), Emu(500), Emu(600)),
            geometry = polygonGeometry
        )
    }

    @Test
    fun `I-SE1 passes for single-point geometry with epsilon padding`() {
        // Single point → calculateBounds() = RectEMU(500, 500, 500, 500)
        // bounds with +1 padding (I-PE1 + I-SE1 동시 만족)
        val singlePointGeometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(500), Emu(500)), PointEMU(Emu(500), Emu(500)))
        )
        newShape(
            bounds = RectEMU(Emu(500), Emu(500), Emu(501), Emu(501)),
            geometry = singlePointGeometry
        )
    }

    @Test
    fun `I-PE1 fires before I-SE1 when both are violated`() {
        // bounds = zero area (I-PE1 위반) + geometry 불일치 (I-SE1도 잠재 위반)
        // I-PE1이 init에서 먼저 검증되므로 I-PE1 throw 기대
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newShape(RectEMU(Emu(0), Emu(0), Emu(0), Emu(0)))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }
}
