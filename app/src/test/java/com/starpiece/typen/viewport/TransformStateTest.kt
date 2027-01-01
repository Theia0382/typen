package com.starpiece.typen.viewport

import com.starpiece.typen.document.Px
import org.junit.Assert.*
import org.junit.Test

/**
 * TransformState Unit Tests
 *
 * Tests zoom/pan transformation calculations and validation.
 */
class TransformStateTest {

    // ========================================================================
    // Creation and Validation Tests
    // ========================================================================

    @Test
    fun `IDENTITY is default state with no transform`() {
        // Given & When
        val state = TransformState.IDENTITY

        // Then
        assertEquals(1.0f, state.scale, 0.001f)
        assertEquals(0f, state.offsetX.value, 0.001f)
        assertEquals(0f, state.offsetY.value, 0.001f)
    }

    @Test
    fun `default constructor creates identity state`() {
        // Given & When
        val state = TransformState()

        // Then
        assertEquals(TransformState.IDENTITY, state)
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
        val zoomed = state.zoom(factor = 2.0f, pivotX = Px(0f), pivotY = Px(0f))

        // Then
        assertEquals(2.0f, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom halves scale with factor 0_5`() {
        // Given
        val state = TransformState(scale = 2.0f)

        // When
        val zoomed = state.zoom(factor = 0.5f, pivotX = Px(0f), pivotY = Px(0f))

        // Then
        assertEquals(1.0f, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom clamps to MAX_SCALE`() {
        // Given
        val state = TransformState(scale = 3.0f)

        // When - try to zoom beyond max
        val zoomed = state.zoom(factor = 2.0f, pivotX = Px(0f), pivotY = Px(0f))

        // Then
        assertEquals(TransformState.MAX_SCALE, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom clamps to MIN_SCALE`() {
        // Given
        val state = TransformState(scale = 0.5f)

        // When - try to zoom below min
        val zoomed = state.zoom(factor = 0.1f, pivotX = Px(0f), pivotY = Px(0f))

        // Then
        assertEquals(TransformState.MIN_SCALE, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom at limit returns same instance`() {
        // Given
        val state = TransformState(scale = TransformState.MAX_SCALE)

        // When - zoom at max
        val zoomed = state.zoom(factor = 2.0f, pivotX = Px(100f), pivotY = Px(100f))

        // Then - should return same instance (no change)
        assertSame(state, zoomed)
    }

    @Test
    fun `zoom preserves pivot point position`() {
        // zoom / screenToContent / contentToScreen 은 origin-relative pivot 의 domain-pure 계약을
        // 유지하므로 (viewport 중앙 screen pivot 중앙 보정은 presentation viewportCascade 귀속),
        // 이 round-trip 항등은 center-pivot 전환 후에도 green 불변이다.
        // Given
        val state = TransformState(scale = 1.0f, offsetX = Px(0f), offsetY = Px(0f))
        val pivotX = 500f  // Screen coordinates
        val pivotY = 300f

        // Find the content point that is visible at the pivot before zoom
        val (contentXBefore, contentYBefore) = state.screenToContent(Px(pivotX), Px(pivotY))

        // When - zoom 2x around pivot
        val zoomed = state.zoom(factor = 2.0f, pivotX = Px(pivotX), pivotY = Px(pivotY))

        // Then - the same content point should still appear at the pivot position
        // The content that was at the pivot should still be at the pivot after zoom
        val (screenX, screenY) = zoomed.contentToScreen(contentXBefore, contentYBefore)
        assertEquals(pivotX, screenX.value, 0.01f)
        assertEquals(pivotY, screenY.value, 0.01f)
    }

    @Test
    fun `zoom updates pivot coordinates`() {
        // Given
        val state = TransformState()
        val pivotX = 400f
        val pivotY = 200f

        // When
        val zoomed = state.zoom(factor = 1.5f, pivotX = Px(pivotX), pivotY = Px(pivotY))

        // Then
        assertEquals(pivotX, zoomed.pivotX.value, 0.001f)
        assertEquals(pivotY, zoomed.pivotY.value, 0.001f)
    }

    // ========================================================================
    // Pan Tests
    // ========================================================================

    @Test
    fun `pan adds delta to offset`() {
        // Given
        val state = TransformState(offsetX = Px(100f), offsetY = Px(50f))

        // When
        val panned = state.pan(deltaX = Px(25f), deltaY = Px(75f))

        // Then
        assertEquals(125f, panned.offsetX.value, 0.001f)
        assertEquals(125f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan with negative delta subtracts from offset`() {
        // Given
        val state = TransformState(offsetX = Px(100f), offsetY = Px(100f))

        // When
        val panned = state.pan(deltaX = Px(-50f), deltaY = Px(-30f))

        // Then
        assertEquals(50f, panned.offsetX.value, 0.001f)
        assertEquals(70f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan preserves scale`() {
        // Given
        val state = TransformState(scale = 2.5f)

        // When
        val panned = state.pan(deltaX = Px(100f), deltaY = Px(100f))

        // Then
        assertEquals(2.5f, panned.scale, 0.001f)
    }

    @Test
    fun `pan with zero delta returns equivalent state`() {
        // Given
        val state = TransformState(offsetX = Px(100f), offsetY = Px(50f))

        // When
        val panned = state.pan(deltaX = Px(0f), deltaY = Px(0f))

        // Then
        assertEquals(state.offsetX.value, panned.offsetX.value, 0.001f)
        assertEquals(state.offsetY.value, panned.offsetY.value, 0.001f)
    }

    // ========================================================================
    // Pan(deltaScreenX, deltaScreenY, scale) Overload Tests
    // (  — , RC-PAN-AMOUNT fix source)
    // ========================================================================

    @Test
    fun `pan screen overload with scale 0_5 doubles content delta`() {
        // Given - scale = 0.5 (50% zoom out)
        // 동일 screen delta 가 content delta 2배로 매핑 (zoom out 시 panning 빠름)
        val state = TransformState(scale = 0.5f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val panned = state.pan(deltaScreenX = Px(100f), deltaScreenY = Px(50f), scale = 0.5f)

        // Then - deltaContent = deltaScreen / scale = 100/0.5 = 200, 50/0.5 = 100
        assertEquals(200f, panned.offsetX.value, 0.001f)
        assertEquals(100f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan screen overload with scale 1_0 same content delta`() {
        // Given - scale = 1.0 (100%, identity zoom)
        val state = TransformState(scale = 1.0f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val panned = state.pan(deltaScreenX = Px(100f), deltaScreenY = Px(50f), scale = 1.0f)

        // Then - deltaContent = deltaScreen / 1.0 = 그대로
        assertEquals(100f, panned.offsetX.value, 0.001f)
        assertEquals(50f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan screen overload with scale 2_0 halves content delta`() {
        // Given - scale = 2.0 (200% zoom in)
        // 동일 screen delta 가 content delta 절반으로 매핑 (zoom in 시 panning 느림)
        val state = TransformState(scale = 2.0f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val panned = state.pan(deltaScreenX = Px(100f), deltaScreenY = Px(50f), scale = 2.0f)

        // Then - deltaContent = deltaScreen / scale = 100/2 = 50, 50/2 = 25
        assertEquals(50f, panned.offsetX.value, 0.001f)
        assertEquals(25f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan screen overload with scale 5_0 fifth of content delta`() {
        // Note: scale 5.0 is above MAX_SCALE (4.0) for state, but `scale` parameter
        // is independent (호출자가 명시) — clamp는 init block 책임
        // 본 케이스에서는 state는 4.0 (MAX_SCALE), scale 인자만 5.0 가정
        // 실제로는 동일하게 사용되므로 state.scale = 4.0, scale 인자 = 4.0 으로 검증
        // → scale 인자가 큰 값일 때 산식 검증 (4.0 사용)

        // Given - state.scale = 4.0 (MAX_SCALE), scale 인자 = 4.0
        val state = TransformState(scale = 4.0f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val panned = state.pan(deltaScreenX = Px(100f), deltaScreenY = Px(50f), scale = 4.0f)

        // Then - deltaContent = deltaScreen / scale = 100/4 = 25, 50/4 = 12.5
        assertEquals(25f, panned.offsetX.value, 0.001f)
        assertEquals(12.5f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan screen overload preserves negative sign of deltaScreenX`() {
        // Given - 부호 정합 검증: 부호 반전은 호출자 책임 ( 정합)
        val state = TransformState(scale = 2.0f, offsetX = Px(100f), offsetY = Px(100f))

        // When - 음의 deltaScreenX (drag 좌측)
        val panned = state.pan(deltaScreenX = Px(-200f), deltaScreenY = Px(-100f), scale = 2.0f)

        // Then - deltaContent = -200/2 = -100, -100/2 = -50
        // offset = 100 + (-100) = 0, 100 + (-50) = 50
        assertEquals(0f, panned.offsetX.value, 0.001f)
        assertEquals(50f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan screen overload with mixed sign deltas`() {
        // Given - X+ Y- 혼합 (대각선 panning 시나리오)
        val state = TransformState(scale = 1.0f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val panned = state.pan(deltaScreenX = Px(100f), deltaScreenY = Px(-50f), scale = 1.0f)

        // Then - 부호 그대로 content delta 적용
        assertEquals(100f, panned.offsetX.value, 0.001f)
        assertEquals(-50f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan screen overload preserves scale (no scale mutation)`() {
        // Given
        val state = TransformState(scale = 2.5f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val panned = state.pan(deltaScreenX = Px(50f), deltaScreenY = Px(50f), scale = 2.5f)

        // Then - scale 보존 (panning 만 수행)
        assertEquals(2.5f, panned.scale, 0.001f)
    }

    @Test
    fun `pan screen overload with zero delta returns equivalent offsets`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = Px(100f), offsetY = Px(50f))

        // When
        val panned = state.pan(deltaScreenX = Px(0f), deltaScreenY = Px(0f), scale = 2.0f)

        // Then - delta = 0 → offset 동일
        assertEquals(100f, panned.offsetX.value, 0.001f)
        assertEquals(50f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan screen overload accumulates with existing offset`() {
        // Given - 기존 offset 누적 동작 검증
        val state = TransformState(scale = 2.0f, offsetX = Px(200f), offsetY = Px(100f))

        // When - deltaContent = 100/2 = 50, 50/2 = 25
        val panned = state.pan(deltaScreenX = Px(100f), deltaScreenY = Px(50f), scale = 2.0f)

        // Then - 기존 offset 에 누적: 200 + 50 = 250, 100 + 25 = 125
        assertEquals(250f, panned.offsetX.value, 0.001f)
        assertEquals(125f, panned.offsetY.value, 0.001f)
    }

    @Test
    fun `pan screen overload delegates to pan content overload (DRY)`() {
        // Given - 두 overload 가 동일 결과 산출 검증 (DRY 정합)
        val state = TransformState(scale = 2.0f, offsetX = Px(50f), offsetY = Px(25f))
        val deltaScreenX = 200f
        val deltaScreenY = 100f
        val scale = 2.0f

        // When - screen overload 호출
        val viaScreenOverload = state.pan(Px(deltaScreenX), Px(deltaScreenY), scale)

        // And - 동등한 content overload 직접 호출 (deltaScreen / scale)
        val viaContentOverload = state.pan(
            deltaX = Px(deltaScreenX / scale),
            deltaY = Px(deltaScreenY / scale)
        )

        // Then - 동일 결과
        assertEquals(viaContentOverload.offsetX.value, viaScreenOverload.offsetX.value, 0.001f)
        assertEquals(viaContentOverload.offsetY.value, viaScreenOverload.offsetY.value, 0.001f)
        assertEquals(viaContentOverload.scale, viaScreenOverload.scale, 0.001f)
    }

    @Test
    fun `pan content overload preserved (LSP — existing call sites unaffected)`() {
        // Given - 기존 pan(deltaX, deltaY) overload LSP 보존 검증
        val state = TransformState(scale = 2.5f, offsetX = Px(100f), offsetY = Px(50f))

        // When - 기존 시그니처 그대로 호출
        val panned = state.pan(deltaX = Px(30f), deltaY = Px(20f))

        // Then - 기존 동작 유지: content pixel 단위 직접 갱신
        assertEquals(130f, panned.offsetX.value, 0.001f)
        assertEquals(70f, panned.offsetY.value, 0.001f)
        assertEquals(2.5f, panned.scale, 0.001f) // scale 보존
    }

    // ========================================================================
    // computeFitScale Tests (T4 — fit-whole binding axis + coerceIn + 소문서 상한)
    // ========================================================================

    @Test
    fun `computeFitScale picks height as binding axis for A4 portrait (real device)`() {
        // T4 — 실기기 viewport 2330x1494, A4 first page contentW=2314.96 / pageHeight=3274.02,
        // m=0.92. widthFit=0.926, heightFit=0.4198 → min = heightFit (세로 지배).
        val fitScale = TransformState.computeFitScale(
            viewportWidthPx = Px(2330f),
            viewportHeightPx = Px(1494f),
            fitWidthPx = Px(2314.96f),
            fitHeightPx = Px(3274.02f),
            marginFactor = TransformState.MARGIN_FACTOR
        )

        // heightFit = (1494 * 0.92) / 3274.02 = 0.41982...
        assertEquals(0.4198f, fitScale, 0.001f)
    }

    @Test
    fun `computeFitScale picks width as binding axis when page is short`() {
        // T4 — 세로가 짧아 가로가 binding axis 가 되는 경우.
        // widthFit = (1000*0.92)/4000 = 0.23, heightFit = (2000*0.92)/1000 = 1.84
        // → min = widthFit = 0.23, 단 MIN_SCALE(0.25) floor 적용 → 0.25.
        val fitScale = TransformState.computeFitScale(
            viewportWidthPx = Px(1000f),
            viewportHeightPx = Px(2000f),
            fitWidthPx = Px(4000f),
            fitHeightPx = Px(1000f),
            marginFactor = TransformState.MARGIN_FACTOR
        )

        // raw = 0.23 < MIN_SCALE(0.25) → coerceIn 으로 0.25 floor.
        assertEquals(TransformState.MIN_SCALE, fitScale, 0.001f)
    }

    @Test
    fun `computeFitScale clamps small document to 1_0 upper bound (no over-magnify)`() {
        // T4 — 소문서 (첫 페이지가 viewport 보다 작아 raw > 1.0). 과확대 방지 1.0 상한.
        // widthFit = (2000*0.92)/500 = 3.68, heightFit = (1500*0.92)/600 = 2.3
        // → raw = min = 2.3 (> 1.0) → min(raw, DEFAULT_SCALE) = 1.0.
        val fitScale = TransformState.computeFitScale(
            viewportWidthPx = Px(2000f),
            viewportHeightPx = Px(1500f),
            fitWidthPx = Px(500f),
            fitHeightPx = Px(600f),
            marginFactor = TransformState.MARGIN_FACTOR
        )

        assertEquals(TransformState.DEFAULT_SCALE, fitScale, 0.001f)
    }

    @Test
    fun `computeFitScale result always satisfies init invariant range`() {
        // T4 — 어떤 입력에서도 결과는 [MIN_SCALE, MAX_SCALE] 안 (init 불변식 위반 차단).
        val cases = listOf(
            // viewportW, viewportH, contentW, pageHeight
            floatArrayOf(2330f, 1494f, 2314.96f, 3274.02f), // A4 진입
            floatArrayOf(1000f, 2000f, 4000f, 1000f),       // floor case
            floatArrayOf(2000f, 1500f, 500f, 600f),         // 소문서 상한
            floatArrayOf(800f, 600f, 100000f, 100000f)      // 극단 과축소 (floor)
        )
        cases.forEach { (vw, vh, cw, ph) ->
            val fitScale = TransformState.computeFitScale(Px(vw), Px(vh), Px(cw), Px(ph))
            assertTrue(
                "fitScale($fitScale) must be in [${TransformState.MIN_SCALE}, ${TransformState.MAX_SCALE}]",
                fitScale in TransformState.MIN_SCALE..TransformState.MAX_SCALE
            )
        }
    }

    @Test
    fun `computeFitScale rejects non-positive arguments`() {
        // TS-EQ — ContainPlacement.of 위임으로 전파된 강화된 전제조건을 computeFitScale
        // 표면에서 직접 관측한다. 위임을 되돌리거나 require 를 걷어내면 이 가드가 RED 가 된다.
        assertThrows(IllegalArgumentException::class.java) {
            TransformState.computeFitScale(
                viewportWidthPx = Px(0f),
                viewportHeightPx = Px(1494f),
                fitWidthPx = Px(2314.96f),
                fitHeightPx = Px(3274.02f)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            TransformState.computeFitScale(
                viewportWidthPx = Px(2330f),
                viewportHeightPx = Px(0f),
                fitWidthPx = Px(2314.96f),
                fitHeightPx = Px(3274.02f)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            TransformState.computeFitScale(
                viewportWidthPx = Px(2330f),
                viewportHeightPx = Px(1494f),
                fitWidthPx = Px(0f),
                fitHeightPx = Px(3274.02f)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            TransformState.computeFitScale(
                viewportWidthPx = Px(2330f),
                viewportHeightPx = Px(1494f),
                fitWidthPx = Px(2314.96f),
                fitHeightPx = Px(-1f)
            )
        }
    }

    @Test
    fun `computeFitScale uses MARGIN_FACTOR default`() {
        // T4 — marginFactor 생략 시 MARGIN_FACTOR(0.92) 적용 (default 와 명시값 동치).
        val withDefault = TransformState.computeFitScale(
            viewportWidthPx = Px(2330f),
            viewportHeightPx = Px(1494f),
            fitWidthPx = Px(2314.96f),
            fitHeightPx = Px(3274.02f)
        )
        val withExplicit = TransformState.computeFitScale(
            viewportWidthPx = Px(2330f),
            viewportHeightPx = Px(1494f),
            fitWidthPx = Px(2314.96f),
            fitHeightPx = Px(3274.02f),
            marginFactor = TransformState.MARGIN_FACTOR
        )
        assertEquals(withExplicit, withDefault, 0.0f)
    }

    // ========================================================================
    // centered Tests (T5 — 가로 + 세로 양축 중앙 초기 배치 산식)
    // ========================================================================

    @Test
    fun `centered places content at both-axis center (real device A4)`() {
        // T5 — 실기기 viewport 2330x1494, A4 contentW=2314.96 / pageHeight=3274.02, fit-whole scale.
        // offsetX = (2314.96 - 2330)/2 = -7.52, offsetY = (3274.02 - 1494)/2 = +890.01.
        val state = TransformState.IDENTITY
        val fitScale = 0.4198f

        val centered = state.centered(
            viewportWidthPx = Px(2330f),
            viewportHeightPx = Px(1494f),
            fitWidthPx = Px(2314.96f),
            fitHeightPx = Px(3274.02f),
            scale = fitScale
        )

        assertEquals(-7.52f, centered.offsetX.value, 0.01f)
        assertEquals(890.01f, centered.offsetY.value, 0.01f) // 양수 — 세로 중앙
        assertEquals(fitScale, centered.scale, 0.001f) // scale 보존
    }

    @Test
    fun `centered offsetX is negative when content narrower than viewport`() {
        // T5 — contentW < viewportW → offsetX = (1000 - 2000)/2 = -500.
        val centered = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(2000f),
            viewportHeightPx = Px(1500f),
            fitWidthPx = Px(1000f),
            fitHeightPx = Px(800f),
            scale = 1.0f
        )

        assertEquals(-500f, centered.offsetX.value, 0.001f)
        // offsetY = (800 - 1500)/2 = -350.
        assertEquals(-350f, centered.offsetY.value, 0.001f)
    }

    @Test
    fun `centered offsetX is positive when content wider than viewport`() {
        // T5 — contentW > viewportW → offsetX = (1600 - 1000)/2 = +300 (가로 스크롤).
        val centered = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(1000f),
            viewportHeightPx = Px(800f),
            fitWidthPx = Px(1600f),
            fitHeightPx = Px(600f),
            scale = 1.0f
        )

        assertEquals(300f, centered.offsetX.value, 0.001f)
        // offsetY = (600 - 800)/2 = -100.
        assertEquals(-100f, centered.offsetY.value, 0.001f)
    }

    @Test
    fun `centered offsetY is positive when first page shorter than viewport`() {
        // T5 — pageHeight < viewportH → offsetY > 0 (페이지가 viewport 안에서 세로 중앙).
        val centered = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(2000f),
            viewportHeightPx = Px(1494f),
            fitWidthPx = Px(1800f),
            fitHeightPx = Px(3274.02f),
            scale = 0.42f
        )

        // offsetY = (3274.02 - 1494)/2 = 890.01 (양수).
        assertEquals(890.01f, centered.offsetY.value, 0.01f)
        assertTrue("offsetY must be positive (page shorter than viewport)", centered.offsetY.value > 0f)
    }

    @Test
    fun `centered offset is scale-independent`() {
        // T5 — 산식이 scale 인자에 의존하지 않음 (offset 은 scale 무관, scale 만 갱신).
        val a = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(2000f), viewportHeightPx = Px(1500f),
            fitWidthPx = Px(1000f), fitHeightPx = Px(800f), scale = 0.25f
        )
        val b = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(2000f), viewportHeightPx = Px(1500f),
            fitWidthPx = Px(1000f), fitHeightPx = Px(800f), scale = 4.0f
        )

        assertEquals(a.offsetX.value, b.offsetX.value, 0.0f)
        assertEquals(a.offsetY.value, b.offsetY.value, 0.0f)
        assertEquals(0.25f, a.scale, 0.001f)
        assertEquals(4.0f, b.scale, 0.001f)
    }

    @Test
    fun `centered preserves passed scale argument default`() {
        // T5 — scale 인자 생략 시 DEFAULT_SCALE(1.0) 보존.
        val centeredDefault = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(2000f),
            viewportHeightPx = Px(1500f),
            fitWidthPx = Px(1000f),
            fitHeightPx = Px(800f)
        )

        assertEquals(TransformState.DEFAULT_SCALE, centeredDefault.scale, 0.001f)
    }

    // ========================================================================
    // T8 (DOCUNOTE-228) — segmentCenterOffset 리터럴 + centered 위임 등가 (DP9)
    //
    // 사본 SSoT 귀속(§2.3.2): domain helper 신설 + centered 세로항 위임 + (clamp 교차검증은
    // `core/rendering` 의 ViewportManagerTest 에 위치 — ViewportManager 의존).
    // ========================================================================

    @Test
    fun `segmentCenterOffset computes pageTop plus half height difference`() {
        // 손계산 리터럴 (R8): 500 + (800 - 300)/2 = 500 + 250 = 750.
        val offsetY = TransformState.segmentCenterOffset(
            segmentStartPx = Px(500f),
            segmentLengthPx = Px(800f),
            viewportLengthPx = Px(300f)
        )

        assertEquals(750f, offsetY.value, 0.001f)
    }

    @Test
    fun `segmentCenterOffset seals the JUMP-Y literal (no scale parameter — UDQ-1=A)`() {
        // scale 인자 자체가 없다 — center-pivot 소거가 시그니처 수준에서 구조적으로 보장된다
        // (UDQ-1=A, 분기 0). scale 무관성의 **실증**은 ViewportManagerTest ①(같은 page 를
        // scale 0.5/2.0 로 점프해 동일 offsetY 리터럴로 수렴)이 담당한다 — 같은 인자로 같은
        // 순수 함수를 두 번 불러 비교하는 형태는 어떤 구현에서도 참이라 정보를 담지 못한다.
        val offsetY = TransformState.segmentCenterOffset(
            segmentStartPx = Px(1870.866f),
            segmentLengthPx = Px(1870.866f),
            viewportLengthPx = Px(1000f)
        )

        assertEquals(2306.299f, offsetY.value, 0.01f)
    }

    @Test
    fun `segmentCenterOffset at pageTop zero matches centered vertical term (DP9 equivalence)`() {
        // DP9 — centered() 는 segmentCenterOffset(0f, ...) 위임이다. 두 production 경로를
        // 직접 대조 (replica 재유도 아님 — 양쪽 다 production 호출).
        val viewportHeightPx = 1494f
        val pageHeightPx = 3274.02f

        val delegated = TransformState.segmentCenterOffset(
            segmentStartPx = Px(0f),
            segmentLengthPx = Px(pageHeightPx),
            viewportLengthPx = Px(viewportHeightPx)
        )
        val centered = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(2000f),
            viewportHeightPx = Px(viewportHeightPx),
            fitWidthPx = Px(1800f),
            fitHeightPx = Px(pageHeightPx),
            scale = 0.42f
        )

        assertEquals(delegated.value, centered.offsetY.value, 0.0f)
    }

    // ========================================================================
    // Center-pivot forward / round-trip Tests
    // (P1 — 양축 scale-불변 중앙 고정점, T1 — page center 중앙 매핑, T2 — round-trip 항등 X·Y)
    //
    // viewport 중앙 screen pivot forward 모델:
    //   screen = (c − offset)·scale + P·(1 − scale)   (P = viewport / 2)
    // 이 모델은 production [TransformState.contentToScreen] (4-arg, transformOrigin = Px/Py 공급) 가
    // 직접 인코딩하며, inverse 는 [TransformState.screenToContent] (transformOrigin = Px/Py 공급) 가
    // 담당한다. 본 그룹의 모든 oracle 은 replica 산식 재유도 없이 production 함수를 직접 호출한다
    // (forward = 4-arg contentToScreen, inverse = 4-arg screenToContent, offset = centered).
    // 무인자 [contentToScreen] (origin=0, pivot-naive) 은 화면 forward 가 아니므로 사용하지 않는다.
    // ========================================================================

    @Test
    fun `P1 forward keeps content center fixed at screen center across scale (both axes)`() {
        // P1 — 화면 중앙에 매핑되는 content 고정점 c* = offset + P 가 scale 전반 화면 P 에 불변.
        // viewport 2330x1494 → Px=1165, Py=747. offsetX=-7.52, offsetY=890.01 (실기기 fit-whole).
        // production [contentToScreen] (4-arg, transformOrigin = Px/Py 공급) 직접 호출 — replica 금지.
        // 독립 리터럴 기대값: forward(c*=offset+Px, ..., Px, Py) == (Px, Py) = (1165, 747).
        //
        // pre-fix RED 대조: origin=0 forward (2-arg [contentToScreen], pivot-naive) 는 c* 를
        //   scale=0.25 에서 화면 Px=1165 가 아닌 291.25 (= c*·0.25, 좌상단 collapse) 로 매핑하여
        //   본 P1 단언을 위반한다. center-pivot (4-arg) 의 pivot 항 P·(1−scale) 이 그 collapse 를
        //   상쇄해 Px 불변으로 봉인한다.
        val px = 1165f
        val py = 747f
        val offsetX = -7.52f
        val offsetY = 890.01f
        // content 고정점: 화면 중앙에 오는 content 좌표.
        val fixedContentX = offsetX + px
        val fixedContentY = offsetY + py

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)) {
            val state = TransformState(scale = scale, offsetX = Px(offsetX), offsetY = Px(offsetY))
            val (screenX, screenY) = state.contentToScreen(Px(fixedContentX), Px(fixedContentY), Px(px), Px(py))
            assertEquals("X fixed point must map to Px at scale=$scale", px, screenX.value, 0.01f)
            assertEquals("Y fixed point must map to Py at scale=$scale", py, screenY.value, 0.01f)
        }
    }

    @Test
    fun `P1 forward maps page center to viewport center under both-axis centered offset`() {
        // P1 — production centered(...) offset 하에서 page/content 중심이 화면 중앙 (Px, Py) 에
        // 매핑됨을 production [contentToScreen] (4-arg) 직접 검증 (scale-불변 정중앙).
        // offset = centered(...) (production), forward = contentToScreen (production) — replica 금지.
        val viewportW = 2330f
        val viewportH = 1494f
        val contentW = 2314.96f
        val pageH = 3274.02f
        val px = viewportW / 2f  // 1165
        val py = viewportH / 2f  // 747

        val centered = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(viewportW),
            viewportHeightPx = Px(viewportH),
            fitWidthPx = Px(contentW),
            fitHeightPx = Px(pageH),
            scale = 0.4198f
        )
        // content 가로 중심 = contentW/2, page 세로 중심 = pageH/2.
        val contentCenterX = contentW / 2f
        val pageCenterY = pageH / 2f

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)) {
            // production centered offset 을 유지한 채 scale 만 변주.
            val state = centered.copy(scale = scale)
            val (screenX, screenY) = state.contentToScreen(Px(contentCenterX), Px(pageCenterY), Px(px), Px(py))
            assertEquals("content center → Px at scale=$scale", px, screenX.value, 0.01f)
            assertEquals("page center → Py at scale=$scale", py, screenY.value, 0.01f)
        }
    }

    @Test
    fun `screenToContent is inverse of center-pivot forward across scale (both axes)`() {
        // T2 — round-trip 항등: screenToContent(contentToScreen(c, c, Px, Py), Px, Py) == c.
        // forward = production contentToScreen (4-arg), inverse = production screenToContent (4-arg)
        // → round-trip 이 production-composition 으로 닫힘 (replica false-green 차단).
        val px = 1165f
        val py = 747f
        val offsetX = -7.52f
        val offsetY = 890.01f
        val contentPoints = floatArrayOf(0f, 137.5f, 1000f, 2314.96f, 3274.02f)

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f)) {
            val state = TransformState(scale = scale, offsetX = Px(offsetX), offsetY = Px(offsetY))
            for (c in contentPoints) {
                // production forward (center-pivot, transformOrigin = Px/Py).
                val (screenX, screenY) = state.contentToScreen(Px(c), Px(c), Px(px), Px(py))
                // production inverse (center-pivot, transformOrigin = Px/Py).
                val (contentX, contentY) = state.screenToContent(screenX, screenY, Px(px), Px(py))
                assertEquals(
                    "round-trip X identity at scale=$scale c=$c",
                    c, contentX.value, 0.01f
                )
                assertEquals(
                    "round-trip Y identity at scale=$scale c=$c",
                    c, contentY.value, 0.01f
                )
            }
        }
    }

    @Test
    fun `screenToContent with non-zero pivot differs from zero-pivot inverse at non-unit scale`() {
        // T2 negative oracle — pivot 항이 inverse 에 실제로 반영됨을 단정.
        // scale ≠ 1.0 에서 transformOrigin = Px 공급 vs 0 공급은 서로 다른 content 를 산출한다
        // (동일하면 pivot 무시 회귀). scale=1.0 에서는 pivot 항 (1−scale)=0 이라 동치여야 한다.
        val px = 1165f
        val py = 747f
        val state = TransformState(scale = 0.42f, offsetX = Px(-7.52f), offsetY = Px(890.01f))
        val screenX = 800f
        val screenY = 600f

        val (withPivotX, withPivotY) = state.screenToContent(Px(screenX), Px(screenY), Px(px), Px(py))
        val (zeroPivotX, zeroPivotY) = state.screenToContent(Px(screenX), Px(screenY), Px(0f), Px(0f))
        assertNotEquals(withPivotX.value, zeroPivotX.value, 0.01f)
        assertNotEquals(withPivotY.value, zeroPivotY.value, 0.01f)

        // scale=1.0 동치 가드: pivot 항 (1 − scale) = 0 → pivot 공급 무관.
        val unit = TransformState(scale = 1.0f, offsetX = Px(-7.52f), offsetY = Px(890.01f))
        val (u1x, u1y) = unit.screenToContent(Px(screenX), Px(screenY), Px(px), Px(py))
        val (u0x, u0y) = unit.screenToContent(Px(screenX), Px(screenY), Px(0f), Px(0f))
        assertEquals(u0x.value, u1x.value, 0.001f)
        assertEquals(u0y.value, u1y.value, 0.001f)
    }

    // ========================================================================
    // Center-pivot UX collapse 부재 Tests (D-201-5=B 2층 — fit 진입 + scale 변주)
    //
    // fit 진입 offset 을 production [TransformState.centered] 으로 산출하고 scale 만
    // 0.25..1.0 변주하여, 화면 중앙에 매핑되는 content 점이 collapse (좌상단 이탈) 하지
    // 않음을 정량 관측한다. center-pivot forward (4-arg [contentToScreen], transformOrigin
    // = Px/Py 공급) 는 content 중심을 화면 중앙 (Px, Py) 에 scale-불변 고정한다.
    //
    // 반면 origin=0 forward (무인자 [contentToScreen], pivot-naive) 는 동일 content 중심을
    // scale 의존 위치로 매핑하여 scale < 1 에서 화면 좌상단 (0,0) 쪽으로 이탈한다 (collapse).
    // 이 차이를 negative oracle 로 영속 박아 origin=0 회귀를 RED 로 즉시 감지한다.
    //
    // 모든 oracle 은 replica 산식 재유도 없이 production 함수 (centered / contentToScreen)
    // 만 직접 호출한다.
    // ========================================================================

    @Test
    fun `centered fit offset keeps content center at screen center across zoom-out scale`() {
        // 2층 UX collapse 부재 — production centered(...) fit 진입 offset 하에서 content 중심이
        // scale 0.25..1.0 전 범위 화면 중앙 (Px, Py) 에 collapse 없이 고정됨.
        // offset = centered (production), forward = 4-arg contentToScreen (production) — replica 금지.
        val viewportW = 2330f
        val viewportH = 1494f
        val contentW = 2314.96f
        val pageH = 3274.02f
        val px = viewportW / 2f  // 1165
        val py = viewportH / 2f  // 747

        // production fit-whole scale 산출 + production fit 진입 offset 산출.
        val fitScale = TransformState.computeFitScale(
            viewportWidthPx = Px(viewportW),
            viewportHeightPx = Px(viewportH),
            fitWidthPx = Px(contentW),
            fitHeightPx = Px(pageH)
        )
        // centered() 의 offset 산식은 scale 독립 (centeredOffset = (content − viewport)/2) 이고
        //   직후 fit.copy(scale = scale) 로 scale 만 변주하므로, fitScale 은 fit 진입 상태를 seed 할
        //   뿐 단언 결과에 무영향이다. loop 의 0.42f 리터럴은 fitScale (≈0.4198) 과 우연히 근접하나
        //   거기서 유도된 값이 아니다 (scale 을 독립 변주해 collapse 를 노출시킨다).
        val fit = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(viewportW),
            viewportHeightPx = Px(viewportH),
            fitWidthPx = Px(contentW),
            fitHeightPx = Px(pageH),
            scale = fitScale
        )
        // content 가로 중심 = contentW/2, page 세로 중심 = pageH/2.
        val contentCenterX = contentW / 2f
        val pageCenterY = pageH / 2f

        // fit 진입 후 scale 만 0.25..1.0 변주 (zoom-out 범위 — collapse 가 가장 잘 드러남).
        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 0.75f, 1.0f)) {
            val state = fit.copy(scale = scale)
            val (screenX, screenY) = state.contentToScreen(Px(contentCenterX), Px(pageCenterY), Px(px), Px(py))
            assertEquals(
                "content center must stay at screen center Px (no collapse) at scale=$scale",
                px, screenX.value, 0.01f
            )
            assertEquals(
                "page center must stay at screen center Py (no collapse) at scale=$scale",
                py, screenY.value, 0.01f
            )
        }
    }

    @Test
    fun `origin-zero forward collapses content center toward upper-left at zoom-out scale`() {
        // negative oracle (UDQ-3=A 영속) — D-201-5=A (origin=0) 회귀 시 collapse 재발을 영속 박음.
        // 동일 production centered fit offset + content 중심에 대해, origin=0 forward
        // (무인자 contentToScreen, pivot-naive) 는 화면 중앙 (Px) 에 매핑되지 않고 scale 의존으로
        // 좌상단 (0) 쪽으로 이탈한다. center-pivot forward 와 origin=0 forward 가 동일하면
        // pivot 무시 회귀이므로 assertNotEquals 로 차단한다.
        // (선례: screenToContent non-zero pivot 영속 negative oracle.)
        val viewportW = 2330f
        val viewportH = 1494f
        val contentW = 2314.96f
        val pageH = 3274.02f
        val px = viewportW / 2f  // 1165
        val py = viewportH / 2f  // 747

        val fitScale = TransformState.computeFitScale(
            viewportWidthPx = Px(viewportW),
            viewportHeightPx = Px(viewportH),
            fitWidthPx = Px(contentW),
            fitHeightPx = Px(pageH)
        )
        val fit = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(viewportW),
            viewportHeightPx = Px(viewportH),
            fitWidthPx = Px(contentW),
            fitHeightPx = Px(pageH),
            scale = fitScale
        )
        val contentCenterX = contentW / 2f
        val pageCenterY = pageH / 2f

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 0.75f)) {  // scale < 1 — collapse 발생 구간
            val state = fit.copy(scale = scale)
            // center-pivot forward (production, 4-arg) — 화면 중앙 고정 (collapse 부재).
            val (centerX, centerY) = state.contentToScreen(Px(contentCenterX), Px(pageCenterY), Px(px), Px(py))
            // origin=0 forward (production, 무인자) — pivot-naive collapse.
            val (zeroX, zeroY) = state.contentToScreen(Px(contentCenterX), Px(pageCenterY))

            // 자기완결 P1 위반 단언 — origin=0 forward 는 content 중심을 화면 중앙 (Px, Py) 에
            //   매핑하지 못한다 (Test 1 의 center-pivot==Px 단언에 cross-test 의존하지 않고, 본 oracle
            //   안에서 직접 P1 위반을 봉인). zoom-out 구간 (scale < 1) 에서 pivot 항 Px·(1−scale) 이
            //   생략되어 화면 중앙에 고정되지 못한다.
            assertNotEquals(
                "origin=0 forward must violate P1 (screenX != Px) at scale=$scale",
                px, zeroX.value, 0.01f
            )
            assertNotEquals(
                "origin=0 forward must violate P1 (screenY != Py) at scale=$scale",
                py, zeroY.value, 0.01f
            )
            // origin=0 forward 는 center-pivot 과 달라야 한다 (동일하면 pivot 무시 회귀).
            assertNotEquals(
                "origin=0 forward must differ from center-pivot (collapse) at scale=$scale",
                centerX.value, zeroX.value, 0.01f
            )
            assertNotEquals(
                "origin=0 forward must differ from center-pivot (collapse) at scale=$scale",
                centerY.value, zeroY.value, 0.01f
            )
            // collapse 방향 정량 관측: zoom-out (scale < 1) 시 origin=0 forward 는 content 중심을
            // 화면 중앙 Px 보다 작은 (좌상단 0 쪽) 좌표로 매핑한다.
            assertTrue(
                "origin=0 forward must drift toward upper-left (screenX < Px) at scale=$scale",
                zeroX.value < centerX.value
            )
            assertTrue(
                "origin=0 forward must drift toward upper-left (screenY < Py) at scale=$scale",
                zeroY.value < centerY.value
            )
        }
    }

    @Test
    fun `origin-zero forward matches center-pivot at unit scale (collapse only under zoom)`() {
        // negative oracle 동치 가드 — scale=1.0 에서는 pivot 항 (1−scale)=0 이라 origin=0 forward 와
        // center-pivot forward 가 동치여야 한다 (collapse 는 zoom 시에만 발생, unit scale 무해).
        val viewportW = 2330f
        val viewportH = 1494f
        val contentW = 2314.96f
        val pageH = 3274.02f
        val px = viewportW / 2f
        val py = viewportH / 2f

        val fit = TransformState.IDENTITY.centered(
            viewportWidthPx = Px(viewportW),
            viewportHeightPx = Px(viewportH),
            fitWidthPx = Px(contentW),
            fitHeightPx = Px(pageH),
            scale = 1.0f
        )
        val contentCenterX = contentW / 2f
        val pageCenterY = pageH / 2f

        val (centerX, centerY) = fit.contentToScreen(Px(contentCenterX), Px(pageCenterY), Px(px), Px(py))
        val (zeroX, zeroY) = fit.contentToScreen(Px(contentCenterX), Px(pageCenterY))
        assertEquals("scale=1.0 → pivot 항 0 → 동치", centerX.value, zeroX.value, 0.001f)
        assertEquals("scale=1.0 → pivot 항 0 → 동치", centerY.value, zeroY.value, 0.001f)
    }

    // ========================================================================
    // visibleSize 단일 산출 Tests (C1 — 가시 영역 content 치수 SSoT)
    //
    // [TransformState.visibleSize] 가 `viewport / scale` 을 단일 산출함을 봉인하고,
    // [TransformState.graphicsLayerSpec] 의 여백(padded 치수 · content origin · 이동량)은 가시 치수가
    // 아니라 배율 무관 여백 `ceil(viewport / MIN_SCALE)` 임을 봉인한다.
    // 독립 리터럴 기대값으로 production 산식 재유도(replica) 없이 대조한다.
    // ========================================================================

    @Test
    fun `visibleSize is viewport divided by scale across scale grid (both axes)`() {
        // visibleSize 산식 = viewport / scale. 독립 리터럴 기대값으로 봉인.
        val viewportW = 2330f
        val viewportH = 1494f

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)) {
            val state = TransformState(scale = scale, offsetX = Px(-7.52f), offsetY = Px(890.01f))
            val (visibleW, visibleH) = state.visibleSize(Px(viewportW), Px(viewportH))

            assertEquals(
                "visibleW == viewportW / scale at scale=$scale",
                viewportW / scale, visibleW.value, 0.001f
            )
            assertEquals(
                "visibleH == viewportH / scale at scale=$scale",
                viewportH / scale, visibleH.value, 0.001f
            )
        }
    }

    @Test
    fun `visibleSize independent literal values at specific scales`() {
        // 독립 리터럴 (산식 재유도 아님) — scale=0.5 → 두 배, scale=2.0 → 절반.
        val viewportW = 2330f
        val viewportH = 1494f

        val (halfW, halfH) = TransformState(scale = 0.5f).visibleSize(Px(viewportW), Px(viewportH))
        assertEquals("scale=0.5 → visibleW 두 배", 4660f, halfW.value, 0.001f)
        assertEquals("scale=0.5 → visibleH 두 배", 2988f, halfH.value, 0.001f)

        val (doubleW, doubleH) = TransformState(scale = 2.0f).visibleSize(Px(viewportW), Px(viewportH))
        assertEquals("scale=2.0 → visibleW 절반", 1165f, doubleW.value, 0.001f)
        assertEquals("scale=2.0 → visibleH 절반", 747f, doubleH.value, 0.001f)

        val (identW, identH) = TransformState.IDENTITY.visibleSize(Px(viewportW), Px(viewportH))
        assertEquals("scale=1.0 → visibleW = viewportW", 2330f, identW.value, 0.001f)
        assertEquals("scale=1.0 → visibleH = viewportH", 1494f, identH.value, 0.001f)
    }

    @Test
    fun `graphicsLayerSpec 여백은 배율과 무관하게 viewport 를 최소 배율로 나눈 값이다`() {
        // 여백 = ceil(viewport / MIN_SCALE) — viewport 2560 × 1600 이면 10,240 × 6,400 (수기 리터럴).
        //   padded = 문서 + 2 × 여백, content origin = 여백, 이동량 = (-offset - 여백) × scale.
        //   배율을 바꿔도 padded · content origin 은 같은 리터럴이다.
        val viewportW = 2560f
        val viewportH = 1600f
        val cumulativeW = 2314.96f
        val cumulativeH = 3274.02f

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)) {
            val state = TransformState(scale = scale, offsetX = Px(12.3f), offsetY = Px(-45.6f))
            val spec = state.graphicsLayerSpec(
                viewportWidthPx = Px(viewportW),
                viewportHeightPx = Px(viewportH),
                cumulativeContentWidthPx = Px(cumulativeW),
                cumulativeContentHeightPx = Px(cumulativeH),
                maxNodeExtentPx = Px(AMPLE_NODE_EXTENT_PX)
            )

            assertEquals("contentOriginX == 10240 at scale=$scale", 10_240f, spec.contentOriginX.value, 0.0001f)
            assertEquals("contentOriginY == 6400 at scale=$scale", 6_400f, spec.contentOriginY.value, 0.0001f)
            assertEquals("paddedWidth == 2314.96 + 20480 at scale=$scale", 22_794.96f, spec.paddedWidth.value, 0.01f)
            assertEquals("paddedHeight == 3274.02 + 12800 at scale=$scale", 16_074.02f, spec.paddedHeight.value, 0.01f)
            assertEquals(
                "translationX == (-12.3 - 10240) * scale at scale=$scale",
                -10_252.3f * scale, spec.translationX.value, 0.01f
            )
            assertEquals(
                "translationY == (45.6 - 6400) * scale at scale=$scale",
                -6_354.4f * scale, spec.translationY.value, 0.01f
            )
        }
    }

    @Test
    fun `graphicsLayerSpec 여백은 정수 px 로 올림한다`() {
        // 소수 viewport — 1000.3 / 0.25 = 4001.2 → 4002, 700.1 / 0.25 = 2800.4 → 2801 (수기 리터럴).
        val spec = TransformState(scale = 1.0f).graphicsLayerSpec(
            viewportWidthPx = Px(1000.3f),
            viewportHeightPx = Px(700.1f),
            cumulativeContentWidthPx = Px(100f),
            cumulativeContentHeightPx = Px(100f),
            maxNodeExtentPx = Px(AMPLE_NODE_EXTENT_PX)
        )
        assertEquals("contentOriginX == 4002", 4_002f, spec.contentOriginX.value, 0.0001f)
        assertEquals("contentOriginY == 2801", 2_801f, spec.contentOriginY.value, 0.0001f)
    }

    // ========================================================================
    // graphicsLayerSpec 동일변환 동치 Tests (AC1, P-EQ3 — layer 변환 == 점변환)
    //
    // [TransformState.graphicsLayerSpec] 가 산출하는 graphicsLayer 합성 (scale / translation /
    // transformOrigin) 이 점변환 [contentToScreen] (center-pivot, transformOrigin = Px/Py 공급) 과
    // 동일 forward 모델을 인코딩함을 봉인한다 (정변환 단일 권위 INV-B).
    //
    // graphicsLayer 합성 의미론: layer-local 점 L 은 화면 screen = T + S·L + p·(1 − S) 로 매핑된다
    //   (T = translation, S = scale, p = layer-local pivot px = originScreen — 변환 layer 를 담는 노드가
    //   viewport (0, 0) 에 놓인다). content 점 c 는 layer-local 에서 content origin(contentOriginX/Y)
    //   만큼 이동한 L = c + contentOrigin 에 위치한다. 본 oracle 은 graphicsLayerSpec 산출 필드로 이 합성 의미론을
    //   적용한 결과가 production [contentToScreen] (4-arg) 와 동치임을 단정한다 — production 점변환
    //   산식 재유도(replica) 없이 graphicsLayer 합성 의미론 ↔ production 점변환을 직접 대조한다.
    // ========================================================================

    @Test
    fun `P-EQ3 graphicsLayerSpec composition matches contentToScreen across scale (both axes)`() {
        // P-EQ3 — 변환 layer 합성 (translation/scale/pivot) 결과 좌표가
        // production contentToScreen (center-pivot, transformOrigin = Px/Py) 와 동치.
        val viewportW = 2330f
        val viewportH = 1494f
        val cumulativeW = 2314.96f
        val cumulativeH = 3274.02f
        val offsetX = -7.52f
        val offsetY = 890.01f
        val contentPoints = floatArrayOf(0f, 137.5f, 1000f, 2314.96f, 3274.02f)

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)) {
            val state = TransformState(scale = scale, offsetX = Px(offsetX), offsetY = Px(offsetY))
            val spec = state.graphicsLayerSpec(
                viewportWidthPx = Px(viewportW),
                viewportHeightPx = Px(viewportH),
                cumulativeContentWidthPx = Px(cumulativeW),
                cumulativeContentHeightPx = Px(cumulativeH),
                maxNodeExtentPx = Px(AMPLE_NODE_EXTENT_PX)
            )
            // 변환 layer pivot (layer-local px) — live EditorCanvas 는 명시 GraphicsLayer 의 pivotOffset 에
            //   originScreen 을 그대로 준다.
            val pivotX = spec.originScreenX
            val pivotY = spec.originScreenY

            for (c in contentPoints) {
                // content 점 c 의 layer-local 좌표 — content origin 은 노드 안 (contentOriginX, contentOriginY).
                val layerLocalX = c + spec.contentOriginX.value
                val layerLocalY = c + spec.contentOriginY.value
                // graphicsLayer 합성 의미론: screen = T + S·L + p·(1 − S).
                val composedX = spec.translationX + Px(spec.scale) * layerLocalX + pivotX * (1f - spec.scale)
                val composedY = spec.translationY + Px(spec.scale) * layerLocalY + pivotY * (1f - spec.scale)
                // production 점변환 (center-pivot, transformOrigin = Px/Py).
                val (pointX, pointY) =
                    state.contentToScreen(Px(c), Px(c), spec.originScreenX, spec.originScreenY)

                assertEquals(
                    "graphicsLayer composition X == contentToScreen at scale=$scale c=$c",
                    pointX.value, composedX.value, 0.01f
                )
                assertEquals(
                    "graphicsLayer composition Y == contentToScreen at scale=$scale c=$c",
                    pointY.value, composedY.value, 0.01f
                )
            }
        }
    }

    @Test
    fun `P-EQ3 graphicsLayerSpec scalar fields match center-pivot forward components`() {
        // P-EQ3 보강 — spec 개별 필드가 center-pivot forward 구성요소와 일치.
        // scale / translation / padded / contentOrigin / originScreen 을 독립 리터럴로 봉인한다.
        val viewportW = 2330f
        val viewportH = 1494f
        val cumulativeW = 2314.96f
        val cumulativeH = 3274.02f
        val offsetX = -7.52f
        val offsetY = 890.01f
        val scale = 0.42f

        val spec = TransformState(scale = scale, offsetX = Px(offsetX), offsetY = Px(offsetY))
            .graphicsLayerSpec(
                viewportWidthPx = Px(viewportW),
                viewportHeightPx = Px(viewportH),
                cumulativeContentWidthPx = Px(cumulativeW),
                cumulativeContentHeightPx = Px(cumulativeH),
                maxNodeExtentPx = Px(AMPLE_NODE_EXTENT_PX)
            )

        // 수기 리터럴 — 여백 2330 / 0.25 = 9320, 1494 / 0.25 = 5976.
        //   translationX = (7.52 - 9320) × 0.42 = -3911.2416, translationY = (-890.01 - 5976) × 0.42 = -2883.7242
        //   padded = 2314.96 + 18640 = 20954.96, 3274.02 + 11952 = 15226.02
        assertEquals("scale", scale, spec.scale, 0.0001f)
        assertEquals("translationX", -3911.2416f, spec.translationX.value, 0.01f)
        assertEquals("translationY", -2883.7242f, spec.translationY.value, 0.01f)
        assertEquals("paddedWidth", 20_954.96f, spec.paddedWidth.value, 0.01f)
        assertEquals("paddedHeight", 15_226.02f, spec.paddedHeight.value, 0.01f)
        assertEquals("contentOriginX", 9_320f, spec.contentOriginX.value, 0.0001f)
        assertEquals("contentOriginY", 5_976f, spec.contentOriginY.value, 0.0001f)
        assertEquals("originScreenX", 1165f, spec.originScreenX.value, 0.0001f)
        assertEquals("originScreenY", 747f, spec.originScreenY.value, 0.0001f)
    }

    // ========================================================================
    // Reset Tests
    // ========================================================================

    @Test
    fun `reset returns IDENTITY`() {
        // Given
        val state = TransformState(scale = 2.5f, offsetX = Px(500f), offsetY = Px(300f))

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
        val (screenX, screenY) = state.contentToScreen(Px(contentX), Px(contentY))

        // Then
        assertEquals(contentX, screenX.value, 0.001f)
        assertEquals(contentY, screenY.value, 0.001f)
    }

    @Test
    fun `contentToScreen with zoom 2x scales coordinates`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = Px(0f), offsetY = Px(0f))
        val contentX = 100f
        val contentY = 50f

        // When
        val (screenX, screenY) = state.contentToScreen(Px(contentX), Px(contentY))

        // Then - screen = (content - offset) * scale
        assertEquals(200f, screenX.value, 0.001f) // 100 * 2
        assertEquals(100f, screenY.value, 0.001f) // 50 * 2
    }

    @Test
    fun `contentToScreen with offset shifts coordinates`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = Px(50f), offsetY = Px(25f))
        val contentX = 100f
        val contentY = 100f

        // When
        val (screenX, screenY) = state.contentToScreen(Px(contentX), Px(contentY))

        // Then - screen = (content - offset) * scale
        assertEquals(50f, screenX.value, 0.001f)  // (100 - 50) * 1
        assertEquals(75f, screenY.value, 0.001f)  // (100 - 25) * 1
    }

    @Test
    fun `contentToScreen with zoom and offset combined`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = Px(50f), offsetY = Px(25f))
        val contentX = 100f
        val contentY = 100f

        // When
        val (screenX, screenY) = state.contentToScreen(Px(contentX), Px(contentY))

        // Then - screen = (content - offset) * scale
        assertEquals(100f, screenX.value, 0.001f) // (100 - 50) * 2
        assertEquals(150f, screenY.value, 0.001f) // (100 - 25) * 2
    }

    @Test
    fun `screenToContent with identity returns same coordinates`() {
        // Given
        val state = TransformState.IDENTITY
        val screenX = 100f
        val screenY = 200f

        // When
        val (contentX, contentY) = state.screenToContent(Px(screenX), Px(screenY))

        // Then
        assertEquals(screenX, contentX.value, 0.001f)
        assertEquals(screenY, contentY.value, 0.001f)
    }

    @Test
    fun `screenToContent with zoom 2x divides coordinates`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = Px(0f), offsetY = Px(0f))
        val screenX = 200f
        val screenY = 100f

        // When
        val (contentX, contentY) = state.screenToContent(Px(screenX), Px(screenY))

        // Then - content = screen / scale + offset
        assertEquals(100f, contentX.value, 0.001f) // 200 / 2
        assertEquals(50f, contentY.value, 0.001f)  // 100 / 2
    }

    @Test
    fun `screenToContent is inverse of contentToScreen`() {
        // Given
        val state = TransformState(scale = 1.5f, offsetX = Px(100f), offsetY = Px(75f))
        val originalContentX = 250f
        val originalContentY = 180f

        // When - round-trip conversion
        val (screenX, screenY) = state.contentToScreen(Px(originalContentX), Px(originalContentY))
        val (resultContentX, resultContentY) = state.screenToContent(screenX, screenY)

        // Then
        assertEquals(originalContentX, resultContentX.value, 0.01f)
        assertEquals(originalContentY, resultContentY.value, 0.01f)
    }

    // ========================================================================
    // bringRectIntoViewOffset 세로 성분 Tests — 리터럴 E1~E5
    // ========================================================================

    @Test
    fun `bringRectIntoViewOffset 세로 성분 returns null when band fully inside visible area (E5)`() {
        // Given — s=1, viewportH=1216, Py=608, offsetY=0 → visible [0, 1216], 밴드 [900, 920] 완전 포함
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0f
        )

        // Then
        assertNull(result)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 returns null when band top touches visible top exactly (boundary contact)`() {
        // Given — visible top == 0 (scale 1, offsetY 0), 밴드 top 이 정확히 접촉
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 0f, bandBottomPx = 500f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0f
        )

        // Then — 경계 등호는 "안" (1px 이라도 잘려야 "밖")
        assertNull(result)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 returns null when band bottom touches visible bottom exactly (boundary contact)`() {
        // Given — visible bottom == 1216 (scale 1, offsetY 0), 밴드 bottom 이 정확히 접촉
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 700f, bandBottomPx = 1216f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0f
        )

        // Then
        assertNull(result)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 aligns band top to visible top when evicted upward at scale 1 (E1)`() {
        // Given — s=1, viewportH=1216, Py=608, offsetY=1484 → visible [1484, 2700], 밴드 [900, 920] 위로 이탈
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(1484f))

        // When
        val result = state.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0f
        )

        // Then
        assertNotNull(result)
        assertEquals(900f, result!!, 0.01f)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 aligns band top to visible top when evicted upward at scale 2 (E4)`() {
        // Given — s=2, viewportH=1000, Py=500, offsetY=0 → visible [250, 750], 밴드 [100, 120] 위로 이탈
        val state = TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 100f, bandBottomPx = 120f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f,
            verticalPaddingFactor = 0f
        )

        // Then — clamp 밖 (minOffsetY = Py*(1-s)/s = -250) 이지만 순수 함수는 clamp 이전 raw 값을 반환한다
        assertNotNull(result)
        assertEquals(-150f, result!!, 0.01f)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 aligns band bottom to visible bottom when evicted downward at scale 2 (E2)`() {
        // Given — s=2, viewportH=1000, Py=500, offsetY=0 → visible [250, 750], 밴드 [800, 820] 아래로 이탈
        val state = TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 800f, bandBottomPx = 820f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f,
            verticalPaddingFactor = 0f
        )

        // Then
        assertNotNull(result)
        assertEquals(70f, result!!, 0.01f)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 aligns band bottom to visible bottom when evicted downward at scale 0_5 (E3)`() {
        // Given — s=0.5, viewportH=1000, Py=500, offsetY=0 → visible [-500, 1500], 밴드 [1600, 1620] 아래로 이탈
        val state = TransformState(scale = 0.5f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 1600f, bandBottomPx = 1620f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f,
            verticalPaddingFactor = 0f
        )

        // Then
        assertNotNull(result)
        assertEquals(120f, result!!, 0.01f)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 prefers top alignment when band exceeds visible height on both edges (viewportH 1000, Py 500, scale 4)`() {
        // Given — s=4, viewportH=1000, Py=500, offsetY=0 → visibleH=250, visible [375, 625]
        //   밴드 [350, 650] (높이 300 > 가시 높이 250) 은 위·아래 모두 이탈 — top 정렬 우선
        val state = TransformState(scale = 4f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 350f, bandBottomPx = 650f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f,
            verticalPaddingFactor = 0f
        )

        // Then — bandTop + Py*(1-scale)/scale = 350 + 500*(-3)/4 = -25 (top 정렬, bottom 정렬은 무시)
        assertNotNull(result)
        assertEquals(-25f, result!!, 0.01f)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 result is independent of starting offsetY (top eviction, scale 1)`() {
        // Given — 같은 밴드 [900, 920], 서로 다른 출발 offsetY(둘 다 위로 이탈) → 동일 결과
        val nearState = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(1484f))
        val farState = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(3000f))

        // When
        val nearResult = nearState.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0f
        )
        val farResult = farState.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0f
        )

        // Then — 둘 다 위로 이탈이며 출발 offsetY 와 무관하게 동일한 정렬 offsetY(= 900) 를 낸다
        assertNotNull(nearResult)
        assertNotNull(farResult)
        assertEquals(nearResult!!, farResult!!, 0.01f)
        assertEquals(900f, nearResult, 0.01f)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 with transformOriginY zero (pivot-naive) makes visibleTop equal offsetY directly`() {
        // Given — transformOriginY=0f ⇒ pivot 항 (1-scale) 소거, visibleTop == offsetY (center-pivot 미적용)
        //   scale=2, offsetY=300 → visibleTop=300, band [100,120] 이 위로 이탈
        val state = TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(300f))

        // When
        val result = state.bandY(
            bandTopPx = 100f, bandBottomPx = 120f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 0f, transformOriginY = 0f,
            verticalPaddingFactor = 0f
        )

        // Then — pivot-naive 이므로 result = offsetY + (bandTop - visibleTop) = 300 + (100-300) = bandTopPx 그대로
        assertNotNull(result)
        assertEquals(100f, result!!, 0.01f)
    }

    @Test
    fun `bringRectIntoViewOffset 세로 성분 result is unaffected by viewportWidthPx (E1 조합 재사용, 가로 폭 2배)`() {
        // Given — 동일 밴드·동일 세로 인자(E1)에서 viewportWidthPx 만 2000 → 4000 으로 바꾼다
        //   visibleSize(width, height).second = height/scale 이라 가로 폭은 세로 결과에 관여하지 않는다
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(1484f))

        // When
        val resultNarrow = state.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0f
        )
        val resultWide = state.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 4000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0f
        )

        // Then
        assertNotNull(resultNarrow)
        assertNotNull(resultWide)
        assertEquals(resultNarrow!!, resultWide!!, 0.01f)
        assertEquals(900f, resultNarrow, 0.01f)
    }

    // ========================================================================
    // bringRectIntoViewOffset 세로 성분 여백 밴드 Tests — 리터럴 P1~P12
    // ========================================================================

    @Test
    fun `P1 FOLLOW_EDGE_INSET_FACTOR default argument consumes the SSoT constant (E1)`() {
        // Given — 전제: 상수 봉인
        assertEquals(0.04f, TransformState.FOLLOW_EDGE_INSET_FACTOR, 0.0001f)

        // Given — E1: s=1, viewportH=1216, Py=608, offsetY=1484, 밴드 [900, 920]
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(1484f))

        // When — 기본 인자 생략 호출 vs verticalPaddingFactor = 0.04f 명시 호출
        val defaultArgResult = state.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f
        )
        val explicitResult = state.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f,
            verticalPaddingFactor = 0.04f
        )

        // Then — 기본 인자가 상수를 실제로 소비한다
        assertNotNull(defaultArgResult)
        assertNotNull(explicitResult)
        assertEquals(851.36f, defaultArgResult!!, 0.01f)
        assertEquals(defaultArgResult, explicitResult!!, 0.01f)
    }

    @Test
    fun `P2 bottom margin predicate evicts band that raw edge would call fully visible (D9=A)`() {
        // Given — s=1, viewportH=1216, Py=608, offsetY=0 → visible [0, 1216], 여백 밴드 [48.64, 1167.36]
        //   밴드 [1160, 1180] 은 raw visible(1216) 안이지만 여백 밴드 밖(D9=A) — 현행(무여백)은 null 을 반환한다
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 1160f, bandBottomPx = 1180f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f
        )

        // Then
        assertNotNull(result)
        assertEquals(12.64f, result!!, 0.01f)
    }

    @Test
    fun `P3 top margin predicate evicts band that raw edge would call fully visible`() {
        // Given — P2 와 같은 fixture, 밴드 [48, 68] (여백 밴드 top 48.64 밖, raw visible top 0 안)
        //   f=0.05 당시 fixture [60, 80] 은 f=0.04 여백 top(48.64) 아래로 들어가 판별력을 잃는다
        //   (60 < 48.64 가 거짓이 되어 null 반환) — 여백 top 바로 안쪽 [48, 68] 으로 재배치했다
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 48f, bandBottomPx = 68f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f
        )

        // Then
        assertNotNull(result)
        assertEquals(-0.64f, result!!, 0.01f)
    }

    @Test
    fun `P4 band inside margin band still returns null (E5, default argument)`() {
        // Given — E5: s=1, viewportH=1216, Py=608, offsetY=0, 밴드 [900, 920] — 여백 밴드 [48.64, 1167.36] 안
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f
        )

        // Then
        assertNull(result)
    }

    @Test
    fun `P5 up eviction at scale 1 aligns to margin band top, not raw edge (E1)`() {
        // Given — E1: s=1, viewportH=1216, Py=608, offsetY=1484, 밴드 [900, 920] 위로 이탈
        //   raw edge(현행) 는 900 을 반환하지만 여백 밴드 정렬은 851.36
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(1484f))

        // When
        val result = state.bandY(
            bandTopPx = 900f, bandBottomPx = 920f,
            viewportWidthPx = 2000f, viewportHeightPx = 1216f,
            transformOriginX = 1000f, transformOriginY = 608f
        )

        // Then
        assertNotNull(result)
        assertEquals(851.36f, result!!, 0.01f)
    }

    @Test
    fun `P6 up eviction at scale 2 uses content-px padding (p = f times viewportH over scale, E4)`() {
        // Given — E4: s=2, viewportH=1000, Py=500, offsetY=0 → visibleH 500, p = 0.04*500 = 20 (content px)
        //   밴드 [100, 120] 위로 이탈 — p 를 f*viewportH(스크린 px, 40)로 오해석하면 -190 이 된다
        val state = TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 100f, bandBottomPx = 120f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f
        )

        // Then
        assertNotNull(result)
        assertEquals(-170f, result!!, 0.01f)
    }

    @Test
    fun `P7 down eviction at scale 2 uses content-px padding (E2)`() {
        // Given — E2: s=2, viewportH=1000, Py=500, offsetY=0 → visibleH 500, p = 20 (content px)
        //   밴드 [800, 820] 아래로 이탈
        val state = TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 800f, bandBottomPx = 820f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f
        )

        // Then
        assertNotNull(result)
        assertEquals(90f, result!!, 0.01f)
    }

    @Test
    fun `P8 down eviction at scale 0_5 uses content-px padding (E3)`() {
        // Given — E3: s=0.5, viewportH=1000, Py=500, offsetY=0 → visibleH 2000, p = 0.04*2000 = 80 (content px)
        //   밴드 [1600, 1620] 아래로 이탈 — p 를 f*viewportH(스크린 px, 40)로 오해석하면 160 이 된다
        val state = TransformState(scale = 0.5f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 1600f, bandBottomPx = 1620f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f
        )

        // Then
        assertNotNull(result)
        assertEquals(200f, result!!, 0.01f)
    }

    @Test
    fun `P9 top alignment preferred when band exceeds margin band height on both edges (scale 4)`() {
        // Given — s=4, viewportH=1000, Py=500, offsetY=0 → visible [375, 625], p = 0.04*250 = 10
        //   여백 밴드 [385, 615], 밴드 [350, 650] 은 위·아래 모두 이탈 — top 정렬 우선
        val state = TransformState(scale = 4f, offsetX = Px(0f), offsetY = Px(0f))

        // When
        val result = state.bandY(
            bandTopPx = 350f, bandBottomPx = 650f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f
        )

        // Then
        assertNotNull(result)
        assertEquals(-35f, result!!, 0.01f)
    }

    @Test
    fun `P10 pivot-naive margin band alignment (transformOriginY zero, scale 2)`() {
        // Given — transformOriginY=0f ⇒ pivot 항 소거, visibleTop == offsetY(300) 직접
        //   visibleH 500, p = 0.04*500 = 20 → 여백 밴드 [320, 720], 밴드 [100, 120] 위로 이탈
        val state = TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(300f))

        // When
        val result = state.bandY(
            bandTopPx = 100f, bandBottomPx = 120f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 0f, transformOriginY = 0f
        )

        // Then
        assertNotNull(result)
        assertEquals(80f, result!!, 0.01f)
    }

    @Test
    fun `P11 idempotent — re-aligned band exactly touches margin band boundary (null, strict inequality, E3 offsetY 200)`() {
        // Given — P8 결과(200)를 offsetY 로 재투입 → visibleTop -300, visibleH 2000, p 80
        //   여백 밴드 [-220, 1620], 밴드 [1600, 1620] 은 경계 등호 접촉 — strict 부등호 규약상 "안"
        val state = TransformState(scale = 0.5f, offsetX = Px(0f), offsetY = Px(200f))

        // When
        val result = state.bandY(
            bandTopPx = 1600f, bandBottomPx = 1620f,
            viewportWidthPx = 2000f, viewportHeightPx = 1000f,
            transformOriginX = 1000f, transformOriginY = 500f
        )

        // Then
        assertNull(result)
    }

    @Test
    fun `P12 verticalPaddingFactor outside 0 inclusive to 0_5 exclusive throws`() {
        // Given — E5 fixture 재사용, factor 만 범위 밖으로
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        // When & Then
        assertThrows(IllegalArgumentException::class.java) {
            state.bandY(
                bandTopPx = 900f, bandBottomPx = 920f,
                viewportWidthPx = 2000f, viewportHeightPx = 1216f,
                transformOriginX = 1000f, transformOriginY = 608f,
                verticalPaddingFactor = 0.5f
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            state.bandY(
                bandTopPx = 900f, bandBottomPx = 920f,
                viewportWidthPx = 2000f, viewportHeightPx = 1216f,
                transformOriginX = 1000f, transformOriginY = 608f,
                verticalPaddingFactor = -0.01f
            )
        }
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
        val original = TransformState(scale = 1.5f, offsetX = Px(100f), offsetY = Px(50f))

        // When
        val copied = original.copy(scale = 2.0f)

        // Then
        assertEquals(2.0f, copied.scale, 0.001f)
        assertEquals(100f, copied.offsetX.value, 0.001f)
        assertEquals(50f, copied.offsetY.value, 0.001f)
        assertNotSame(original, copied)
    }

    @Test
    fun `equals returns true for same values`() {
        // Given
        val state1 = TransformState(scale = 1.5f, offsetX = Px(100f), offsetY = Px(50f))
        val state2 = TransformState(scale = 1.5f, offsetX = Px(100f), offsetY = Px(50f))

        // Then
        assertEquals(state1, state2)
    }

    @Test
    fun `hashCode is consistent for equal objects`() {
        // Given
        val state1 = TransformState(scale = 1.5f, offsetX = Px(100f), offsetY = Px(50f))
        val state2 = TransformState(scale = 1.5f, offsetX = Px(100f), offsetY = Px(50f))

        // Then
        assertEquals(state1.hashCode(), state2.hashCode())
    }

    /**
     * 세로 정렬 단언용 — [TransformState.bringRectIntoViewOffset] 의 세로 성분. 가로 구간은 offsetX 한
     * 점(두 축은 독립 산출이라 세로 결과에 영향이 없다).
     */
    private fun TransformState.bandY(
        bandTopPx: Float,
        bandBottomPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        transformOriginX: Float,
        transformOriginY: Float,
        verticalPaddingFactor: Float = TransformState.FOLLOW_EDGE_INSET_FACTOR
    ): Float? = bringRectIntoViewOffset(
        rectLeftPx = offsetX,
        rectTopPx = Px(bandTopPx),
        rectRightPx = offsetX,
        rectBottomPx = Px(bandBottomPx),
        viewportWidthPx = Px(viewportWidthPx),
        viewportHeightPx = Px(viewportHeightPx),
        transformOriginX = Px(transformOriginX),
        transformOriginY = Px(transformOriginY),
        paddingFactor = verticalPaddingFactor
    ).let { if (it.movesY) it.offsetY.value else null }

    private companion object {
        /** 이 테스트의 노드 치수보다 넉넉한 상한 — 상한에 걸리는 경우는 [TransformStateNodeExtentClampTest] 가 본다. */
        const val AMPLE_NODE_EXTENT_PX = 1_000_000f
    }
}
