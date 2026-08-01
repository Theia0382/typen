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
 * 이 원장은 기준점(fs=1.0) 리터럴 이동의 **폐쇄 목록**이다 — 기준점 이동은 회귀가 아니라
 * 모델 정의의 귀결이지만, "무회귀"와 구별 가능하려면 이동분이 고정돼 있어야 한다.
 * [DesignPreviewFs1MoveLedgerGateTest] 가 (가) 이 원장과 모델 파생의 자기 정합과 (나) 커밋
 * 산출물 `GEO.typescale[role][fs=1.0]` 이 원장 이동량 밖으로 움직이지 않았음을 함께 판정한다.
 *
 * 원장의 축은 **역할** 하나다. 행·체인 단위 이동량은 별도 원장을 두지 않는다 — 행 높이는
 * `max(minH, 텍스트 결합 + vPad)`, 체인은 그 행 높이의 좌→우 fold 이므로 이 역할 이동량에서
 * 기계적으로 파생되고, 파생 결과의 고정은 각 하류 pin 게이트(행 높이 계약·chainBottom parity·
 * 밀도 집합 pin)가 담당한다.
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
