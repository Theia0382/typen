package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * ShapeGeometry 단위 테스트
 *
 * 테스트 범위:
 * - calculateBounds(): 바운딩 박스 계산
 * - normalizedVertices(): 꼭짓점 정규화
 * - validate(): ShapeType별 유효성 검증
 * - vertexCount 프로퍼티
 */
class ShapeGeometryTest {

    // ========================================================================
    // calculateBounds() 테스트
    // ========================================================================

    @Test
    fun `calculateBounds returns empty for empty vertices`() {
        val geometry = ShapeGeometry(vertices = emptyList())

        val bounds = geometry.calculateBounds()

        assertThat(bounds).isEqualTo(RectEMU.empty())
    }

    @Test
    fun `calculateBounds with single vertex returns zero-size rect`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(100000), Emu(200000)))
        )

        val bounds = geometry.calculateBounds()

        assertThat(bounds.left).isEqualTo(Emu(100000))
        assertThat(bounds.top).isEqualTo(Emu(200000))
        assertThat(bounds.right).isEqualTo(Emu(100000))
        assertThat(bounds.bottom).isEqualTo(Emu(200000))
    }

    @Test
    fun `calculateBounds with two vertices returns correct bounding box`() {
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(100000), Emu(200000)),
                PointEMU(Emu(500000), Emu(600000))
            )
        )

        val bounds = geometry.calculateBounds()

        assertThat(bounds.left).isEqualTo(Emu(100000))
        assertThat(bounds.top).isEqualTo(Emu(200000))
        assertThat(bounds.right).isEqualTo(Emu(500000))
        assertThat(bounds.bottom).isEqualTo(Emu(600000))
    }

    @Test
    fun `calculateBounds with reversed vertices still calculates correct bounds`() {
        // vertices[0]이 우하단, vertices[1]이 좌상단인 경우
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(500000), Emu(600000)),
                PointEMU(Emu(100000), Emu(200000))
            )
        )

        val bounds = geometry.calculateBounds()

        assertThat(bounds.left).isEqualTo(Emu(100000))
        assertThat(bounds.top).isEqualTo(Emu(200000))
        assertThat(bounds.right).isEqualTo(Emu(500000))
        assertThat(bounds.bottom).isEqualTo(Emu(600000))
    }

    @Test
    fun `calculateBounds with polygon vertices covers all points`() {
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(200000), Emu(100000)),
                PointEMU(Emu(500000), Emu(300000)),
                PointEMU(Emu(100000), Emu(600000)),
                PointEMU(Emu(400000), Emu(200000))
            )
        )

        val bounds = geometry.calculateBounds()

        assertThat(bounds.left).isEqualTo(Emu(100000))
        assertThat(bounds.top).isEqualTo(Emu(100000))
        assertThat(bounds.right).isEqualTo(Emu(500000))
        assertThat(bounds.bottom).isEqualTo(Emu(600000))
    }

    @Test
    fun `calculateBounds with all same vertices returns zero-size rect at that point`() {
        val point = PointEMU(Emu(300000), Emu(400000))
        val geometry = ShapeGeometry(
            vertices = listOf(point, point, point)
        )

        val bounds = geometry.calculateBounds()

        assertThat(bounds.left).isEqualTo(Emu(300000))
        assertThat(bounds.top).isEqualTo(Emu(400000))
        assertThat(bounds.right).isEqualTo(Emu(300000))
        assertThat(bounds.bottom).isEqualTo(Emu(400000))
    }

    // ========================================================================
    // normalizedVertices() 테스트
    // ========================================================================

    @Test
    fun `normalizedVertices with already normalized 2 vertices returns same`() {
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(100000), Emu(200000)),  // 좌상단
                PointEMU(Emu(500000), Emu(600000))   // 우하단
            )
        )

        val normalized = geometry.normalizedVertices()

        assertThat(normalized[0]).isEqualTo(PointEMU(Emu(100000), Emu(200000)))
        assertThat(normalized[1]).isEqualTo(PointEMU(Emu(500000), Emu(600000)))
    }

    @Test
    fun `normalizedVertices with reversed 2 vertices swaps to topLeft-bottomRight`() {
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(500000), Emu(600000)),  // 우하단 -> 좌상단으로 정규화
                PointEMU(Emu(100000), Emu(200000))   // 좌상단 -> 우하단으로 정규화
            )
        )

        val normalized = geometry.normalizedVertices()

        assertThat(normalized[0]).isEqualTo(PointEMU(Emu(100000), Emu(200000)))
        assertThat(normalized[1]).isEqualTo(PointEMU(Emu(500000), Emu(600000)))
    }

    @Test
    fun `normalizedVertices with mixed coordinates normalizes correctly`() {
        // v0.x < v1.x 이지만 v0.y > v1.y 인 경우
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(100000), Emu(600000)),
                PointEMU(Emu(500000), Emu(200000))
            )
        )

        val normalized = geometry.normalizedVertices()

        assertThat(normalized[0]).isEqualTo(PointEMU(Emu(100000), Emu(200000)))
        assertThat(normalized[1]).isEqualTo(PointEMU(Emu(500000), Emu(600000)))
    }

    @Test
    fun `normalizedVertices with 3 or more vertices returns original`() {
        val vertices = listOf(
            PointEMU(Emu(200000), Emu(100000)),
            PointEMU(Emu(500000), Emu(300000)),
            PointEMU(Emu(100000), Emu(600000))
        )
        val geometry = ShapeGeometry(vertices = vertices)

        val normalized = geometry.normalizedVertices()

        assertThat(normalized).isEqualTo(vertices)
    }

    @Test
    fun `normalizedVertices with 1 vertex returns original`() {
        val vertices = listOf(PointEMU(Emu(100000), Emu(200000)))
        val geometry = ShapeGeometry(vertices = vertices)

        val normalized = geometry.normalizedVertices()

        assertThat(normalized).isEqualTo(vertices)
    }

    @Test
    fun `normalizedVertices with empty vertices returns empty`() {
        val geometry = ShapeGeometry(vertices = emptyList())

        val normalized = geometry.normalizedVertices()

        assertThat(normalized).isEmpty()
    }

    // ========================================================================
    // validate() 테스트
    // ========================================================================

    @Test
    fun `validate LINE with 2 vertices returns true`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100000), Emu(100000)))
        )

        assertThat(geometry.validate(ShapeType.LINE)).isTrue()
    }

    @Test
    fun `validate LINE with 1 vertex returns false`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)))
        )

        assertThat(geometry.validate(ShapeType.LINE)).isFalse()
    }

    @Test
    fun `validate RECTANGLE with 2 vertices returns true`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100000), Emu(100000)))
        )

        assertThat(geometry.validate(ShapeType.RECTANGLE)).isTrue()
    }

    @Test
    fun `validate ELLIPSE with 2 vertices returns true`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100000), Emu(100000)))
        )

        assertThat(geometry.validate(ShapeType.ELLIPSE)).isTrue()
    }

    @Test
    fun `validate ARROW with 2 vertices returns true`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100000), Emu(100000)))
        )

        assertThat(geometry.validate(ShapeType.ARROW)).isTrue()
    }

    @Test
    fun `validate TEXT_BOX with 2 vertices returns true`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100000), Emu(100000)))
        )

        assertThat(geometry.validate(ShapeType.TEXT_BOX)).isTrue()
    }

    @Test
    fun `validate POLYGON with 3 vertices returns true`() {
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(0), Emu(0)),
                PointEMU(Emu(100000), Emu(0)),
                PointEMU(Emu(50000), Emu(100000))
            )
        )

        assertThat(geometry.validate(ShapeType.POLYGON)).isTrue()
    }

    @Test
    fun `validate POLYGON with 2 vertices returns false`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100000), Emu(100000)))
        )

        assertThat(geometry.validate(ShapeType.POLYGON)).isFalse()
    }

    @Test
    fun `validate POLYGON with more than 3 vertices returns true`() {
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(0), Emu(0)),
                PointEMU(Emu(100000), Emu(0)),
                PointEMU(Emu(100000), Emu(100000)),
                PointEMU(Emu(0), Emu(100000))
            )
        )

        assertThat(geometry.validate(ShapeType.POLYGON)).isTrue()
    }

    @Test
    fun `validate empty vertices returns false for all types`() {
        val geometry = ShapeGeometry(vertices = emptyList())

        ShapeType.entries.forEach { type ->
            assertThat(geometry.validate(type)).isFalse()
        }
    }

    // ========================================================================
    // vertexCount 테스트
    // ========================================================================

    @Test
    fun `vertexCount returns correct count`() {
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(0), Emu(0)),
                PointEMU(Emu(100000), Emu(0)),
                PointEMU(Emu(50000), Emu(100000))
            )
        )

        assertThat(geometry.vertexCount).isEqualTo(3)
    }

    @Test
    fun `vertexCount returns 0 for empty geometry`() {
        val geometry = ShapeGeometry(vertices = emptyList())

        assertThat(geometry.vertexCount).isEqualTo(0)
    }

    // ========================================================================
    // controlPoints 테스트
    // ========================================================================

    @Test
    fun `controlPoints defaults to empty list`() {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100000), Emu(100000)))
        )

        assertThat(geometry.controlPoints).isEmpty()
    }

    @Test
    fun `controlPoints preserves provided values`() {
        val controlPts = listOf(PointEMU(Emu(50000), Emu(50000)))
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100000), Emu(100000))),
            controlPoints = controlPts
        )

        assertThat(geometry.controlPoints).hasSize(1)
        assertThat(geometry.controlPoints[0]).isEqualTo(PointEMU(Emu(50000), Emu(50000)))
    }

    // ========================================================================
    // data class 동등성 테스트
    // ========================================================================

    @Test
    fun `data class equality`() {
        val g1 = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100), Emu(100)))
        )
        val g2 = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100), Emu(100)))
        )

        assertThat(g1).isEqualTo(g2)
    }

    @Test
    fun `data class copy preserves unchanged fields`() {
        val original = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(100), Emu(100))),
            controlPoints = listOf(PointEMU(Emu(50), Emu(50)))
        )
        val copied = original.copy(
            vertices = listOf(PointEMU(Emu(200), Emu(200)), PointEMU(Emu(400), Emu(400)))
        )

        assertThat(copied.controlPoints).isEqualTo(original.controlPoints)
        assertThat(copied.vertices).isNotEqualTo(original.vertices)
    }
}
