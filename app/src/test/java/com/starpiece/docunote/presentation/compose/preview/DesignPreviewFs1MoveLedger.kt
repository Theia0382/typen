package com.starpiece.docunote.presentation.compose.preview

/**
 * fs=1.0 커밋 리터럴이 구모델(line-height sp 를 [DesignPreviewProfile.spToPx] 로 직접 변환)에서
 * 신모델(자연 라인박스 — [DesignPreviewGeometryReference.naturalLineBoxDp])로 전환될 때
 * 역할별로 이동할 것으로 예상되는 dp 값의 원장(pin)이다.
 *
 * 값 = `naturalLineBoxDp(role, 1.0) − ROLE_LINE_HEIGHT_SP[role]`(fs=1.0 에서는 `spToPx(sp,
 * 1.0, ...) = sp` 이므로 이 차는 `LINE_BOX_RATIO x fontSizeSp − lineHeightSp` 와 같다) —
 * [DesignPreviewFs1MoveLedgerGateTest] 가 이 값을 실제 파생과 대조해 원장의 자기 정합을
 * 봉인한다.
 *
 * 이 원장은 기준점(fs=1.0) 재유도의 **사전 확정**이다 — 기준점 리터럴 이동은 회귀가 아니라
 * 의도된 모델 전환이지만, "무회귀"와 구별 가능하려면 이동분이 사전에 고정돼 있어야 한다.
 * GEO/CSS 를 신모델로 재생성하는 후속 전환 이후, 실제 산출물 diff 가 이 원장과 정확히
 * 일치하는지(원장 밖 이동 0건)를 대조해 무회귀를 판정한다.
 */
internal val EXPECTED_FS1_MOVE_DP: Map<String, Double> = mapOf(
    "headline-small" to 2.752,
    "body-large" to -0.832,
    "body-medium" to 0.272,
    "title-small" to 0.272,
    "label-large" to 0.272,
    "body-small" to 1.376,
    "label-medium" to 1.376,
    "label-small" to -0.072
)
