package com.starpiece.docunote.presentation.compose.screens.layers

/**
 * 경계 막힘 하이라이트(네온)의 화면 규격 · 시간 상수 SSoT.
 *
 * 굵기 · 길이는 화면 dp 다 — 그리는 레이어가 표시 시점 배율로 역보정해 content px 로 그리므로 배율과 무관하게 같은 굵기로
 * 보인다. 색은 element 선택 chrome 색([com.starpiece.docunote.presentation.rendering.util.ElementChromeColors.CHROME_ARGB])이다.
 * 값은 실기기에서 조정하는 시작값이다.
 */
internal object BoundaryHighlightStyle {

    /**
     * 코어 선 굵기 (dp) — 페이지 변에서 용지 바깥쪽으로 긋는다. 선택 테두리
     * ([com.starpiece.docunote.presentation.compose.screens.model.ElementHandleMetrics.BOUNDS_BORDER_STROKE_WIDTH_DP])보다 굵어
     * 둘이 붙어 있어도 구분된다.
     */
    const val CORE_WIDTH_DP: Float = 3f

    /** 코어 선 알파 — 불투명. */
    const val CORE_ALPHA: Float = 1f

    /** 빛 띠 폭 (dp) — 코어 바깥에서 용지 바깥 방향으로 옅어지는 그라데이션의 길이. */
    const val GLOW_WIDTH_DP: Float = 16f

    /** 빛 띠가 코어에 붙은 자리의 알파 — 바깥 끝에서 0 까지 선형으로 줄어든다. */
    const val GLOW_PEAK_ALPHA: Float = 0.55f

    /** 퍼짐 길이 (dp) — 접촉 구간 양 끝에서 변을 따라 알파가 1 에서 0 으로 옅어지는 길이. */
    const val SPREAD_DP: Float = 48f

    /** 페이드 지속 (ms) — 막힌 변이 풀리거나 손을 떼면 이 시간 동안 선형으로 옅어져 사라진다. */
    const val FADE_MS: Long = 150L
}
