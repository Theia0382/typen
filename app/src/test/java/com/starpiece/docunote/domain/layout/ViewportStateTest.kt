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
        val original = ViewportState(Rectangle2D(0f, 0f, 1920f, 1080f), 160f, capturedAt = 1000L)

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
        val original = ViewportState(Rectangle2D(0f, 0f, 1920f, 1080f), 160f, capturedAt = 1000L)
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
        val state1 = ViewportState(viewport1, 160f, capturedAt = 1000L)
        val state2 = ViewportState(viewport2, 160f, capturedAt = 1000L)
        val state3 = ViewportState(viewport1, 240f, capturedAt = 1000L) // 다른 DPI

        // Then
        // Note: Android's Rect.equals() compares values, not references
        // So even different Rect instances with same values will be equal
        assertEquals(state1, state2) // Same values
        assertNotEquals(state1, state3) // Different DPI

        // Also test with separate instances but same values
        val viewport3 = Rectangle2D(0f, 0f, 1920f, 1080f) // Different instance, same values
        val state4 = ViewportState(viewport3, 160f, capturedAt = 1000L)
        assertEquals(state1, state4) // Should be equal (Rect.equals() compares values)
    }

    @Test
    fun `hashCode 일관성 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state1 = ViewportState(viewport, 160f, capturedAt = 1000L)
        val state2 = ViewportState(viewport, 160f, capturedAt = 1000L) // Same viewport instance

        // Then - 같은 값이면 같은 hashCode
        assertEquals(state1.hashCode(), state2.hashCode())
    }

    @Test
    fun `toString 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, capturedAt = 1000L)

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

    // ========================================================================
    // v1.1 Transform 확장 테스트 (DOCUNOTE-101)
    // ========================================================================

    @Test
    fun `기본 생성자는 scale 1, offset 0으로 생성`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpi = 160f

        // When
        val state = ViewportState(viewport, dpi)

        // Then
        assertEquals(1.0f, state.scale, 0.001f)
        assertEquals(0f, state.offsetX, 0.001f)
        assertEquals(0f, state.offsetY, 0.001f)
    }

    @Test
    fun `scale, offset 포함 생성 테스트`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpi = 160f
        val scale = 2.0f
        val offsetX = 100f
        val offsetY = 50f

        // When
        val state = ViewportState(viewport, dpi, scale, offsetX, offsetY)

        // Then
        assertEquals(scale, state.scale, 0.001f)
        assertEquals(offsetX, state.offsetX, 0.001f)
        assertEquals(offsetY, state.offsetY, 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scale below MIN_SCALE throws exception`() {
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        ViewportState(viewport, 160f, scale = 0.24f) // Below 0.25
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scale above MAX_SCALE throws exception`() {
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        ViewportState(viewport, 160f, scale = 4.01f) // Above 4.0
    }

    @Test
    fun `getContentViewport with identity returns viewport dimensions`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f)

        // When
        val contentViewport = state.getContentViewport()

        // Then - scale=1, offset=0이므로 viewport와 동일 크기
        assertEquals(0f, contentViewport.left, 0.001f)
        assertEquals(0f, contentViewport.top, 0.001f)
        assertEquals(1920f, contentViewport.right, 0.001f)
        assertEquals(1080f, contentViewport.bottom, 0.001f)
    }

    @Test
    fun `getContentViewport with zoom 2x returns half size`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, scale = 2.0f)

        // When
        val contentViewport = state.getContentViewport()

        // Then - 2배 확대 시 보이는 콘텐츠 영역은 절반
        assertEquals(0f, contentViewport.left, 0.001f)
        assertEquals(0f, contentViewport.top, 0.001f)
        assertEquals(960f, contentViewport.width, 0.001f)  // 1920 / 2
        assertEquals(540f, contentViewport.height, 0.001f) // 1080 / 2
    }

    @Test
    fun `getContentViewport with offset shifts content area`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, offsetX = 100f, offsetY = 50f)

        // When
        val contentViewport = state.getContentViewport()

        // Then
        assertEquals(100f, contentViewport.left, 0.001f)
        assertEquals(50f, contentViewport.top, 0.001f)
        assertEquals(2020f, contentViewport.right, 0.001f)  // 100 + 1920
        assertEquals(1130f, contentViewport.bottom, 0.001f) // 50 + 1080
    }

    @Test
    fun `getContentViewport with zoom and offset combined`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, scale = 2.0f, offsetX = 200f, offsetY = 100f)

        // When
        val contentViewport = state.getContentViewport()

        // Then
        // contentWidth = 1920 / 2 = 960
        // contentHeight = 1080 / 2 = 540
        assertEquals(200f, contentViewport.left, 0.001f)
        assertEquals(100f, contentViewport.top, 0.001f)
        assertEquals(1160f, contentViewport.right, 0.001f)  // 200 + 960
        assertEquals(640f, contentViewport.bottom, 0.001f)  // 100 + 540
    }

    @Test
    fun `toTransformState converts correctly`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, scale = 1.5f, offsetX = 100f, offsetY = 50f)

        // When
        val transformState = state.toTransformState()

        // Then
        assertEquals(state.scale, transformState.scale, 0.001f)
        assertEquals(state.offsetX, transformState.offsetX, 0.001f)
        assertEquals(state.offsetY, transformState.offsetY, 0.001f)
    }

    @Test
    fun `withTransform creates new state with updated transform`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val originalState = ViewportState(viewport, 160f)
        val transformState = TransformState(scale = 2.0f, offsetX = 200f, offsetY = 100f)

        // When
        val newState = originalState.withTransform(transformState)

        // Then
        assertEquals(2.0f, newState.scale, 0.001f)
        assertEquals(200f, newState.offsetX, 0.001f)
        assertEquals(100f, newState.offsetY, 0.001f)
        assertRectEquals(viewport, newState.viewport) // viewport 유지
        assertEquals(originalState.dpi, newState.dpi, 0.001f) // dpi 유지
    }

    @Test
    fun `hasTransform returns false for default state`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f)

        // Then
        assertFalse(state.hasTransform())
    }

    @Test
    fun `hasTransform returns true when scale is not 1`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, scale = 1.5f)

        // Then
        assertTrue(state.hasTransform())
    }

    @Test
    fun `hasTransform returns true when offsetX is not 0`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, offsetX = 10f)

        // Then
        assertTrue(state.hasTransform())
    }

    @Test
    fun `hasTransform returns true when offsetY is not 0`() {
        // Given
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val state = ViewportState(viewport, 160f, offsetY = 10f)

        // Then
        assertTrue(state.hasTransform())
    }

    @Test
    fun `역호환성 - 기존 2개 파라미터로 생성 가능`() {
        // Given - 기존 코드와 동일한 방식
        val viewport = Rectangle2D(0f, 0f, 1920f, 1080f)
        val dpi = 160f

        // When - 기존 2개 파라미터만 사용
        val state = ViewportState(viewport, dpi)

        // Then - 기본값으로 생성되어 기존 동작과 동일
        assertRectEquals(viewport, state.viewport)
        assertEquals(dpi, state.dpi, 0.001f)
        assertEquals(1.0f, state.scale, 0.001f)
        assertEquals(0f, state.offsetX, 0.001f)
        assertEquals(0f, state.offsetY, 0.001f)
        assertFalse(state.hasTransform())
    }

    // ========================================================================
    // dummy() companion 헬퍼 테스트 (DOCUNOTE-146 Stage 5, D6)
    // ========================================================================

    /**
     * **VS-D6-1**: `dummy(160f)` 가 10 inch × 15 inch EMU placeholder viewport 를 생성
     *
     * Planning §3.5.1 — `9_144_000f` (10 inch) × `13_716_000f` (15 inch) EMU.
     * `CoordinateSystem.EMU_PER_INCH * 10` / `* 15` 로 산출.
     */
    @Test
    fun `dummy with default dpi creates 10x15 inch EMU placeholder`() {
        // When
        val state = ViewportState.dummy(160f)

        // Then
        assertEquals(0f, state.viewport.left, 0.001f)
        assertEquals(0f, state.viewport.top, 0.001f)
        assertEquals(9_144_000f, state.viewport.right, 0.001f)    // 10 inch × 914,400 EMU/inch
        assertEquals(13_716_000f, state.viewport.bottom, 0.001f)  // 15 inch × 914,400 EMU/inch
        assertEquals(160f, state.dpi, 0.001f)
    }

    /**
     * **VS-D6-2**: 기본 인자 (`DpiConstants.DEFAULT_DENSITY_DPI` = 160f) 로 호출 가능
     *
     * 인자 생략 시 SSoT (`DpiConstants.DEFAULT_DENSITY_DPI`) 가 적용되어야 함.
     */
    @Test
    fun `dummy with no args uses DpiConstants_DEFAULT_DENSITY_DPI`() {
        // When
        val state = ViewportState.dummy()

        // Then - DpiConstants.DEFAULT_DENSITY_DPI = 160f
        assertEquals(DpiConstants.DEFAULT_DENSITY_DPI, state.dpi, 0.001f)
        assertEquals(160f, state.dpi, 0.001f)  // double-check literal
    }

    /**
     * **VS-D6-3**: 다양한 DPI 값으로 dummy 생성 — viewport rect 는 동일, dpi 만 다름
     */
    @Test
    fun `dummy with various dpi values produces same viewport rect`() {
        val dpis = listOf(72f, 160f, 240f, 320f, 480f, 640f)

        dpis.forEach { dpi ->
            val state = ViewportState.dummy(dpi)
            assertEquals("dpi $dpi", dpi, state.dpi, 0.001f)
            // viewport rect 는 모든 dpi 에서 동일
            assertEquals(9_144_000f, state.viewport.right, 0.001f)
            assertEquals(13_716_000f, state.viewport.bottom, 0.001f)
        }
    }

    /**
     * **VS-D6-4**: dummy 가 생성한 ViewportState 는 `init` 검증 (`!viewport.isEmpty()`) 통과
     *
     * Planning §3.5.1 — `hitTest` placeholder 의 핵심 요구사항: empty 가 아닐 것.
     */
    @Test
    fun `dummy result passes init validation - non-empty viewport`() {
        // When
        val state = ViewportState.dummy(160f)

        // Then - viewport 가 비어있지 않아야 (right > left, bottom > top)
        assertTrue("viewport.right > left", state.viewport.right > state.viewport.left)
        assertTrue("viewport.bottom > top", state.viewport.bottom > state.viewport.top)
        assertFalse("viewport must not be empty", state.viewport.isEmpty())
    }

    /**
     * **VS-D6-5**: dummy 생성 ViewportState 는 transform 미적용 (scale=1, offset=0)
     */
    @Test
    fun `dummy creates state without transform`() {
        // When
        val state = ViewportState.dummy(160f)

        // Then
        assertEquals(TransformState.DEFAULT_SCALE, state.scale, 0.001f)
        assertEquals(0f, state.offsetX, 0.001f)
        assertEquals(0f, state.offsetY, 0.001f)
        assertFalse(state.hasTransform())
    }
}
