package com.starpiece.docunote.presentation.compose.preview

/**
 * 프리뷰 고정 스테이지가 사상하는 대상 가로 태블릿 프로파일 상수.
 *
 * 값은 `docs/design-preview/preview-contract.md` 의 "대상 프로파일" 표와 정확히 일치한다
 * (실기기 `wm size` / `wm density` 실측으로 확정된 값 — Contract 문서가 이 상수의 SSoT).
 *
 * Contract 표(마크다운)와 이 상수 사이에는 자동 대조 게이트가 없다 — 값을 변경할 때는
 * 반드시 Contract 표와 이 파일을 함께 갱신한다(수기 동기화 필수).
 */
object DesignPreviewProfile {

    /** 논리 가로 크기 (dp). */
    const val LOGICAL_WIDTH_DP: Double = 1691.0

    /** 논리 세로 크기 (dp). */
    const val LOGICAL_HEIGHT_DP: Double = 1056.0

    /** dp → px 스케일 (Contract C2, `s = 280dpi / 160dpi`). sp 도 폰트 스케일 1.0 전제로 동일 배율을 공유한다. */
    const val SCALE_PX_PER_DP: Double = 1.75

    /** 고정 프레임 물리 가로 (px) = 논리 가로 × 스케일. */
    val FRAME_WIDTH_PX: Double = LOGICAL_WIDTH_DP * SCALE_PX_PER_DP

    /** 고정 프레임 물리 세로 (px) = 논리 세로 × 스케일. */
    val FRAME_HEIGHT_PX: Double = LOGICAL_HEIGHT_DP * SCALE_PX_PER_DP

    /** dp 또는 sp 수치를 단일 배율 [SCALE_PX_PER_DP] 로 px 로 변환합니다(Contract C2). */
    fun scaleToPx(value: Double): Double = value * SCALE_PX_PER_DP
}
