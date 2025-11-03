package com.starpiece.docunote.domain.layout

import android.util.Log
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

    private const val TAG = "CoordinateValidator"

    // ========================================================================
    // 상수 정의 (CoordinateSystem과 공유)
    // ========================================================================

    /**
     * 화면 좌표 최대값 (픽셀)
     *
     * 일반적인 태블릿 해상도 범위를 초과하는 비정상적으로 큰 값 방지.
     * - 일반 태블릿: 1920×1200 ~ 3840×2160
     * - 극단적 케이스: 5K 디스플레이 5120×2880
     * - 안전 마진: 10,000 픽셀은 충분한 여유
     */
    const val MAX_SCREEN_DIMENSION: Float = 10_000f

    /**
     * EMU 좌표 최대값
     *
     * 문서 좌표계에서 허용하는 최대 EMU 값.
     * - A4 용지: 21cm × 29.7cm = 7,560,000 × 10,692,000 EMU
     * - 4K 태블릿 (3840×2160 @ 320 DPI): 약 6,858,000 × 3,858,000 EMU
     * - 안전 최대값: 100,000,000 EMU (약 27.8cm)
     */
    const val MAX_EMU_COORDINATE: Int = 100_000_000

    /**
     * DPI 최소값
     *
     * 실무 범위: 120 DPI (구형 태블릿)
     * 안전 최소값: 100 DPI
     */
    const val MIN_DPI: Float = 100f

    /**
     * DPI 최대값
     *
     * 실무 범위: 640 DPI (최신 프리미엄 기기)
     * 안전 최대값: 800 DPI
     */
    const val MAX_DPI: Float = 800f

    // ========================================================================
    // Inline 검증 함수 (성능 최적화)
    // ========================================================================

    /**
     * 화면 좌표 검증 (픽셀)
     *
     * NaN, Infinite, 비정상적으로 큰 값을 거부합니다.
     * Inline 함수로 구현하여 호출 오버헤드를 제거합니다.
     *
     * @param value 검증할 화면 좌표 (픽셀)
     * @param name 파라미터 이름 (에러 메시지용)
     * @throws IllegalArgumentException value가 NaN, Infinite이거나 MAX_SCREEN_DIMENSION을 초과하는 경우
     *
     * 사용 예:
     * ```kotlin
     * CoordinateValidator.requireValidScreenCoordinate(screenX, "screenX")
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
     * 음수 및 비정상적으로 큰 EMU 값을 거부합니다.
     * Inline 함수로 구현하여 호출 오버헤드를 제거합니다.
     *
     * @param value 검증할 EMU 좌표
     * @param name 파라미터 이름 (에러 메시지용)
     * @throws IllegalArgumentException value가 음수이거나 MAX_EMU_COORDINATE를 초과하는 경우
     *
     * 사용 예:
     * ```kotlin
     * CoordinateValidator.requireValidEMU(emuX, "emuX")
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
     * NaN, Infinite, 유효 범위 밖의 DPI 값을 거부합니다.
     * Non-inline 함수 (validateDPI()를 대체).
     *
     * @param dpi 검증할 DPI 값
     * @param name 파라미터 이름 (에러 메시지용)
     * @return 검증된 DPI 값 (동일 값 반환)
     * @throws IllegalArgumentException dpi가 NaN, Infinite이거나 유효 범위 밖인 경우
     *
     * 사용 예:
     * ```kotlin
     * val validDpi = CoordinateValidator.requireValidDPI(dpi, "DPI")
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
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "$name out of range [0, $max]: $value (clamping)")
            }
            return value.coerceIn(0f, max)
        }
        return value
    }
}
