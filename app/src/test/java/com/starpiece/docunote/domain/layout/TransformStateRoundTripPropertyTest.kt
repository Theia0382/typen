package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BaseTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `TransformState` 정변환 ↔ 역변환 round-trip 가역성 property.
 *
 * 정변환(content → screen) 단일 권위인 [TransformState.contentToScreen](4-arg, center-pivot)
 * 과 그 역인 [TransformState.screenToContent](4-arg)이 **양방향 항등**을 이룸을 봉인한다:
 * ```
 * content → screen → content == content
 * screen  → content → screen  == screen
 * ```
 *
 * ## 검증 모델 (center-pivot)
 * forward `screen = (content − offset)·scale + P·(1 − scale)`,
 * inverse `content = (screen − P·(1 − scale))/scale + offset`,
 * 공유 pivot `P = (Px, Py)` (= viewport 중앙 screen-px). forward/inverse 가 동일 pivot 을
 * 공유하므로 viewport size 가 변환식에 등장하되 round-trip 항등이 유지된다.
 *
 * ## replica 금지
 * forward 산식을 테스트에서 재유도(hand replica)하지 않는다. production 함수
 * [TransformState.contentToScreen]·[TransformState.screenToContent] 를 직접 호출한
 * **production-composition** 으로만 항등을 검증한다(forward replica == inverse 의 역이
 * 되는 false-green 차단). 기대값은 입력 좌표 자체(독립 리터럴 anchor)다.
 *
 * ## tolerance
 * Float round-trip 누적 오차는 저배율(scale < 1)에서 inverse 의 `/scale` 로 확대되므로
 * tolerance 를 scale 에 의존시킨다(`baseTol / scale`).
 *
 * round-trip 4 케이스(IDENTITY / zoom / pan / zoom+pan)는 `TransformState` 4-arg 를 직접
 * 호출하며(thin wrapper 경유 없음), center-pivot pivot 공급 그리드(viewport w/2·h/2 다양 +
 * scale {0.25..4.0} × 임의 offset × strict-interior content)로 망라한다.
 */
class TransformStateRoundTripPropertyTest : BaseTest() {

    // ========================================================================
    // 이관된 round-trip 4 케이스 (origin=0 동치 경로 — pivot (0,0) 4-arg 직접 호출).
    // PositionCalculatorTransformTest 의 IDENTITY / zoom / pan / zoom+pan 을
    // PositionCalculatorImpl thin wrapper 가 아닌 TransformState 4-arg 직접 호출로 재작성.
    // ========================================================================

    @Test
    fun `round-trips screen with IDENTITY (4-arg direct)`() {
        assertScreenRoundTrip(
            state = TransformState.IDENTITY,
            screenX = 500f, screenY = 300f,
            pivotX = 0f, pivotY = 0f
        )
    }

    @Test
    fun `round-trips screen with zoom (4-arg direct)`() {
        assertScreenRoundTrip(
            state = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f),
            screenX = 500f, screenY = 300f,
            pivotX = 0f, pivotY = 0f
        )
    }

    @Test
    fun `round-trips screen with pan (4-arg direct)`() {
        assertScreenRoundTrip(
            state = TransformState(scale = 1.0f, offsetX = 100f, offsetY = 200f),
            screenX = 500f, screenY = 300f,
            pivotX = 0f, pivotY = 0f
        )
    }

    @Test
    fun `round-trips screen with zoom and pan (4-arg direct)`() {
        assertScreenRoundTrip(
            state = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 50f),
            screenX = 500f, screenY = 300f,
            pivotX = 0f, pivotY = 0f
        )
    }

    // ========================================================================
    // center-pivot pivot 공급 그리드 — viewport w/2·h/2 다양 + scale {0.25..4.0}
    // × 임의 offset × strict-interior content. 양방향 항등.
    //
    // viewport 중앙 pivot 모델이라 strict-interior 정의역 제약은 inverse 의 page-bound
    // clamp 가 없는 순수 점변환에서는 불필요하나, 의미 있는 가시 영역을 검증하기 위해 content
    // anchor 를 viewport 내부 영역(0 < c < paddedContent) 으로 한정한다.
    // ========================================================================

    @Test
    fun `round-trips content across pivot-supply grid (both directions)`() {
        // viewport w/2·h/2 다양 — 각 (viewportW, viewportH) → (Px, Py) = (w/2, h/2).
        val viewports = arrayOf(
            floatArrayOf(2330f, 1494f), // 실기기 fit-whole — Px=1165, Py=747
            floatArrayOf(2560f, 1600f), // 320 DPI 태블릿
            floatArrayOf(2000f, 1500f)
        )
        // scale {0.25..4.0} 그리드.
        val scales = floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)
        // 임의 offset 그리드.
        val offsets = arrayOf(
            floatArrayOf(0f, 0f),
            floatArrayOf(-7.52f, 890.01f),     // 실기기 fit-whole offset
            floatArrayOf(120f, -45f),
            floatArrayOf(500f, 300f)
        )

        for (vp in viewports) {
            val viewportW = vp[0]
            val viewportH = vp[1]
            val px = viewportW / 2f
            val py = viewportH / 2f
            for (scale in scales) {
                for (off in offsets) {
                    val state = TransformState(scale = scale, offsetX = off[0], offsetY = off[1])
                    // strict-interior content anchor — viewport 가시 영역 내부 (0 < c < content).
                    // content anchor 를 offset + 가시 영역 분수 위치로 잡아 항상 화면 안에 든다.
                    val visibleW = viewportW / scale
                    val visibleH = viewportH / scale
                    val anchorFractions = floatArrayOf(0.13f, 0.5f, 0.87f)
                    for (fx in anchorFractions) {
                        for (fy in anchorFractions) {
                            val contentX = off[0] + visibleW * fx
                            val contentY = off[1] + visibleH * fy

                            // content → screen → content == content (production 직접 호출).
                            val (screenX, screenY) =
                                state.contentToScreen(contentX, contentY, px, py)
                            val (recoveredX, recoveredY) =
                                state.screenToContent(screenX, screenY, px, py)

                            val tol = baseTolerance / scale
                            assertEquals(
                                "content→screen→content X identity " +
                                    "(vp=${viewportW}x$viewportH scale=$scale off=${off[0]},${off[1]} fx=$fx fy=$fy)",
                                contentX, recoveredX, tol
                            )
                            assertEquals(
                                "content→screen→content Y identity " +
                                    "(vp=${viewportW}x$viewportH scale=$scale off=${off[0]},${off[1]} fx=$fx fy=$fy)",
                                contentY, recoveredY, tol
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `round-trips screen across pivot-supply grid (both directions)`() {
        // 역방향 항등 — screen → content → screen == screen. strict-interior screen anchor
        // (0 < s < viewport) 로 한정해 가시 화면 영역을 검증한다.
        val viewports = arrayOf(
            floatArrayOf(2330f, 1494f),
            floatArrayOf(2560f, 1600f),
            floatArrayOf(2000f, 1500f)
        )
        val scales = floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)
        val offsets = arrayOf(
            floatArrayOf(0f, 0f),
            floatArrayOf(-7.52f, 890.01f),
            floatArrayOf(120f, -45f),
            floatArrayOf(500f, 300f)
        )

        for (vp in viewports) {
            val viewportW = vp[0]
            val viewportH = vp[1]
            val px = viewportW / 2f
            val py = viewportH / 2f
            for (scale in scales) {
                for (off in offsets) {
                    val state = TransformState(scale = scale, offsetX = off[0], offsetY = off[1])
                    val screenFractions = floatArrayOf(0.13f, 0.5f, 0.87f)
                    for (fx in screenFractions) {
                        for (fy in screenFractions) {
                            // strict-interior screen anchor (0 < s < viewport).
                            val screenX = viewportW * fx
                            val screenY = viewportH * fy

                            // screen → content → screen == screen (production 직접 호출).
                            val (contentX, contentY) =
                                state.screenToContent(screenX, screenY, px, py)
                            val (recoveredX, recoveredY) =
                                state.contentToScreen(contentX, contentY, px, py)

                            // 역방향 forward 누적 오차 — content px 가 *scale 로 합성되므로
                            // tolerance 는 scale 무관 base 로 충분(content 측 /scale 확대 없음).
                            assertEquals(
                                "screen→content→screen X identity " +
                                    "(vp=${viewportW}x$viewportH scale=$scale off=${off[0]},${off[1]} fx=$fx fy=$fy)",
                                screenX, recoveredX, baseTolerance
                            )
                            assertEquals(
                                "screen→content→screen Y identity " +
                                    "(vp=${viewportW}x$viewportH scale=$scale off=${off[0]},${off[1]} fx=$fx fy=$fy)",
                                screenY, recoveredY, baseTolerance
                            )
                        }
                    }
                }
            }
        }
    }

    // ========================================================================
    // Helpers
    // ========================================================================

    /**
     * screen → content → screen 원 anchor 복원 단정(4-arg production 직접 호출).
     */
    private fun assertScreenRoundTrip(
        state: TransformState,
        screenX: Float,
        screenY: Float,
        pivotX: Float,
        pivotY: Float
    ) {
        val (contentX, contentY) = state.screenToContent(screenX, screenY, pivotX, pivotY)
        val (recoveredX, recoveredY) = state.contentToScreen(contentX, contentY, pivotX, pivotY)
        assertEquals(screenX, recoveredX, baseTolerance)
        assertEquals(screenY, recoveredY, baseTolerance)
    }

    companion object {
        /**
         * scale = 1 기준 Float round-trip 누적 오차 허용치(px). content 측 round-trip 은
         * 저배율에서 `/scale` 로 확대되므로 호출부에서 `baseTolerance / scale` 로 보정한다.
         */
        private const val baseTolerance = 0.01f
    }
}
