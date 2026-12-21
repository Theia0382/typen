package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import com.starpiece.docunote.presentation.rendering.util.ElementChromeColors

/**
 * 경계 막힘 하이라이트(네온)의 화면 규격 · 시간 · 색 상수 SSoT.
 *
 * 빛은 막힌 구간 선분까지의 거리 d 의 함수 `PEAK_ALPHA × (1 − FALLOFF_EASING(d / 반지름))` 이고 변 위에 따로 긋는 선은 없다. 반지름은
 * 화면 dp 다 — 그리는 레이어가 표시 시점 배율로 역보정해 content px 로 그리므로 배율과 무관하게 같은 폭으로 보인다. 색은 밝은
 * 테마면 element 선택 chrome 색([ElementChromeColors.CHROME_ARGB]), 어두운 테마면 [DARK_THEME_ARGB] 다([boundaryGlowArgb]).
 * 값은 실기기에서 조정하는 시작값이다.
 */
internal object BoundaryHighlightStyle {

    /** 빛 반지름 (dp) — 변에서 바깥 방향으로 빛이 0 이 되는 거리이자, 접촉 구간 양 끝에서 둥글게 퍼지는 길이. */
    const val GLOW_RADIUS_DP: Float = 24f

    /** 막힌 변 위(거리 0)의 빛 알파. */
    const val PEAK_ALPHA: Float = 0.8f

    /**
     * 빛 감쇠 곡선 — ease-out `cubic-bezier(0, 0, 0.58, 1)`. 변 바로 바깥에서 빠르게 옅어지고 반지름 끝에서 0 에 부드럽게 붙는다.
     */
    val FALLOFF_EASING: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

    /**
     * 어두운 테마의 빛 색(#A8C7FA) — 휘도가 높고 채도가 낮은 파랑이라 어두운 캔버스 배경 위에서 잘 보인다. 이웃 페이지를 마주한
     * 변의 빛 중 페이지 사이 간격을 넘어 이웃 페이지 흰 용지에 닿는 부분은 옅게 보인다(받아들인 귀결). element 선택 chrome 은 흰 용지 위에 그려지므로 이 색을 쓰지 않는다.
     */
    const val DARK_THEME_ARGB: Int = 0xFFA8C7FA.toInt()

    /** 페이드 지속 (ms) — 막힌 변이 풀리거나 손을 떼면 이 시간 동안 선형으로 옅어져 사라진다. */
    const val FADE_MS: Long = 150L
}

/**
 * 빛 색 — 편집 화면 배경의 상대 휘도가 0.5 미만(어두운 테마)이면 [BoundaryHighlightStyle.DARK_THEME_ARGB], 아니면 element 선택
 * chrome 색이다. 시스템 다크 모드 설정이 아니라 적용된 테마의 배경을 보므로, 테마를 지정해 감싼 화면에서도 빛 색이 그 화면 배경과
 * 어긋나지 않는다.
 *
 * @param backgroundLuminance 편집 화면 배경의 상대 휘도 (0..1).
 * @return 빛 색 (ARGB).
 */
internal fun boundaryGlowArgb(backgroundLuminance: Float): Int =
    if (backgroundLuminance < 0.5f) BoundaryHighlightStyle.DARK_THEME_ARGB else ElementChromeColors.CHROME_ARGB
