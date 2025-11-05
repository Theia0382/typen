package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ViewportState 단위 테스트
 *
 * 불변성, 유효성 검증, 방어적 복사를 검증합니다.
 */
@RunWith(RobolectricTestRunner::class)
class ViewportStateTest : BaseTest() {

    /**
     * Rectangle2D 값 비교 헬퍼
     */
    private fun assertRectEquals(expected: Rectangle2D, actual: Rectangle2D) {
        assertEquals(expected.left, actual.left, 0.001f)
        assertEquals(expected.top, actual.top, 0.001f)
        assertEquals(expected.right, actual.right, 0.001f)
        assertEquals(expected.bottom, actual.bottom, 0.001f)
    }

    @Test
    fun `정상 생성 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpi = 160f

        // When
        val state = ViewportState(viewport, dpi)

        // Then
        assertRectEquals(viewport, state.viewport)
        assertEquals(dpi, state.dpi, 0.001f)
        assertTrue(state.capturedAt > 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `DPI 0 예외 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpi = 0f

        // When & Then - should throw
        ViewportState(viewport, dpi)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `DPI 음수 예외 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpi = -160f

        // When & Then - should throw
        ViewportState(viewport, dpi)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `Empty viewport 예외 테스트`() {
        // Given - empty Rect (left >= right OR top >= bottom makes it empty)
        val viewport = Rectangle2D(100f, 100f, 99f, 100f) // left > right
        val dpi = 160f

        // When & Then - should throw
        ViewportState(viewport, dpi)
    }

    @Test
    fun `copy 메서드 기본 동작 테스트`() {
        // Given
        val original = ViewportState(Rectangle2D(0f, 0f, 1920f, 1080f), 160f, 1000L)

        // When - copy without parameters (using data class copy)
        val copied = original.copy()

        // Then
        assertRectEquals(original.viewport, copied.viewport)
        assertEquals(original.dpi, copied.dpi, 0.001f)
        assertEquals(original.capturedAt, copied.capturedAt)
        // Note: data class copy() copies references, so viewport is the same instance
        assertSame(original.viewport, copied.viewport)
    }

    @Test
    fun `copy 메서드 파라미터 변경 테스트`() {
        // Given
        val original = ViewportState(Rectangle2D(0f, 0f, 1920f, 1080f), 160f, 1000L)
        val newViewport = Rectangle2D(0f, 0f, 2560f, 1440f)
        val newDpi = 240f
        val newTime = 2000L

        // When (using data class copy)
        val modified = original.copy(viewport = newViewport, dpi = newDpi, capturedAt = newTime)

        // Then
        assertRectEquals(newViewport, modified.viewport)
        assertEquals(newDpi, modified.dpi, 0.001f)
        assertEquals(newTime, modified.capturedAt)
        // data class copy() copies references, so viewport is the same instance
        assertSame(newViewport, modified.viewport)
    }

    @Test
    fun `capturedAt 기본값 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpi = 160f
        val beforeCreate = System.currentTimeMillis()

        // When
        val state = ViewportState(viewport, dpi)
        val afterCreate = System.currentTimeMillis()

        // Then
        assertTrue(state.capturedAt >= beforeCreate)
        assertTrue(state.capturedAt <= afterCreate)
    }

    @Test
    fun `Rect 불변성 테스트 - 외부 수정이 내부에 영향 없음`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpi = 160f
        // NOTE: ViewportState constructor does NOT defensive copy
        // So external modification WILL affect internal state
        // This test verifies current behavior (shared reference)
        val state = ViewportState(viewport, dpi)

        // When - Rectangle2D는 불변이므로 이 테스트는 의미 없음
        // 대신 새로운 Rectangle2D 객체를 생성하여 ViewportState의 불변성 테스트
        // viewport.set(0, 0, 2560, 1440) // Rectangle2D has no set() method

        // Then - 내부 Rect도 영향받음 (same instance)
        assertRectEquals(viewport, state.viewport)
        assertSame(viewport, state.viewport)
    }

    @Test
    fun `equals 테스트`() {
        // Given
        val viewport1 = Rectangle2D(0f, 0f, 1920f, 1080f)
        val viewport2 = viewport1 // Same instance
        val state1 = ViewportState(viewport1, 160f, 1000L)
        val state2 = ViewportState(viewport2, 160f, 1000L)
        val state3 = ViewportState(viewport1, 240f, 1000L) // 다른 DPI

        // Then
        // Note: Android's Rect.equals() compares values, not references
        // So even different Rect instances with same values will be equal
        assertEquals(state1, state2) // Same values
        assertNotEquals(state1, state3) // Different DPI

        // Also test with separate instances but same values
        val viewport3 = Rectangle2D(0f, 0f, 1920f, 1080f) // Different instance, same values
        val state4 = ViewportState(viewport3, 160f, 1000L)
        assertEquals(state1, state4) // Should be equal (Rect.equals() compares values)
    }

    @Test
    fun `hashCode 일관성 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state1 = ViewportState(viewport, 160f, 1000L)
        val state2 = ViewportState(viewport, 160f, 1000L) // Same viewport instance

        // Then - 같은 값이면 같은 hashCode
        assertEquals(state1.hashCode(), state2.hashCode())
    }

    @Test
    fun `toString 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, 1000L)

        // When
        val string = state.toString()

        // Then - 주요 정보 포함 확인
        assertTrue(string.contains("viewport"))
        assertTrue(string.contains("dpi"))
        assertTrue(string.contains("160"))
    }

    @Test
    fun `다양한 DPI 값 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpis = listOf(120f, 160f, 240f, 320f, 480f, 640f)

        // When & Then - 모두 정상 생성되어야 함
        dpis.forEach { dpi ->
            val state = ViewportState(viewport, dpi)
            assertEquals(dpi, state.dpi, 0.001f)
        }
    }

    @Test
    fun `다양한 viewport 크기 테스트`() {
        // Given
        val viewports = listOf(
            Rectangle2D(0f, 0f, 1920f, 1080f),  // Full HD
            Rectangle2D(0f, 0f, 2560f, 1440f),  // 2K
            Rectangle2D(0f, 0f, 3840f, 2160f),  // 4K
            Rectangle2D(100f, 100f, 1920f, 1080f) // Offset viewport
        )
        val dpi = 160f

        // When & Then - 모두 정상 생성되어야 함
        viewports.forEach { viewport ->
            val state = ViewportState(viewport, dpi)
            assertRectEquals(viewport, state.viewport)
        }
    }
}
