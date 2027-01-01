package com.starpiece.typen.core.rendering.image.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.Px
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ImageRendererImpl companion const SSoT 회귀 차단 테스트
 *
 * 테스트 범위:
 * - placeholder 시각 SSoT const 의 의도된 값 회귀 차단
 *   - PLACEHOLDER_FILL_COLOR_HEX = "#F0F0F0"
 *   - PLACEHOLDER_STROKE_COLOR_HEX = "#CCCCCC"
 *   - PLACEHOLDER_STROKE_WIDTH_PX = 2f
 * - hex 색상의 [android.graphics.Color.parseColor] 파싱 가능성
 *
 * 정책:
 * - 본 테스트는 hex 리터럴 / strokeWidth 값 변경 회귀를 즉시 감지.
 * - placeholder 색상 / 두께 변경 시 ImageRendererImpl.companion 1 곳만 수정 후
 *   본 테스트 값을 동기화. 외부 호출자 영향 0.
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
        assertThat(ImageRendererImpl.PLACEHOLDER_STROKE_WIDTH_PX).isEqualTo(Px(2f))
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
}
