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
 * 이 파일은 이동 원장 세 축을 보유한다 — **역할** 축([EXPECTED_FS1_MOVE_DP], 이 객체)·
 * **프레임 원점** 축([EXPECTED_FS1_FRAME_ORIGIN_MOVE_DP], 상태바 밴드 신설로 밀도별 균일
 * 병진)·**행 kind** 축([EXPECTED_FS1_KIND_MOVE_DP], 행·체인 단위 레이아웃 슬롯/구조 개편이
 * 만드는 이동). 세 축 밖의 행·체인 단위 이동량은 별도 원장을 두지 않는다 — 행 높이는
 * `max(minH, 텍스트 결합 + vPad)`, 체인은 그 행 높이의 좌→우 fold 이므로 역할 이동량에서
 * 기계적으로 파생되고, 파생 결과의 고정은 각 하류 pin 게이트(행 높이 계약·chainBottom
 * parity·밀도 집합 pin)가 담당한다.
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

/**
 * 프레임 원점 이동(D123=B) 원장 — 상태바 밴드 신설로 프레임 미러 스테이지(Library 카드 목록 ·
 * Library 빈 상태 · Editor 3패널 9변형)의 콘텐츠 원점이 구원점([DesignPreviewGeometryReference.APPBAR_HEIGHT_DP]
 * 하나, 전 밀도 공통 64.0)에서 신원점([DesignPreviewGeometryReference.appBarBandDp], 밀도별
 * 상태바 인셋만큼 추가 하강)으로 옮겨간 dp 값이다.
 *
 * 값 = `appBarBandDp(d) − APPBAR_HEIGHT_DP` = [DesignPreviewGeometryReference.STATUS_BAR_INSET_DP][d]
 * 그 자체다(구원점이 밀도 무관 상수 하나였으므로, 이동량은 신원점이 그 위에 추가로 얹는
 * 상태바 인셋과 정확히 같다). 이동원(源)이 밀도 하나이지 역할(typescale)이 아니므로 역할 축
 * ([EXPECTED_FS1_MOVE_DP])과는 별도 축이다 — [DesignPreviewFs1FrameOriginLedgerGateTest] 가
 * (가) 이 원장과 [DesignPreviewGeometryReference.appBarBandDp] 파생의 자기 정합과 (나) 커밋
 * 산출물의 `chrome-appbar` 인스턴스 top 인라인 리터럴이 이 원장이 예고한 신원점에 도달했음을
 * 대조한다 — 2급 emit-emit(생산 emit ↔ 검증 emit, 실기기 앵커가 아니다).
 */
internal val EXPECTED_FS1_FRAME_ORIGIN_MOVE_DP: Map<Int, Double> = mapOf(
    240 to 30.0,
    280 to 30.286,
    320 to 30.0,
    360 to 68.0 / 2.25,
    420 to 30.095
)

/**
 * 행·체인 단위(kind) 이동 원장 — 역할 축([EXPECTED_FS1_MOVE_DP])·프레임 원점 축
 * ([EXPECTED_FS1_FRAME_ORIGIN_MOVE_DP])과 달리, 이 축의 각 값은 typescale 역할 곡선
 * (`GEO.typescale[role]`)이나 상태바 인셋처럼 재유도 가능한 독립 산식 원천을 갖지 않는다 —
 * 행·체인 레이아웃 슬롯이 개편될 때만 폐쇄 목록으로 등재하는 구조 이동이다. 이 축의 확정
 * 대조 원천은 **커밋 산출물의 해당 kind 행 인라인 top 리터럴의 pre/post 차**뿐이다(pre 는 그
 * kind 의 슬롯/구조 개편 착수 직전 커밋 산출물, post 는 개편 반영 후 재생성 산출물 — 둘 다
 * 실 emit 리터럴이므로 2급 emit-emit, 역할 곡선 기반 축보다 한 단계 낮은 근거다). 원천이
 * 성립하지 않는 kind(예: 다른 kind 의 최장 체인에 얹혀 단독으로 pre/post 를 분리할 수 없는
 * 경우)는 이 원장에 등재하지 않고 해당 Stage Worklog 의 pre/post 기록으로 처분한다.
 *
 * - `"slider"` = 4.0 — slider 행의 레이아웃 슬롯이 `SLIDER_ROW_HEIGHT_DP`(44.0, 가시 높이
 *   클램프 하한) 에서 `ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP`(48.0) 로 커진 차다. 대조
 *   원천은 slider 다음 행(DRAW 기본/형광펜의 "스타일러스 펜만 사용" `switchRow`)의 커밋
 *   인라인 top 이 slider 슬롯 개편 착수 직전(936.75px, 280dpi) 대비 개편 후 정확히
 *   `4.0 × 1.75 = 7.0px` 상승(943.75px)했음을 [DesignPreviewFs1MoveLedgerGateTest] 가
 *   대조한다.
 * - `"textFieldGridRow"` = 25.376 — LAYOUT 사용자 정의 여백 그리드의 field 행이, 같은 그리드
 *   행의 `textFieldGridLabelRow`(label 행, 자연 라인박스 17.376dp) + 그 `gapAfterDp`(8.0)
 *   만큼 아래로 이동한 폭이다. label 행이 삽입되기 전 field 행의 top 은 정확히 지금 label
 *   행이 emit 하는 top 과 같았다 — 확정 원천은 그 pre/post 실 리터럴이다(240dpi 배율 1.5
 *   기준: 개편 전 field 행 top 656.98px → 개편 후 label 행 top 656.98px / field 행 top
 *   695.05px, 차 38.07px = 25.376dp × 1.5). 게이트가 실제로 대조하는 것은 **같은 커밋
 *   산출물 안의** label 행 top 과 field 행 top 의 차이며(그 확정 원천의 검증 형태), slider
 *   축처럼 서로 다른 두 커밋 산출물을 잇는 진성 pre/post 쌍은 아니다 — 두 축의 근거 형태가
 *   다르다.
 */
internal val EXPECTED_FS1_KIND_MOVE_DP: Map<String, Double> = mapOf(
    "slider" to 4.0,
    "textFieldGridRow" to 25.376
)
