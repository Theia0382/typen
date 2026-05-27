package com.starpiece.docunote.presentation.image.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ImageRendererImpl companion const SSoT 회귀 차단 테스트 (DOCUNOTE-146 Stage 10, D10 + B8 + B9)
 *
 * 테스트 범위:
 * - placeholder 시각 SSoT const 의 의도된 값 회귀 차단
 *   - PLACEHOLDER_FILL_COLOR_HEX = "#F0F0F0"
 *   - PLACEHOLDER_STROKE_COLOR_HEX = "#CCCCCC"
 *   - PLACEHOLDER_STROKE_WIDTH_PX = 2f
 * - hex 색상의 [android.graphics.Color.parseColor] 파싱 가능성
 * - BackgroundRenderer.SHADOW_COLOR_HEX 와의 의도적 우연 일치 추적
 *   (의미 분리 정책: 한쪽 변경 시 본 테스트 fail → review 트리거)
 *
 * 패턴 미러링: [com.starpiece.docunote.presentation.rendering.BackgroundRendererTest]
 * (UDQ-1 BackgroundRenderer companion 패턴 계승)
 *
 * 정책:
 * - 본 테스트는 hex 리터럴 / strokeWidth 값 변경 회귀를 즉시 감지.
 * - placeholder 색상 / 두께 변경 시 ImageRendererImpl.companion 1 곳만 수정 후
 *   본 테스트 값을 동기화. 외부 호출자 영향 0.
 *
 * 설계 보고서:
 * - 2차 Planning §3.2 (ImageRendererImpl companion 확장)
 * - 2차 Planning §6.3 (Stage 10)
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererCompanionTest : BaseTest() {

    // ─────────────────────────────────────────────────────────────────────────
    // companion const 값 회귀 차단
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `IRC-1 — PLACEHOLDER_FILL_COLOR_HEX 값 검증 (회귀 차단)`() {
        assertThat(ImageRendererImpl.PLACEHOLDER_FILL_COLOR_HEX).isEqualTo("#F0F0F0")
    }

    @Test
    fun `IRC-2 — PLACEHOLDER_STROKE_COLOR_HEX 값 검증`() {
        assertThat(ImageRendererImpl.PLACEHOLDER_STROKE_COLOR_HEX).isEqualTo("#CCCCCC")
    }

    @Test
    fun `IRC-3 — PLACEHOLDER_STROKE_WIDTH_PX 값 검증`() {
        assertThat(ImageRendererImpl.PLACEHOLDER_STROKE_WIDTH_PX).isEqualTo(2f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // hex 색상 파싱 가능성 (Color.parseColor 호환)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `IRC-4 — placeholder hex 색상은 Color parseColor 로 모두 파싱 가능`() {
        // SSoT hex 는 Android Color.parseColor 로 유효하게 파싱되어야 함
        // (ImageRendererImpl 본문이 parseColor 호출)
        val fillColor = android.graphics.Color.parseColor(ImageRendererImpl.PLACEHOLDER_FILL_COLOR_HEX)
        val strokeColor = android.graphics.Color.parseColor(ImageRendererImpl.PLACEHOLDER_STROKE_COLOR_HEX)

        // 회색 계열이므로 RGB 동일 채널 (회색조 검증)
        assertThat(android.graphics.Color.red(fillColor))
            .isEqualTo(android.graphics.Color.green(fillColor))
        assertThat(android.graphics.Color.green(fillColor))
            .isEqualTo(android.graphics.Color.blue(fillColor))

        assertThat(android.graphics.Color.red(strokeColor))
            .isEqualTo(android.graphics.Color.green(strokeColor))
        assertThat(android.graphics.Color.green(strokeColor))
            .isEqualTo(android.graphics.Color.blue(strokeColor))
    }

    // ─────────────────────────────────────────────────────────────────────────
    // BackgroundRenderer 와의 의도적 우연 일치 추적 (의미 분리)
    //
    // ImageRendererImpl.PLACEHOLDER_STROKE_COLOR_HEX 와 BackgroundRenderer.SHADOW_COLOR_HEX
    // 는 hex 값이 우연히 일치하지만 의미 분류가 다르다 (이미지 도메인 vs 페이지 도메인).
    // 본 sync 테스트는 우연 일치를 기록 + 향후 한쪽 변경 시 fail → 의미 분리 review 트리거.
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `IRC-Sync — PLACEHOLDER_STROKE_COLOR_HEX hex 리터럴 회귀 차단`() {
        // v2 정합: BackgroundRenderer.SHADOW_COLOR_HEX 폐기 (DOCUNOTE-178 Stage 4).
        // 의도적 우연 일치 추적 목적은 BackgroundRenderer const SSoT 일원화 결정으로
        // 자연 해소. 본 테스트는 ImageRendererImpl.PLACEHOLDER_STROKE_COLOR_HEX 자체의 hex
        // 리터럴 회귀만 감지한다 (#CCCCCC 회귀 차단).
        assertThat(ImageRendererImpl.PLACEHOLDER_STROKE_COLOR_HEX).isEqualTo("#CCCCCC")
    }
}
