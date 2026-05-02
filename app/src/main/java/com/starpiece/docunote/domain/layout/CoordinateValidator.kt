package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BuildConfig

/**
 * 좌표 검증 유틸리티 (중앙화)
 *
 * 모든 좌표 변환 및 hit test에서 사용하는 검증 로직을 중앙화합니다.
 *
 * **설계 원칙**:
 * - DRY: 검증 로직 중복 제거
 * - Fail Fast: 유효하지 않은 입력은 즉시 거부
 * - 성능: Inline 함수로 호출 오버헤드 제거
 * - 명확성: 구체적인 에러 메시지 제공
 *
 * **사용 예**:
 * ```kotlin
 * fun pixelToEMU(pixel: Float, dpi: Float): Int {
 *     CoordinateValidator.requireValidScreenCoordinate(pixel, "pixel")
 *     val validDpi = CoordinateValidator.requireValidDPI(dpi)
 *     // ... 변환 로직
 * }
 * ```
 *
 * @since Phase 1 리팩토링 (Stage 3)
 * @see PositionCalculator
 * @see CoordinateSystem
 */
internal object CoordinateValidator {

    // ========================================================================
    // 상수 정의 (CoordinateSystem과 공유)
    // ========================================================================

    /**
     * 화면 좌표 최대값 (픽셀)
     *
     * 일반적인 태블릿 해상도 범위를 초과하는 비정상적으로 큰 값을 방지합니다.
     *
     * **근거**:
     * - 일반 태블릿: 1920×1200 ~ 3840×2160
     * - 극단적 케이스: 5K 디스플레이 5120×2880
     * - 안전 마진: 10,000 픽셀은 충분한 여유를 제공
     *
     * **의미**: 10,000 픽셀을 초과하는 좌표는 비정상적인 값으로 간주합니다.
     *
     * **사용 예**:
     * ```kotlin
     * // DEBUG 빌드에서만 이 값으로 범위 검증 수행
     * if (BuildConfig.DEBUG) {
     *     require(screenX <= MAX_SCREEN_DIMENSION) { "..." }
     * }
     * ```
     *
     * @see requireValidScreenCoordinate
     */
    const val MAX_SCREEN_DIMENSION: Float = 10_000f

    /**
     * EMU 좌표 최대값
     *
     * 문서 좌표계에서 허용하는 최대 EMU 값입니다.
     *
     * **계산 근거**:
     * - A4 용지: 21cm × 29.7cm = 7,560,000 × 10,692,000 EMU
     * - 4K 태블릿 (3840×2160 @ 320 DPI): 약 6,858,000 × 3,858,000 EMU
     * - 안전 최대값: 100,000,000 EMU (약 27.8cm)
     *
     * **의미**: 문서 좌표는 0 이상, 100,000,000 이하여야 합니다.
     *
     * **왜 이렇게 큰 마진?**:
     * - 미래 대형 디스플레이 대비
     * - 문서 내 요소 배치 유연성
     * - 안전 마진으로 예기치 않은 값 포착
     *
     * @see requireValidEMU
     */
    const val MAX_EMU_COORDINATE: Int = 100_000_000

    /**
     * DPI 최소값
     *
     * Dots Per Inch 의 최소 허용값입니다.
     *
     * **근거**:
     * - PDF 표준 (ISO 32000-1 / 32000-2): 1 point = 1/72 inch → 72 DPI
     *   ([com.starpiece.docunote.presentation.export.PdfRenderingStackFactory.PDF_DPI])
     * - 실무 범위 (화면 디스플레이): 120 DPI (구형 태블릿) ~ 640 DPI (프리미엄)
     * - 안전 최소값: 72 DPI (PDF 표준 + DOCUNOTE-19 DPI=0 방어 유지)
     *
     * **의미**: 72 DPI 미만의 DPI 는 비정상적인 값으로 간주합니다. PDF Export 경로
     * (DOCUNOTE-99) 와 화면 렌더링 경로 모두 단일 검증 경계를 공유합니다.
     *
     * **DOCUNOTE-99 Stage 6 (Hotfix)**:
     * 기존 100f 였던 값을 72f 로 완화. PDF 표준 DPI=72f 를 [requireValidDPI] 가 거부하던
     * 회귀를 해소합니다. 화면 디스플레이 DPI 는 항상 100 DPI 이상이므로 화면 경로에는
     * 영향 없음 (안전 마진 유지). DOCUNOTE-19 가 방어한 DPI=0 은 여전히 거부됩니다.
     *
     * @see requireValidDPI
     * @see com.starpiece.docunote.presentation.export.PdfRenderingStackFactory.PDF_DPI
     */
    const val MIN_DPI: Float = 72f

    /**
     * DPI 최대값
     *
     * 화면 밀도(Dots Per Inch)의 최대 허용값입니다.
     *
     * **근거**:
     * - 실무 범위: 640 DPI (최신 프리미엄 기기)
     * - 안전 최대값: 800 DPI
     *
     * **의미**: 800 DPI를 초과하는 화면 밀도는 비정상적인 값으로 간주합니다.
     *
     * @see requireValidDPI
     */
    const val MAX_DPI: Float = 800f

    // ========================================================================
    // Inline 검증 함수 (성능 최적화)
    // ========================================================================

    /**
     * 화면 좌표 검증 (픽셀)
     *
     * 화면 픽셀 좌표가 유효한지 검증합니다.
     * NaN, Infinite, 비정상적으로 큰 값을 거부합니다.
     *
     * **검증 항목**:
     * - ✅ NaN 거부 (항상)
     * - ✅ Infinite 거부 (항상)
     * - ✅ MAX_SCREEN_DIMENSION 초과 거부 (DEBUG 빌드만)
     *
     * **빌드 타입별 차별화**:
     * - DEBUG: 완전한 검증 (NaN, Infinite, 범위 모두 체크)
     * - RELEASE: 핵심 검증만 (크래시 유발 요소만 체크)
     *
     * **성능 노트**: Inline 함수로 구현하여 호출 오버헤드가 없습니다.
     * 렌더링 루프에서 매 프레임 수백 번 호출되므로 성능 최적화가 중요합니다.
     *
     * @param value 검증할 화면 좌표 (픽셀)
     * @param name 파라미터 이름 (에러 메시지용)
     * @throws IllegalArgumentException value가 NaN, Infinite이거나 (DEBUG 빌드에서) MAX_SCREEN_DIMENSION을 초과하는 경우
     *
     * @see MAX_SCREEN_DIMENSION
     * @see requireValidEMU
     * @see requireValidDPI
     *
     * **사용 예**:
     * ```kotlin
     * fun hitTest(screenX: Float, screenY: Float, viewportState: ViewportState): HitTestResult {
     *     CoordinateValidator.requireValidScreenCoordinate(screenX, "screenX")
     *     CoordinateValidator.requireValidScreenCoordinate(screenY, "screenY")
     *     // 이제 screenX, screenY는 유효함이 보장됨
     *     // ...
     * }
     * ```
     */
    inline fun requireValidScreenCoordinate(value: Float, name: String) {
        require(!value.isNaN()) {
            "$name must not be NaN: $value"
        }
        require(!value.isInfinite()) {
            "$name must not be Infinite: $value"
        }

        // DEBUG 빌드에서만 최대값 검증 (RELEASE는 크래시 방지만)
        if (BuildConfig.DEBUG) {
            require(value <= MAX_SCREEN_DIMENSION) {
                "$name exceeds maximum screen dimension ($MAX_SCREEN_DIMENSION): $value"
            }
        }
    }

    /**
     * EMU 좌표 검증
     *
     * 문서 EMU 좌표가 유효한지 검증합니다.
     * 음수 및 비정상적으로 큰 EMU 값을 거부합니다.
     *
     * **검증 항목**:
     * - ✅ 음수 거부 (항상)
     * - ✅ MAX_EMU_COORDINATE 초과 거부 (DEBUG 빌드만)
     *
     * **Document Space 정의**: 문서 좌표계는 정의상 음수 좌표가 없습니다.
     * 원점(0, 0)은 문서 좌측 상단이며, 모든 좌표는 0 이상이어야 합니다.
     *
     * **성능 노트**: Inline 함수로 구현하여 호출 오버헤드가 없습니다.
     *
     * @param value 검증할 EMU 좌표
     * @param name 파라미터 이름 (에러 메시지용)
     * @throws IllegalArgumentException value가 음수이거나 (DEBUG 빌드에서) MAX_EMU_COORDINATE를 초과하는 경우
     *
     * @see MAX_EMU_COORDINATE
     * @see requireValidScreenCoordinate
     * @see requireValidDPI
     *
     * **사용 예**:
     * ```kotlin
     * fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
     *     CoordinateValidator.requireValidEMU(emuX, "emuX")
     *     CoordinateValidator.requireValidEMU(emuY, "emuY")
     *     // 이제 emuX, emuY는 0 이상임이 보장됨
     *     // ...
     * }
     * ```
     */
    inline fun requireValidEMU(value: Int, name: String) {
        // 항상 수행 (크래시 방지)
        require(value >= 0) {
            "$name must be non-negative: $value"
        }

        // DEBUG 빌드에서만 최대값 검증
        if (BuildConfig.DEBUG) {
            require(value <= MAX_EMU_COORDINATE) {
                "$name exceeds maximum EMU coordinate ($MAX_EMU_COORDINATE): $value"
            }
        }
    }

    /**
     * DPI 검증 (강화 버전)
     *
     * 화면 DPI(Dots Per Inch)가 유효한지 검증합니다.
     * NaN, Infinite, 유효 범위 밖의 DPI 값을 거부합니다.
     *
     * **검증 항목**:
     * - ✅ NaN 거부 (항상)
     * - ✅ Infinite 거부 (항상)
     * - ✅ MIN_DPI (72) 미만 거부 (항상) — DOCUNOTE-99 Stage 6 Hotfix (PDF 표준 허용)
     * - ✅ MAX_DPI (800) 초과 거부 (항상)
     *
     * **DOCUNOTE-19 버그 사례**: DPI가 0이 되어 pixelToEMU() 계산 시 Infinity 발생.
     * 이 함수는 이러한 근본 원인을 조기에 차단합니다.
     *
     * **Non-inline 함수**: 로직이 복잡하여 인라인 부적합, 대신 반환값을 제공하여 사용성 향상.
     *
     * @param dpi 검증할 DPI 값
     * @param name 파라미터 이름 (에러 메시지용)
     * @return 검증된 DPI 값 (입력과 동일)
     * @throws IllegalArgumentException dpi가 NaN, Infinite이거나 유효 범위(72~800) 밖인 경우
     *
     * @see MIN_DPI
     * @see MAX_DPI
     * @see requireValidScreenCoordinate
     * @see requireValidEMU
     *
     * **사용 예**:
     * ```kotlin
     * fun pixelToEMU(pixel: Float, dpi: Float): Int {
     *     CoordinateValidator.requireValidScreenCoordinate(pixel, "pixel")
     *     val validDpi = CoordinateValidator.requireValidDPI(dpi)
     *     // 이제 dpi는 72~800 범위임이 보장됨
     *     val emuPerPixel = EMU_PER_INCH / validDpi
     *     return (pixel * emuPerPixel).toInt()
     * }
     * ```
     */
    fun requireValidDPI(dpi: Float, name: String = "DPI"): Float {
        require(!dpi.isNaN()) {
            "$name must not be NaN: $dpi"
        }
        require(!dpi.isInfinite()) {
            "$name must not be Infinite: $dpi"
        }
        require(dpi >= MIN_DPI) {
            "$name below minimum ($MIN_DPI): $dpi"
        }
        require(dpi <= MAX_DPI) {
            "$name exceeds maximum ($MAX_DPI): $dpi"
        }
        return dpi
    }

    /**
     * 화면 범위 클램핑 (로깅 포함)
     *
     * 화면 범위를 벗어난 좌표를 [0, max] 범위로 클램핑합니다.
     * DEBUG 빌드에서 범위 초과 시 경고 로그를 출력합니다.
     *
     * 이 함수는 Stage 2에서 사용되었으나, Stage 3에서는 사용하지 않습니다.
     * (이미 requireValidScreenCoordinate()로 검증된 값이므로 클램핑 불필요)
     *
     * @param value 클램핑할 좌표 값
     * @param max 최대값
     * @param name 파라미터 이름 (로깅용)
     * @return 클램핑된 좌표 값
     *
     * @deprecated Stage 3에서는 사용하지 않음. 향후 필요 시 재활성화 가능.
     */
    @Deprecated("Stage 3에서는 검증 후 클램핑하지 않음")
    fun clampScreenCoordinate(value: Float, max: Float, name: String): Float {
        if (value < 0f || value > max) {
            return value.coerceIn(0f, max)
        }
        return value
    }
}
