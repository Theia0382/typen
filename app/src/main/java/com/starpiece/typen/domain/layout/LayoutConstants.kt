package com.starpiece.typen.domain.layout

/**
 * 레이아웃 모듈 공통 상수 SSoT
 *
 * 줄바꿈기([com.starpiece.typen.presentation.layout.AndroidLineBreaker])가 쓰는 typography 상수의
 * 단일 진실 공급원 (Single Source of Truth) 입니다.
 *
 * # 도입 배경
 *
 * 하드코딩된 magic number (`14f`, `0.8`) 가 레이아웃 코드에 분산되어 있던 문제를 SSoT 로 통합하여
 * DRY 원칙을 충족합니다.
 *
 * # SSoT KDoc 모범 패턴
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
 * - **하드코딩 금지**: `14f`, `0.8` 직접 사용 금지. 본 객체의 const 참조.
 * - **단일 변경점**: typography / 레이아웃 정책 변경 시 본 객체 1 곳만 수정.
 * - **변경 시 영향**: 빈 Paragraph 줄 높이 + 모든 줄 baseline 시각 영향.
 *
 * @see com.starpiece.typen.presentation.layout.AndroidLineBreaker
 */
object LayoutConstants {

    /**
     * 빈 Paragraph의 기본 줄 높이 (포인트 단위)
     *
     * 텍스트가 없는 빈 Paragraph의 높이를 계산할 때 사용합니다.
     * 기본 폰트 크기와 동일한 값으로 설정되어 자연스러운 줄 간격을 제공합니다.
     *
     * **사용 위치**: `AndroidLineBreaker` 의 빈 Paragraph 줄 높이 · baseline 산출
     *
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
     * 텍스트 라인 baseline 위치 비율 (라인 높이 대비)
     *
     * Paragraph 라인 높이의 80% 위치에 baseline 을 배치합니다. typography 의 cap-height /
     * x-height / descender 비율을 단순화한 근사값으로, 대부분의 라틴/한글 글꼴에서 자연스러운
     * baseline 위치를 제공합니다.
     *
     * **사용 위치**: `AndroidLineBreaker` 의 줄 baseline 산출(측정 높이 × 비율)
     *
     * **변경 시 영향**:
     * - 모든 텍스트 라인의 baseline Y 좌표 변동 → 글리프 vertical offset 시각 변화
     * - 렌더 기준 비교(테스트 `RenderBaselineTest`)가 실패한다 — 의도한 변경이면 기준 그림을 함께 갱신
     *
     * **하드코딩 금지**:
     * - `* 0.8` 직접 사용 금지. 본 상수를 통해서만 참조.
     *
     * **단일 변경점**: 값 변경 시 본 위치 1 곳만 수정.
     *
     * **단위**: dimensionless ratio (0.0 ~ 1.0)
     *
     * @see com.starpiece.typen.presentation.layout.AndroidLineBreaker
     */
    const val BASELINE_OFFSET_RATIO: Double = 0.8
}
