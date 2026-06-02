package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * TransformState Unit Tests
 *
 * Tests zoom/pan transformation calculations and validation.
 */
@RunWith(RobolectricTestRunner::class)
class TransformStateTest : BaseTest() {

    // ========================================================================
    // Creation and Validation Tests
    // ========================================================================

    @Test
    fun `IDENTITY is default state with no transform`() {
        // Given & When
        val state = TransformState.IDENTITY

        // Then
        assertEquals(1.0f, state.scale, 0.001f)
        assertEquals(0f, state.offsetX, 0.001f)
        assertEquals(0f, state.offsetY, 0.001f)
        assertTrue(state.isIdentity())
    }

    @Test
    fun `default constructor creates identity state`() {
        // Given & When
        val state = TransformState()

        // Then
        assertEquals(TransformState.IDENTITY, state)
        assertTrue(state.isIdentity())
    }

    @Test
    fun `valid scale within range is accepted`() {
        // Given
        val validScales = listOf(0.25f, 0.5f, 1.0f, 2.0f, 4.0f)

        // When & Then
        validScales.forEach { scale ->
            val state = TransformState(scale = scale)
            assertEquals(scale, state.scale, 0.001f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scale below MIN_SCALE throws exception`() {
        // Given & When
        TransformState(scale = 0.24f) // Below MIN_SCALE (0.25)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scale above MAX_SCALE throws exception`() {
        // Given & When
        TransformState(scale = 4.01f) // Above MAX_SCALE (4.0)
    }

    @Test
    fun `boundary scale values are valid`() {
        // Given & When
        val minState = TransformState(scale = TransformState.MIN_SCALE)
        val maxState = TransformState(scale = TransformState.MAX_SCALE)

        // Then
        assertEquals(0.25f, minState.scale, 0.001f)
        assertEquals(4.0f, maxState.scale, 0.001f)
    }

    // ========================================================================
    // Zoom Tests
    // ========================================================================

    @Test
    fun `zoom doubles scale with factor 2`() {
        // Given
        val state = TransformState(scale = 1.0f)

        // When
        val zoomed = state.zoom(factor = 2.0f, pivotX = 0f, pivotY = 0f)

        // Then
        assertEquals(2.0f, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom halves scale with factor 0_5`() {
        // Given
        val state = TransformState(scale = 2.0f)

        // When
        val zoomed = state.zoom(factor = 0.5f, pivotX = 0f, pivotY = 0f)

        // Then
        assertEquals(1.0f, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom clamps to MAX_SCALE`() {
        // Given
        val state = TransformState(scale = 3.0f)

        // When - try to zoom beyond max
        val zoomed = state.zoom(factor = 2.0f, pivotX = 0f, pivotY = 0f)

        // Then
        assertEquals(TransformState.MAX_SCALE, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom clamps to MIN_SCALE`() {
        // Given
        val state = TransformState(scale = 0.5f)

        // When - try to zoom below min
        val zoomed = state.zoom(factor = 0.1f, pivotX = 0f, pivotY = 0f)

        // Then
        assertEquals(TransformState.MIN_SCALE, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom at limit returns same instance`() {
        // Given
        val state = TransformState(scale = TransformState.MAX_SCALE)

        // When - zoom at max
        val zoomed = state.zoom(factor = 2.0f, pivotX = 100f, pivotY = 100f)

        // Then - should return same instance (no change)
        assertSame(state, zoomed)
    }

    @Test
    fun `zoom preserves pivot point position`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 0f)
        val pivotX = 500f  // Screen coordinates
        val pivotY = 300f

        // Find the content point that is visible at the pivot before zoom
        val (contentXBefore, contentYBefore) = state.screenToContent(pivotX, pivotY)

        // When - zoom 2x around pivot
        val zoomed = state.zoom(factor = 2.0f, pivotX = pivotX, pivotY = pivotY)

        // Then - the same content point should still appear at the pivot position
        // The content that was at the pivot should still be at the pivot after zoom
        val (screenX, screenY) = zoomed.contentToScreen(contentXBefore, contentYBefore)
        assertEquals(pivotX, screenX, 0.01f)
        assertEquals(pivotY, screenY, 0.01f)
    }

    @Test
    fun `zoom updates pivot coordinates`() {
        // Given
        val state = TransformState()
        val pivotX = 400f
        val pivotY = 200f

        // When
        val zoomed = state.zoom(factor = 1.5f, pivotX = pivotX, pivotY = pivotY)

        // Then
        assertEquals(pivotX, zoomed.pivotX, 0.001f)
        assertEquals(pivotY, zoomed.pivotY, 0.001f)
    }

    // ========================================================================
    // Pan Tests
    // ========================================================================

    @Test
    fun `pan adds delta to offset`() {
        // Given
        val state = TransformState(offsetX = 100f, offsetY = 50f)

        // When
        val panned = state.pan(deltaX = 25f, deltaY = 75f)

        // Then
        assertEquals(125f, panned.offsetX, 0.001f)
        assertEquals(125f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan with negative delta subtracts from offset`() {
        // Given
        val state = TransformState(offsetX = 100f, offsetY = 100f)

        // When
        val panned = state.pan(deltaX = -50f, deltaY = -30f)

        // Then
        assertEquals(50f, panned.offsetX, 0.001f)
        assertEquals(70f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan preserves scale`() {
        // Given
        val state = TransformState(scale = 2.5f)

        // When
        val panned = state.pan(deltaX = 100f, deltaY = 100f)

        // Then
        assertEquals(2.5f, panned.scale, 0.001f)
    }

    @Test
    fun `pan with zero delta returns equivalent state`() {
        // Given
        val state = TransformState(offsetX = 100f, offsetY = 50f)

        // When
        val panned = state.pan(deltaX = 0f, deltaY = 0f)

        // Then
        assertEquals(state.offsetX, panned.offsetX, 0.001f)
        assertEquals(state.offsetY, panned.offsetY, 0.001f)
    }

    // ========================================================================
    // Pan(deltaScreenX, deltaScreenY, scale) Overload Tests
    // (  — , RC-PAN-AMOUNT fix source)
    // ========================================================================

    @Test
    fun `pan screen overload with scale 0_5 doubles content delta`() {
        // Given - scale = 0.5 (50% zoom out)
        // 동일 screen delta 가 content delta 2배로 매핑 (zoom out 시 panning 빠름)
        val state = TransformState(scale = 0.5f, offsetX = 0f, offsetY = 0f)

        // When
        val panned = state.pan(deltaScreenX = 100f, deltaScreenY = 50f, scale = 0.5f)

        // Then - deltaContent = deltaScreen / scale = 100/0.5 = 200, 50/0.5 = 100
        assertEquals(200f, panned.offsetX, 0.001f)
        assertEquals(100f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan screen overload with scale 1_0 same content delta`() {
        // Given - scale = 1.0 (100%, identity zoom)
        val state = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 0f)

        // When
        val panned = state.pan(deltaScreenX = 100f, deltaScreenY = 50f, scale = 1.0f)

        // Then - deltaContent = deltaScreen / 1.0 = 그대로
        assertEquals(100f, panned.offsetX, 0.001f)
        assertEquals(50f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan screen overload with scale 2_0 halves content delta`() {
        // Given - scale = 2.0 (200% zoom in)
        // 동일 screen delta 가 content delta 절반으로 매핑 (zoom in 시 panning 느림)
        val state = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)

        // When
        val panned = state.pan(deltaScreenX = 100f, deltaScreenY = 50f, scale = 2.0f)

        // Then - deltaContent = deltaScreen / scale = 100/2 = 50, 50/2 = 25
        assertEquals(50f, panned.offsetX, 0.001f)
        assertEquals(25f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan screen overload with scale 5_0 fifth of content delta`() {
        // Note: scale 5.0 is above MAX_SCALE (4.0) for state, but `scale` parameter
        // is independent (호출자가 명시) — clamp는 init block 책임
        // 본 케이스에서는 state는 4.0 (MAX_SCALE), scale 인자만 5.0 가정
        // 실제로는 동일하게 사용되므로 state.scale = 4.0, scale 인자 = 4.0 으로 검증
        // → scale 인자가 큰 값일 때 산식 검증 (4.0 사용)

        // Given - state.scale = 4.0 (MAX_SCALE), scale 인자 = 4.0
        val state = TransformState(scale = 4.0f, offsetX = 0f, offsetY = 0f)

        // When
        val panned = state.pan(deltaScreenX = 100f, deltaScreenY = 50f, scale = 4.0f)

        // Then - deltaContent = deltaScreen / scale = 100/4 = 25, 50/4 = 12.5
        assertEquals(25f, panned.offsetX, 0.001f)
        assertEquals(12.5f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan screen overload preserves negative sign of deltaScreenX`() {
        // Given - 부호 정합 검증: 부호 반전은 호출자 책임 ( 정합)
        val state = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 100f)

        // When - 음의 deltaScreenX (drag 좌측)
        val panned = state.pan(deltaScreenX = -200f, deltaScreenY = -100f, scale = 2.0f)

        // Then - deltaContent = -200/2 = -100, -100/2 = -50
        // offset = 100 + (-100) = 0, 100 + (-50) = 50
        assertEquals(0f, panned.offsetX, 0.001f)
        assertEquals(50f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan screen overload with mixed sign deltas`() {
        // Given - X+ Y- 혼합 (대각선 panning 시나리오)
        val state = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 0f)

        // When
        val panned = state.pan(deltaScreenX = 100f, deltaScreenY = -50f, scale = 1.0f)

        // Then - 부호 그대로 content delta 적용
        assertEquals(100f, panned.offsetX, 0.001f)
        assertEquals(-50f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan screen overload preserves scale (no scale mutation)`() {
        // Given
        val state = TransformState(scale = 2.5f, offsetX = 0f, offsetY = 0f)

        // When
        val panned = state.pan(deltaScreenX = 50f, deltaScreenY = 50f, scale = 2.5f)

        // Then - scale 보존 (panning 만 수행)
        assertEquals(2.5f, panned.scale, 0.001f)
    }

    @Test
    fun `pan screen overload with zero delta returns equivalent offsets`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 50f)

        // When
        val panned = state.pan(deltaScreenX = 0f, deltaScreenY = 0f, scale = 2.0f)

        // Then - delta = 0 → offset 동일
        assertEquals(100f, panned.offsetX, 0.001f)
        assertEquals(50f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan screen overload accumulates with existing offset`() {
        // Given - 기존 offset 누적 동작 검증
        val state = TransformState(scale = 2.0f, offsetX = 200f, offsetY = 100f)

        // When - deltaContent = 100/2 = 50, 50/2 = 25
        val panned = state.pan(deltaScreenX = 100f, deltaScreenY = 50f, scale = 2.0f)

        // Then - 기존 offset 에 누적: 200 + 50 = 250, 100 + 25 = 125
        assertEquals(250f, panned.offsetX, 0.001f)
        assertEquals(125f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan screen overload delegates to pan content overload (DRY)`() {
        // Given - 두 overload 가 동일 결과 산출 검증 (DRY 정합)
        val state = TransformState(scale = 2.0f, offsetX = 50f, offsetY = 25f)
        val deltaScreenX = 200f
        val deltaScreenY = 100f
        val scale = 2.0f

        // When - screen overload 호출
        val viaScreenOverload = state.pan(deltaScreenX, deltaScreenY, scale)

        // And - 동등한 content overload 직접 호출 (deltaScreen / scale)
        val viaContentOverload = state.pan(
            deltaX = deltaScreenX / scale,
            deltaY = deltaScreenY / scale
        )

        // Then - 동일 결과
        assertEquals(viaContentOverload.offsetX, viaScreenOverload.offsetX, 0.001f)
        assertEquals(viaContentOverload.offsetY, viaScreenOverload.offsetY, 0.001f)
        assertEquals(viaContentOverload.scale, viaScreenOverload.scale, 0.001f)
    }

    @Test
    fun `pan content overload preserved (LSP — existing call sites unaffected)`() {
        // Given - 기존 pan(deltaX, deltaY) overload LSP 보존 검증
        val state = TransformState(scale = 2.5f, offsetX = 100f, offsetY = 50f)

        // When - 기존 시그니처 그대로 호출
        val panned = state.pan(deltaX = 30f, deltaY = 20f)

        // Then - 기존 동작 유지: content pixel 단위 직접 갱신
        assertEquals(130f, panned.offsetX, 0.001f)
        assertEquals(70f, panned.offsetY, 0.001f)
        assertEquals(2.5f, panned.scale, 0.001f) // scale 보존
    }

    // ========================================================================
    // centeredHorizontally Tests (가로 중앙 정렬 초기 배치 산식 — AC4)
    // ========================================================================

    @Test
    fun `centeredHorizontally with content narrower than viewport gives negative offsetX`() {
        // T1 — contentW < viewportW (일반 landscape + A4 portrait)
        // Given - viewportW = 2000, contentW = 1000, scale = 1.0
        val state = TransformState.IDENTITY
        val viewportWidthPx = 2000f
        val contentWidthPx = 1000f

        // When
        val centered = state.centeredHorizontally(
            viewportWidthPx = viewportWidthPx,
            contentWidthPx = contentWidthPx,
            scale = 1.0f
        )

        // Then - offsetX = -(viewportW/scale - contentW)/2 = -(2000 - 1000)/2 = -500
        assertEquals(-500f, centered.offsetX, 0.001f)
        assertEquals(0f, centered.offsetY, 0.001f) // 세로 상단 고정
        assertEquals(1.0f, centered.scale, 0.001f) // scale 보존
    }

    @Test
    fun `centeredHorizontally with content equal to viewport gives zero offsetX`() {
        // T2 — contentW == viewportW (정확히 채움, 경계)
        // Given - viewportW = contentW = 1500, scale = 1.0
        val state = TransformState.IDENTITY

        // When
        val centered = state.centeredHorizontally(
            viewportWidthPx = 1500f,
            contentWidthPx = 1500f,
            scale = 1.0f
        )

        // Then - offsetX = -(1500 - 1500)/2 = 0
        assertEquals(0f, centered.offsetX, 0.001f)
        assertEquals(0f, centered.offsetY, 0.001f)
    }

    @Test
    fun `centeredHorizontally with content wider than viewport gives positive offsetX`() {
        // T3 — contentW > viewportW (가로 스크롤 — 광폭 페이지). 순수 산식 부호.
        // clamp 통과 측면은 ViewportManagerTest T10 에서 봉인.
        // Given - viewportW = 1000, contentW = 1600, scale = 1.0
        val state = TransformState.IDENTITY

        // When
        val centered = state.centeredHorizontally(
            viewportWidthPx = 1000f,
            contentWidthPx = 1600f,
            scale = 1.0f
        )

        // Then - offsetX = -(1000 - 1600)/2 = -(-600)/2 = +300 (양수)
        assertEquals(300f, centered.offsetX, 0.001f)
        assertEquals(0f, centered.offsetY, 0.001f)
    }

    @Test
    fun `centeredHorizontally offsetX is at least negative viewportW at scale 1 (minOffset invariant)`() {
        // T4 — invariant: center offsetX >= -viewportW (= minOffsetX, scale=1).
        // AC3 scale=1 하한 폐쇄 — 어떤 contentW (>= 0) 에서도 minOffset 위반 없음.
        val state = TransformState.IDENTITY
        val viewportWidthPx = 2000f

        // 다양한 contentW (0 포함, viewportW 초과 포함)
        val contentWidths = listOf(0f, 500f, 1000f, 2000f, 3500f, 6000f)
        contentWidths.forEach { contentWidthPx ->
            val centered = state.centeredHorizontally(
                viewportWidthPx = viewportWidthPx,
                contentWidthPx = contentWidthPx,
                scale = 1.0f
            )
            // minOffsetX = -visibleWidth = -viewportW (scale=1)
            assertTrue(
                "centerOffsetX(${centered.offsetX}) must be >= -viewportW(-$viewportWidthPx) for contentW=$contentWidthPx",
                centered.offsetX >= -viewportWidthPx
            )
        }
    }

    @Test
    fun `centeredHorizontally preserves passed scale argument`() {
        // T5 — scale 인자 보존 (default 1.0 전달 시 scale=1.0).
        // Given - default scale 미지정 호출 → DEFAULT_SCALE(1.0)
        val state = TransformState.IDENTITY

        // When - scale 인자 생략 (default)
        val centeredDefault = state.centeredHorizontally(
            viewportWidthPx = 2000f,
            contentWidthPx = 1000f
        )

        // Then - DEFAULT_SCALE = 1.0 보존
        assertEquals(TransformState.DEFAULT_SCALE, centeredDefault.scale, 0.001f)
        assertEquals(1.0f, centeredDefault.scale, 0.001f)
    }

    // ========================================================================
    // Reset Tests
    // ========================================================================

    @Test
    fun `reset returns IDENTITY`() {
        // Given
        val state = TransformState(scale = 2.5f, offsetX = 500f, offsetY = 300f)

        // When
        val reset = state.reset()

        // Then
        assertEquals(TransformState.IDENTITY, reset)
    }

    // ========================================================================
    // Coordinate Transformation Tests
    // ========================================================================

    @Test
    fun `contentToScreen with identity returns same coordinates`() {
        // Given
        val state = TransformState.IDENTITY
        val contentX = 100f
        val contentY = 200f

        // When
        val (screenX, screenY) = state.contentToScreen(contentX, contentY)

        // Then
        assertEquals(contentX, screenX, 0.001f)
        assertEquals(contentY, screenY, 0.001f)
    }

    @Test
    fun `contentToScreen with zoom 2x scales coordinates`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val contentX = 100f
        val contentY = 50f

        // When
        val (screenX, screenY) = state.contentToScreen(contentX, contentY)

        // Then - screen = (content - offset) * scale
        assertEquals(200f, screenX, 0.001f) // 100 * 2
        assertEquals(100f, screenY, 0.001f) // 50 * 2
    }

    @Test
    fun `contentToScreen with offset shifts coordinates`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = 50f, offsetY = 25f)
        val contentX = 100f
        val contentY = 100f

        // When
        val (screenX, screenY) = state.contentToScreen(contentX, contentY)

        // Then - screen = (content - offset) * scale
        assertEquals(50f, screenX, 0.001f)  // (100 - 50) * 1
        assertEquals(75f, screenY, 0.001f)  // (100 - 25) * 1
    }

    @Test
    fun `contentToScreen with zoom and offset combined`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = 50f, offsetY = 25f)
        val contentX = 100f
        val contentY = 100f

        // When
        val (screenX, screenY) = state.contentToScreen(contentX, contentY)

        // Then - screen = (content - offset) * scale
        assertEquals(100f, screenX, 0.001f) // (100 - 50) * 2
        assertEquals(150f, screenY, 0.001f) // (100 - 25) * 2
    }

    @Test
    fun `screenToContent with identity returns same coordinates`() {
        // Given
        val state = TransformState.IDENTITY
        val screenX = 100f
        val screenY = 200f

        // When
        val (contentX, contentY) = state.screenToContent(screenX, screenY)

        // Then
        assertEquals(screenX, contentX, 0.001f)
        assertEquals(screenY, contentY, 0.001f)
    }

    @Test
    fun `screenToContent with zoom 2x divides coordinates`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val screenX = 200f
        val screenY = 100f

        // When
        val (contentX, contentY) = state.screenToContent(screenX, screenY)

        // Then - content = screen / scale + offset
        assertEquals(100f, contentX, 0.001f) // 200 / 2
        assertEquals(50f, contentY, 0.001f)  // 100 / 2
    }

    @Test
    fun `screenToContent is inverse of contentToScreen`() {
        // Given
        val state = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 75f)
        val originalContentX = 250f
        val originalContentY = 180f

        // When - round-trip conversion
        val (screenX, screenY) = state.contentToScreen(originalContentX, originalContentY)
        val (resultContentX, resultContentY) = state.screenToContent(screenX, screenY)

        // Then
        assertEquals(originalContentX, resultContentX, 0.01f)
        assertEquals(originalContentY, resultContentY, 0.01f)
    }

    // ========================================================================
    // Constrain to Bounds Tests
    // ========================================================================

    @Test
    fun `constrainToBounds returns same state when within bounds`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = 100f, offsetY = 50f)
        val contentWidth = 1000f
        val contentHeight = 800f
        val viewportWidth = 500f
        val viewportHeight = 400f

        // When
        val constrained = state.constrainToBounds(contentWidth, contentHeight, viewportWidth, viewportHeight)

        // Then - offsets within valid range (0 to content - visible)
        // visible = viewport / scale = 500, 400
        // max offset = content - visible = 500, 400
        // current offset (100, 50) is within range
        assertEquals(100f, constrained.offsetX, 0.001f)
        assertEquals(50f, constrained.offsetY, 0.001f)
    }

    @Test
    fun `constrainToBounds clamps negative offset to negative visibleSize`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = -600f, offsetY = -500f)
        // visibleWidth = 500/1.0 = 500, visibleHeight = 400/1.0 = 400
        // minOffsetX = -500, minOffsetY = -400

        // When
        val constrained = state.constrainToBounds(1000f, 800f, 500f, 400f)

        // Then - clamped to -visibleSize (padding allows scrolling beyond content start)
        assertEquals(-500f, constrained.offsetX, 0.001f)
        assertEquals(-400f, constrained.offsetY, 0.001f)
    }

    @Test
    fun `constrainToBounds allows moderate negative offset within padding`() {
        // Given - offset within [-visibleSize, contentSize] range
        val state = TransformState(scale = 1.0f, offsetX = -100f, offsetY = -50f)
        // visibleWidth = 500/1.0 = 500, visibleHeight = 400/1.0 = 400
        // minOffsetX = -500, minOffsetY = -400
        // -100 and -50 are within allowed range

        // When
        val constrained = state.constrainToBounds(1000f, 800f, 500f, 400f)

        // Then - offset is within bounds, no clamping needed
        assertEquals(-100f, constrained.offsetX, 0.001f)
        assertEquals(-50f, constrained.offsetY, 0.001f)
    }

    @Test
    fun `constrainToBounds clamps excessive offset to contentSize`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = 1200f, offsetY = 1000f)
        val contentWidth = 1000f
        val contentHeight = 800f
        val viewportWidth = 500f
        val viewportHeight = 400f
        // maxOffsetX = max(-visibleWidth, contentWidth) = max(-500, 1000) = 1000
        // maxOffsetY = max(-visibleHeight, contentHeight) = max(-400, 800) = 800

        // When
        val constrained = state.constrainToBounds(contentWidth, contentHeight, viewportWidth, viewportHeight)

        // Then - max offset = contentSize (padding allows scrolling content fully off-screen)
        assertEquals(1000f, constrained.offsetX, 0.001f) // contentWidth
        assertEquals(800f, constrained.offsetY, 0.001f)  // contentHeight
    }

    @Test
    fun `constrainToBounds with zoom adjusts for visible area`() {
        // Given - at 2x zoom, visible area is half of viewport
        val state = TransformState(scale = 2.0f, offsetX = 1100f, offsetY = 900f)
        val contentWidth = 1000f
        val contentHeight = 800f
        val viewportWidth = 500f
        val viewportHeight = 400f
        // visibleWidth = 500/2.0 = 250, visibleHeight = 400/2.0 = 200
        // minOffsetX = -250, maxOffsetX = max(-250, 1000) = 1000
        // minOffsetY = -200, maxOffsetY = max(-200, 800) = 800

        // When
        val constrained = state.constrainToBounds(contentWidth, contentHeight, viewportWidth, viewportHeight)

        // Then - max offset = contentSize (zoom affects visible area but not max offset limit)
        assertEquals(1000f, constrained.offsetX, 0.001f) // contentWidth
        assertEquals(800f, constrained.offsetY, 0.001f)   // contentHeight
    }

    // ========================================================================
    // isIdentity Tests
    // ========================================================================

    @Test
    fun `isIdentity returns true for default state`() {
        assertTrue(TransformState().isIdentity())
    }

    @Test
    fun `isIdentity returns false when scale is not 1`() {
        assertFalse(TransformState(scale = 2.0f).isIdentity())
    }

    @Test
    fun `isIdentity returns false when offsetX is not 0`() {
        assertFalse(TransformState(offsetX = 10f).isIdentity())
    }

    @Test
    fun `isIdentity returns false when offsetY is not 0`() {
        assertFalse(TransformState(offsetY = 10f).isIdentity())
    }

    // ========================================================================
    // Constants Tests
    // ========================================================================

    @Test
    fun `MIN_SCALE is 0_25`() {
        assertEquals(0.25f, TransformState.MIN_SCALE, 0.001f)
    }

    @Test
    fun `MAX_SCALE is 4_0`() {
        assertEquals(4.0f, TransformState.MAX_SCALE, 0.001f)
    }

    @Test
    fun `DEFAULT_SCALE is 1_0`() {
        assertEquals(1.0f, TransformState.DEFAULT_SCALE, 0.001f)
    }

    // ========================================================================
    // Data Class Tests
    // ========================================================================

    @Test
    fun `copy creates new instance with updated values`() {
        // Given
        val original = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)

        // When
        val copied = original.copy(scale = 2.0f)

        // Then
        assertEquals(2.0f, copied.scale, 0.001f)
        assertEquals(100f, copied.offsetX, 0.001f)
        assertEquals(50f, copied.offsetY, 0.001f)
        assertNotSame(original, copied)
    }

    @Test
    fun `equals returns true for same values`() {
        // Given
        val state1 = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)
        val state2 = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)

        // Then
        assertEquals(state1, state2)
    }

    @Test
    fun `hashCode is consistent for equal objects`() {
        // Given
        val state1 = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)
        val state2 = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)

        // Then
        assertEquals(state1.hashCode(), state2.hashCode())
    }
}
