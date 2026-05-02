package com.starpiece.docunote.domain.layout

/**
 * 레이아웃 모듈 공통 상수 SSoT
 *
 * LayoutEngineImpl 과 PositionCalculator 에서 사용하는 typography / 페이지 레이아웃 상수의
 * 단일 진실 공급원 (Single Source of Truth) 입니다.
 *
 * # 도입 배경
 *
 * 하드코딩된 magic number (`30f`, `14f`, `0.8` 등) 가 LayoutEngineImpl / PositionCalculator
 * 에 분산되어 있던 문제를 SSoT 로 통합하여 DRY 원칙을 충족합니다. 본 객체는 SSoT KDoc
 * 모범 패턴 (DOCUNOTE-146 D7) 의 reference 구현이기도 합니다.
 *
 * # SSoT KDoc 모범 패턴 (D7)
 *
 * 본 객체의 각 const 는 다음 정보를 KDoc 으로 명시합니다:
 *
 * 1. **상수 의미** (1-2 문단)
 * 2. **사용 위치** (파일:라인 또는 함수명)
 * 3. **연관 값** (관련 const / 리소스)
 * 4. **단위** (px / pt / EMU / dimensionless 등)
 * 5. **정책** (하드코딩 금지 / 단일 변경점 / 변경 시 영향)
 *
 * # 정책 (단일 변경점)
 *
 * - **하드코딩 금지**: `30f`, `14f`, `0.8` 등 직접 사용 금지. 본 객체의 const 참조.
 * - **단일 변경점**: typography / 레이아웃 정책 변경 시 본 객체 1 곳만 수정.
 * - **변경 시 영향**: 모든 Paragraph 레이아웃 + baseline + 첫 Paragraph offset 시각 영향.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngineImpl
 * @see com.starpiece.docunote.domain.layout.PositionCalculator
 */
object LayoutConstants {

    /**
     * 첫 Paragraph 추가 오프셋 (포인트 단위)
     *
     * 헤더 영역(ToolbarPanel) 아래 충분한 공간을 확보하기 위한 값입니다.
     * 이 오프셋은 문서의 첫 번째 Paragraph가 헤더에 가려지지 않도록 합니다.
     *
     * **사용 위치**:
     * - LayoutEngineImpl.kt line 117
     * - PositionCalculator.kt line 275, 523, 532
     *
     * **연관 값**:
     * - MainEditorView.HEADER_HEIGHT_PX (96px @ 1.0 density)
     * - dimens.xml: header_height (96dp)
     *
     * **하드코딩 금지**: `30f` 직접 사용 금지. 본 const 를 통해서만 참조.
     *
     * **단일 변경점**: 헤더 정책 변경 시 본 const 1 곳만 수정.
     *
     * **변경 시 영향**: 모든 첫 Paragraph 의 Y 좌표 변동 → 페이지 시각 변화.
     *
     * **단위**: Points (pt)
     */
    const val FIRST_PARAGRAPH_OFFSET_PT = 30f

    /**
     * 빈 Paragraph의 기본 줄 높이 (포인트 단위)
     *
     * 텍스트가 없는 빈 Paragraph의 높이를 계산할 때 사용합니다.
     * 기본 폰트 크기와 동일한 값으로 설정되어 자연스러운 줄 간격을 제공합니다.
     *
     * **사용 위치**:
     * - LayoutEngineImpl.kt line 214
     * - PositionCalculator.kt line 339
     *
     * **연관 값**: [DEFAULT_FONT_SIZE_PT] (동일 값 14.0f, 자연 줄 간격)
     *
     * **하드코딩 금지**: `14f` / `14.0f` 직접 사용 금지. 본 const 를 통해서만 참조.
     *
     * **단일 변경점**: 빈 Paragraph 높이 정책 변경 시 본 const 1 곳만 수정.
     *
     * **변경 시 영향**: 모든 빈 Paragraph 의 Y 위치 / 페이지 분리 시각 변화.
     *
     * **단위**: Points (pt)
     */
    const val DEFAULT_LINE_HEIGHT_PT = 14.0f

    /**
     * 기본 폰트 크기 (포인트 단위)
     *
     * 사용자가 폰트 크기를 지정하지 않았을 때 사용하는 기본값입니다.
     * MS Word의 기본 폰트 크기(11pt)보다 약간 크게 설정하여 태블릿에서의 가독성을 향상시킵니다.
     *
     * **사용 위치**:
     * - LayoutEngineImpl.kt line 224
     * - PositionCalculator.kt line 349
     *
     * **관련 리소스**:
     * - arrays.xml: font_sizes 배열의 "Normal" 크기
     *
     * **연관 값**: [DEFAULT_LINE_HEIGHT_PT] (동일 값 14.0f, 자연 줄 간격 보장)
     *
     * **하드코딩 금지**: `14f` / `14.0f` 직접 사용 금지. 본 const 를 통해서만 참조.
     *
     * **단일 변경점**: 기본 폰트 크기 정책 변경 시 본 const 1 곳만 수정.
     *
     * **변경 시 영향**: 폰트 미지정 Run 의 모든 텍스트 크기 변화.
     *
     * **단위**: Points (pt)
     */
    const val DEFAULT_FONT_SIZE_PT = 14.0f

    /**
     * 텍스트 라인 baseline 위치 비율 (라인 높이 대비)
     *
     * Paragraph 라인 높이의 80% 위치에 baseline 을 배치합니다. typography 의 cap-height /
     * x-height / descender 비율을 단순화한 근사값으로, 대부분의 라틴/한글 글꼴에서 자연스러운
     * baseline 위치를 제공합니다.
     *
     * # SSoT 정책 (DOCUNOTE-146 Stage 7, UDQ-2)
     *
     * 본 상수는 이전에 [LayoutEngineImpl.createSingleLineLayout] 내부에 `0.8` magic literal 로
     * 하드코딩되어 있었으며 (Investigation §2.7), Stage 7 에서 LayoutConstants 모범 SSoT 패턴을
     * 적용하여 본 위치로 이관되었습니다.
     *
     * **사용 위치**:
     * - LayoutEngineImpl.kt#createSingleLineLayout
     *
     * **변경 시 영향**:
     * - 모든 텍스트 라인의 baseline Y 좌표 변동 → 글리프 vertical offset 시각 변화
     * - 변경 시 시각 회귀 매트릭스 재실행 필요
     *
     * **하드코딩 금지**:
     * - `* 0.8` 직접 사용 금지. 본 상수를 통해서만 참조.
     *
     * **단일 변경점**: 값 변경 시 본 위치 1 곳만 수정.
     *
     * **단위**: dimensionless ratio (0.0 ~ 1.0)
     *
     * @see com.starpiece.docunote.domain.layout.LayoutEngineImpl
     */
    const val BASELINE_OFFSET_RATIO: Double = 0.8
}
