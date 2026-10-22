package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 경계 막힘 하이라이트의 시작 수치와 색 판정 — [BoundaryHighlightStyle] · [boundaryGlowArgb].
 *
 * 휘도는 WCAG 상대 휘도다 — 밝은 테마 배경 `#FAFAFA` 0.956, 어두운 테마 배경 `#121212` 0.006(코드와 무관한 산출). 곡선 값
 * 0.3154 는 `cubic-bezier(0, 0, 0.58, 1)` 의 `1 − E(0.5)` 를 베지어 x 역산 이분법으로 미리 구한 수기 리터럴이다.
 */
class BoundaryHighlightStyleTest {

    @Test
    fun `시작 수치 - 반지름 24 dp · 정점 알파 0점8 · 페이드 150 ms · 어두운 테마 #A8C7FA`() {
        assertThat(BoundaryHighlightStyle.GLOW_RADIUS_DP).isEqualTo(24f)
        assertThat(BoundaryHighlightStyle.PEAK_ALPHA).isEqualTo(0.8f)
        assertThat(BoundaryHighlightStyle.FADE_MS).isEqualTo(150L)
        assertThat(BoundaryHighlightStyle.DARK_THEME_ARGB).isEqualTo(0xFFA8C7FA.toInt())
    }

    @Test
    fun `감쇠 곡선은 ease-out cubic-bezier 0 0 0점58 1 이다`() {
        assertThat(edgeGlowFalloff(0.5f, BoundaryHighlightStyle.FALLOFF_EASING)).isWithin(1e-3f).of(0.3154f)
    }

    @Test
    fun `색 - 밝은 테마 배경이면 파랑, 어두운 테마 배경이면 밝은 파랑`() {
        assertThat(boundaryGlowArgb(0.956f)).isEqualTo(0xFF0000FF.toInt())
        assertThat(boundaryGlowArgb(0.006f)).isEqualTo(0xFFA8C7FA.toInt())
    }

    @Test
    fun `색 - 휘도 0점5 문턱 양쪽`() {
        assertThat(boundaryGlowArgb(0.49f)).isEqualTo(0xFFA8C7FA.toInt())
        assertThat(boundaryGlowArgb(0.51f)).isEqualTo(0xFF0000FF.toInt())
    }
}
