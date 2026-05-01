package com.starpiece.docunote.presentation.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * TextRenderer companion const SSoT 회귀 차단 테스트 (DOCUNOTE-146 Stage 11, D14 + UDQ-5)
 *
 * 테스트 범위:
 * - IME 조합 underline 시각 SSoT const 의 의도된 값 회귀 차단
 *   - IME_COMPOSITION_UNDERLINE_WIDTH_PX = 2f
 *   - IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX = 5f
 * - LayoutConstants 와의 도메인 분리 (UDQ-5 사용자 결정) — 별도 const 보유 검증
 *
 * # 도입 배경
 *
 * Phase 7 Stage 11 (D14 + UDQ-5) 에서 [TextRenderer.renderComposingText] 의 IME 조합
 * underline 시각 magic literal (`strokeWidth = 2f`, `y + 5f`) 을 [TextRenderer.Companion]
 * SSoT 로 응집. UDQ-5 사용자 결정에 따라 LayoutConstants (typography 정책) 가 아닌
 * TextRenderer.companion (입력 표시 도메인) 에 위치.
 *
 * # 정책
 *
 * - 본 테스트는 IME 조합 underline 값 변경 회귀를 즉시 감지.
 * - IME 시각 cue 변경 시 [TextRenderer.Companion] 1 곳만 수정 후 본 테스트 값 동기화.
 *
 * 패턴 미러링: [com.starpiece.docunote.presentation.image.rendering.ImageRendererCompanionTest]
 * (DOCUNOTE-146 Stage 10 ImageRenderer companion 패턴 계승)
 *
 * 설계 보고서:
 * - 2차 Planning §3.6.3 (TextRenderer companion 확장 — UDQ-5 적용)
 * - 2차 Planning §6.4 (Stage 11)
 */
@RunWith(RobolectricTestRunner::class)
class TextRendererCompanionTest : BaseTest() {

    // ─────────────────────────────────────────────────────────────────────────
    // companion const 값 회귀 차단
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `TRC-1 — IME_COMPOSITION_UNDERLINE_WIDTH_PX 값 검증 (회귀 차단)`() {
        assertThat(TextRenderer.IME_COMPOSITION_UNDERLINE_WIDTH_PX).isEqualTo(2f)
    }

    @Test
    fun `TRC-2 — IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX 값 검증 (회귀 차단)`() {
        assertThat(TextRenderer.IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX).isEqualTo(5f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // const 타입 검증 (Float — Canvas drawLine API 호환)
    //
    // Canvas.drawLine 과 Paint.strokeWidth 는 모두 Float 시그니처이므로,
    // SSoT const 가 Float 타입이어야 호출처에서 추가 변환 없이 직접 사용 가능.
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `TRC-3 — IME underline const 는 모두 Float 타입 (Canvas API 호환)`() {
        // 컴파일 타임 타입 체크 — Float 변수에 직접 할당 가능
        val width: Float = TextRenderer.IME_COMPOSITION_UNDERLINE_WIDTH_PX
        val yOffset: Float = TextRenderer.IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX

        // 런타임 값 동등성 확인
        assertThat(width).isEqualTo(2f)
        assertThat(yOffset).isEqualTo(5f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 양수 값 검증 (의미적 회귀 차단)
    //
    // strokeWidth 와 y offset 은 모두 양수여야 함:
    // - strokeWidth: Paint stroke 두께 (음수 → 그려지지 않음)
    // - y offset: baseline 아래로 떨어지는 값 (양수 → baseline 아래)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `TRC-4 — IME underline strokeWidth 는 양수 (Paint stroke 가시성)`() {
        assertThat(TextRenderer.IME_COMPOSITION_UNDERLINE_WIDTH_PX).isGreaterThan(0f)
    }

    @Test
    fun `TRC-5 — IME underline y offset 은 양수 (baseline 아래 표시)`() {
        assertThat(TextRenderer.IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX).isGreaterThan(0f)
    }
}
