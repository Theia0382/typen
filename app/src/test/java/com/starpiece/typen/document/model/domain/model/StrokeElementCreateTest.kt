package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.absolutePoints
import com.starpiece.typen.document.model.domain.testing.testCreateStroke
import com.starpiece.typen.document.ElementId

/**
 * [StrokeElement.Companion.create] factory 단위 테스트.
 *
 * 검증 항목:
 * - 정상 생성 (다수 points + penConfig → StrokeElement)
 * - bounds 산출 정확성 (min/max 기반)
 * - 단일 점 / 수평선 / 수직선 EPSILON padding (I-PE1 invariant)
 * - 빈 points → IllegalArgumentException
 * - 손글씨 겹침 층(zOrder) 배정 / ElementId 자동 발급
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class StrokeElementCreateTest {

    private fun point(x: Long, y: Long): StrokePoint =
        StrokePoint(x = Emu(x), y = Emu(y), pressure = 0.5f, timestamp = 0L)

    // ===== 정상 생성 =====

    @Test
    fun `create with multiple points produces correct bounds`() {
        val points = listOf(
            point(100_000, 200_000),
            point(500_000, 800_000),
            point(300_000, 400_000)
        )

        val element = testCreateStroke(
            points = points,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        assertThat(element.bounds.left).isEqualTo(Emu(100_000))
        assertThat(element.bounds.top).isEqualTo(Emu(200_000))
        assertThat(element.bounds.right).isEqualTo(Emu(500_000))
        assertThat(element.bounds.bottom).isEqualTo(Emu(800_000))
    }

    @Test
    fun `create preserves pen properties`() {
        val points = listOf(point(0, 0), point(100_000, 100_000))
        val color = 0xFFFF0000.toInt()
        val baseWidth = 3.5f

        val element = testCreateStroke(
            points = points,
            penType = PenType.PRESSURE_PEN,
            color = color,
            baseWidth = baseWidth
        )

        assertThat(element.penType).isEqualTo(PenType.PRESSURE_PEN)
        assertThat(element.color).isEqualTo(color)
        assertThat(element.baseWidth.value).isEqualTo(baseWidth)
    }

    @Test
    fun `create preserves points`() {
        val points = listOf(
            point(10_000, 20_000),
            point(30_000, 40_000),
            point(50_000, 60_000)
        )

        val element = testCreateStroke(
            points = points,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        assertThat(element.absolutePoints).hasSize(3)
        assertThat(element.absolutePoints).isEqualTo(points)
    }

    @Test
    fun `create assigns handwriting tier zOrder`() {
        val points = listOf(point(0, 0), point(100_000, 100_000))

        val element = testCreateStroke(
            points = points,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        // 손글씨 겹침 층 값 — 도형·이미지(0) 보다 위(1). 독립 리터럴(StackingTier 재유도 금지).
        assertThat(element.zOrder).isEqualTo(1)
    }

    @Test
    fun `create generates unique ElementId per call`() {
        val points = listOf(point(0, 0), point(100_000, 100_000))

        val e1 = testCreateStroke(points, PenType.PEN, 0, 2.0f)
        val e2 = testCreateStroke(points, PenType.PEN, 0, 2.0f)

        assertThat(e1.id).isNotEqualTo(e2.id)
    }

    // ===== EPSILON padding (I-PE1 invariant 보장) =====

    @Test
    fun `create with single point applies EPSILON padding`() {
        val points = listOf(point(500_000, 500_000))

        val element = testCreateStroke(
            points = points,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        assertThat(element.bounds.left).isEqualTo(Emu(500_000))
        assertThat(element.bounds.top).isEqualTo(Emu(500_000))
        assertThat(element.bounds.right).isEqualTo(Emu(500_000) + RectEMU.EPSILON)
        assertThat(element.bounds.bottom).isEqualTo(Emu(500_000) + RectEMU.EPSILON)
        assertThat(element.bounds.width.value).isGreaterThan(0)
        assertThat(element.bounds.height.value).isGreaterThan(0)
    }

    @Test
    fun `create with horizontal line applies EPSILON to height`() {
        val points = listOf(
            point(100_000, 300_000),
            point(500_000, 300_000)
        )

        val element = testCreateStroke(
            points = points,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        assertThat(element.bounds.left).isEqualTo(Emu(100_000))
        assertThat(element.bounds.right).isEqualTo(Emu(500_000))
        assertThat(element.bounds.top).isEqualTo(Emu(300_000))
        assertThat(element.bounds.bottom).isEqualTo(Emu(300_000) + RectEMU.EPSILON)
        assertThat(element.bounds.width.value).isGreaterThan(0)
        assertThat(element.bounds.height.value).isGreaterThan(0)
    }

    @Test
    fun `create with vertical line applies EPSILON to width`() {
        val points = listOf(
            point(200_000, 100_000),
            point(200_000, 600_000)
        )

        val element = testCreateStroke(
            points = points,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        assertThat(element.bounds.left).isEqualTo(Emu(200_000))
        assertThat(element.bounds.right).isEqualTo(Emu(200_000) + RectEMU.EPSILON)
        assertThat(element.bounds.top).isEqualTo(Emu(100_000))
        assertThat(element.bounds.bottom).isEqualTo(Emu(600_000))
        assertThat(element.bounds.width.value).isGreaterThan(0)
        assertThat(element.bounds.height.value).isGreaterThan(0)
    }

    // ===== 빈 points =====

    @Test
    fun `create with empty points throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            testCreateStroke(
                points = emptyList(),
                penType = PenType.PEN,
                color = 0xFF000000.toInt(),
                baseWidth = 2.0f
            )
        }
    }

    // ===== 모든 PenType =====

    @Test
    fun `create works with HIGHLIGHTER pen type`() {
        val points = listOf(point(0, 0), point(100_000, 100_000))

        val element = testCreateStroke(
            points = points,
            penType = PenType.HIGHLIGHTER,
            color = 0x80FFFF00.toInt(),
            baseWidth = 10.0f
        )

        assertThat(element.penType).isEqualTo(PenType.HIGHLIGHTER)
    }

    @Test
    fun `create works with ERASER pen type`() {
        val points = listOf(point(0, 0), point(100_000, 100_000))

        val element = testCreateStroke(
            points = points,
            penType = PenType.ERASER,
            color = 0xFF000000.toInt(),
            baseWidth = 5.0f
        )

        assertThat(element.penType).isEqualTo(PenType.ERASER)
    }
}
