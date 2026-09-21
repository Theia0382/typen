package com.starpiece.docunote.domain.layout

/**
 * DPI 변환 상수 및 등식 헬퍼 (SSoT)
 *
 * Android `DisplayMetrics` 정의 (`density × 160 = densityDpi`) 의 등식을
 * 코드베이스 전체에서 통합한 SSoT (Single Source of Truth) 입니다.
 *
 * # 도입 배경
 *
 * `screenDensity * 160f` 또는 `density * 160f` 등식이 코드베이스 9 곳에 분산
 * 하드코딩되어 있던 것을 단일 함수로 통합하여:
 * - 등식 변경 시 1 곳만 수정 (DRY)
 * - 함수 시그니처로 의도 명시 (density → dpi 변환)
 * - 단위 혼용 버그 같은 패턴 컴파일 타임 검출 가능
 *
 * # CoordinateSystem.DEFAULT_DPI 와의 관계
 *
 * - [CoordinateSystem.DEFAULT_DPI] (160f) — EMU 변환 함수의 default DPI 값
 * - [DpiConstants.DEFAULT_DENSITY_DPI] (160f) — density 변환 등식의 분모
 *
 * 두 값은 동일 (160f) 이지만 의미 분담이 다릅니다. SSoT 단일 진실 보존을 위해
 * [DpiConstants.DEFAULT_DENSITY_DPI] 는 [CoordinateSystem.DEFAULT_DPI] 를 그대로
 * 재export 합니다 (한쪽 변경 시 자동 동기화).
 *
 * # 사용 위치
 *
 * - `domain/layout/PositionCalculatorImpl.kt#getDPI()` — `screenDensity → dpi` 변환
 * - `domain/editor/CursorManager.kt` — 단위 혼용 fix
 * - `presentation/export/PdfRenderingStackFactory.kt` — `targetDPI / 160` 역산
 * - `di/ViewModelModule.kt` (2 곳) — Editor / 위젯 DPI 계산
 * - `presentation/compose/screens/EditorScreen.kt` (2 곳) — Compose DPI 계산
 * - `presentation/compose/screens/EditorCanvas.kt` (2 곳) — Canvas DPI / fallback
 * - `presentation/compose/screens/layers/InkLayer.kt` (2 곳) — 손글씨 DPI / 반경 계산
 *
 * 위 사용처는 모두 **래스터** DPI(화면·PDF·썸네일 좌표 변환) 축이다. 텍스트 줄바꿈 측정은
 * `domain/layout/LayoutEngineImpl.kt` 가 `ITextMeasurement` 로 위임하되, 측정 풀은 본
 * 객체를 거치지 않고 정준 DPI 상수(`presentation/layout/CanonicalLayoutDpi.DPI`, 72f 고정)로
 * 직접 생성된다 — density 등식과 독립.
 *
 * # 정책
 *
 * - **하드코딩 금지**: `density * 160f` 또는 `dpi / 160f` 직접 사용 시 Code Review 차단.
 *   반드시 [densityToDpi] / [dpiToDensity] 헬퍼를 통해서만 변환.
 * - **단일 변경점**: 등식 변경 시 본 객체 1 곳만 수정 (DRY).
 * - **변경 시 영향 범위**: 8 곳 호출 사이트 +
 *   화면 렌더링 (Editor / Library 썸네일) + PDF Export 시각 결과 모두 영향.
 *
 * # 단위
 *
 * - `density`: Android density factor (dimensionless, 1.0 = mdpi)
 * - `dpi`: dots per inch (dpi)
 *
 * @see CoordinateSystem.DEFAULT_DPI
 * @see CoordinateValidator.MIN_DPI
 * @see CoordinateValidator.MAX_DPI
 */
object DpiConstants {

    /**
     * Android default density bucket (mdpi) DPI 값.
     *
     * [CoordinateSystem.DEFAULT_DPI] 를 재export 합니다. 두 객체는 동일 값을 공유하면서
     * 각자의 책임 영역 (EMU 변환 vs density 등식) 에서 의미를 명시합니다.
     *
     * **사용 위치**:
     * - [densityToDpi] 의 분모
     * - [dpiToDensity] 의 분자
     *
     * **연관 값**:
     * - [CoordinateSystem.DEFAULT_DPI] (동일 값, EMU 변환 default)
     *
     * **단위**: dpi (dots per inch)
     */
    const val DEFAULT_DENSITY_DPI: Float = CoordinateSystem.DEFAULT_DPI    // 160f

    /**
     * density factor → DPI 변환.
     *
     * Android `DisplayMetrics` 정의 (`density × 160 = densityDpi`) 의 헬퍼 함수.
     * `screenDensity * 160f` 하드코딩을 대체하는 SSoT 진입점입니다.
     *
     * @param density 디바이스 density factor (1.0 = mdpi, 2.0 = xhdpi, 3.0 = xxhdpi 등)
     * @return DPI (dots per inch)
     *
     * 예시:
     * - densityToDpi(1.0f) → 160f (mdpi)
     * - densityToDpi(2.0f) → 320f (xhdpi)
     * - densityToDpi(3.0f) → 480f (xxhdpi)
     *
     * **단위**:
     * - 입력 `density`: dimensionless
     * - 반환: dpi
     */
    fun densityToDpi(density: Float): Float = density * DEFAULT_DENSITY_DPI

    /**
     * DPI → density factor 역변환.
     *
     * PDF 모드 등 가상 density 계산에 사용합니다. PDF 표준 (72 DPI) 을 density factor 로
     * 환산하여 PaintPool 등 density 기반 계산에 일관 적용 가능합니다.
     *
     * @param dpi DPI 값 (예: 72f for PDF, 160f for mdpi)
     * @return density factor (예: 0.45f for 72 DPI, 1.0f for 160 DPI)
     *
     * 예시:
     * - dpiToDensity(72f) → 0.45f (PDF 표준)
     * - dpiToDensity(160f) → 1.0f (mdpi)
     * - dpiToDensity(320f) → 2.0f (xhdpi)
     *
     * **단위**:
     * - 입력 `dpi`: dpi (dots per inch)
     * - 반환: dimensionless density factor
     */
    fun dpiToDensity(dpi: Float): Float = dpi / DEFAULT_DENSITY_DPI
}
