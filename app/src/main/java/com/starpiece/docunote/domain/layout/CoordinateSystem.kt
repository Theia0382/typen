package com.starpiece.docunote.domain.layout

/**
 * 좌표 시스템 변환 유틸리티
 *
 * EMU (English Metric Unit)와 다른 단위 간 변환을 담당합니다.
 * ISO/IEC 29500 (Office Open XML) 표준에서 정의한 좌표 단위 시스템을 따릅니다.
 *
 * MVP Phase 1: 기본 변환 함수만 제공
 * - 픽셀 ↔ EMU
 * - 포인트 ↔ EMU
 * - 센티미터 ↔ EMU
 *
 * Phase 2+: 추가 변환 및 최적화
 *
 * @see <a href="https://docs.microsoft.com/en-us/openspecs/office_standards/ms-oe376/9bb0c011-38a4-4dbb-9a00-f52e5f6c9ae0">Office Open XML EMU</a>
 */
object CoordinateSystem {

    // EMU 상수 정의
    // 1 inch = 914,400 EMU (표준 정의)
    const val EMU_PER_INCH: Int = 914_400

    // 1 cm = 360,000 EMU
    const val EMU_PER_CM: Int = 360_000

    // 1 point = 12,700 EMU
    const val EMU_PER_PT: Int = 12_700

    /**
     * 타이포그래피 단위: 1 inch = 72 points (Adobe/DTP 표준)
     *
     * Microsoft Word와 Adobe InDesign 등에서 사용하는 표준 타이포그래피 단위입니다.
     * EMU 변환 시 중간 단위로 사용됩니다.
     *
     * 예: 14 points 폰트 크기 = 14/72 inch = 약 4.94mm
     *
     * 용도:
     * - 폰트 크기를 픽셀로 변환 시 표준 기준값
     * - Points → Inch → EMU 변환 체인의 중간 단위
     * - PositionCalculator에서 타이포그래피 계산에 사용
     */
    const val POINTS_PER_INCH = 72f

    // 기본 DPI (Android 기본값)
    const val DEFAULT_DPI: Float = 160f

    // ========================================================================
    // P1: 유효 범위 상수 (Stage 2)
    // ========================================================================

    /**
     * 화면 좌표 최대값 (픽셀)
     *
     * 비정상적으로 큰 화면 좌표를 거부하기 위한 상한선입니다.
     *
     * 근거:
     * - 일반 태블릿: 1920×1200 ~ 3840×2160
     * - 극단적 케이스: 5K 디스플레이 5120×2880
     * - 안전 마진: 10,000 픽셀은 충분한 여유
     *
     * 용도:
     * - pixelToEMU() 범위 경고 로깅
     * - 향후 하드 제한 적용 가능
     */
    const val MAX_SCREEN_DIMENSION: Float = 10_000f

    /**
     * EMU 좌표 최대값
     *
     * 문서 좌표계에서 허용하는 최대 EMU 값입니다.
     *
     * 근거:
     * - A4 용지: 21cm × 29.7cm = 7,560,000 × 10,692,000 EMU
     * - 4K 태블릿 (3840×2160 @ 320 DPI): 약 6,858,000 × 3,858,000 EMU
     * - 안전 최대값: 100,000,000 EMU (약 27.8cm)
     *
     * 용도:
     * - documentToScreenPixel() EMU 범위 검증
     * - Int overflow 방지
     */
    const val MAX_EMU_COORDINATE: Int = 100_000_000

    /**
     * 픽셀을 EMU로 변환
     *
     * 화면 픽셀 좌표를 .docx 표준 EMU 좌표로 변환합니다.
     * 디바이스 DPI를 고려하여 디바이스 독립적 좌표를 생성합니다.
     *
     * 공식: EMU = pixel × (EMU_PER_INCH / DPI)
     *
     * @param pixel 픽셀 값 (Float)
     * @param dpi 화면 DPI (일반적으로 160~640)
     * @return EMU 값 (Int)
     * @throws IllegalArgumentException pixel이 NaN이거나 Infinite인 경우
     *
     * 예시:
     * - pixelToEMU(100f, 320f) → 285,750 EMU
     * - pixelToEMU(50f, 160f) → 285,750 EMU
     *
     * MVP 간소화: 단순 변환만 수행, 캐싱 없음
     */
    @Throws(IllegalArgumentException::class)
    fun pixelToEMU(pixel: Float, dpi: Float): Int {
        // P0: NaN/Infinite 검증
        require(!pixel.isNaN()) {
            "pixel must not be NaN: $pixel"
        }
        require(!pixel.isInfinite()) {
            "pixel must not be Infinite: $pixel"
        }

        // P1: 범위 검증 (경고 로깅)
        if (pixel < 0f || pixel > MAX_SCREEN_DIMENSION) {
            if (com.starpiece.docunote.BuildConfig.DEBUG) {
                android.util.Log.w(
                    "CoordinateSystem",
                    "pixel out of normal range: $pixel (expected: 0 ~ $MAX_SCREEN_DIMENSION). " +
                    "Value will be converted but may indicate a bug."
                )
            }
        }

        // DPI 유효성 검증
        val validDpi = validateDPI(dpi)

        // 변환 공식 적용
        val emuPerPixel = EMU_PER_INCH.toFloat() / validDpi
        val emu = pixel * emuPerPixel

        // Int로 변환 (버림)
        // Phase 3: roundToInt() 사용하여 정확도 개선
        return emu.toInt()
    }

    /**
     * EMU를 픽셀로 변환
     *
     * .docx 표준 EMU 좌표를 화면 픽셀 좌표로 변환합니다.
     * 렌더링 시 문서 요소의 화면 위치 계산에 사용됩니다.
     *
     * 공식: pixel = EMU × (DPI / EMU_PER_INCH)
     *
     * @param emu EMU 값 (Int)
     * @param dpi 화면 DPI
     * @return 픽셀 값 (Float)
     *
     * 예시:
     * - emuToPixel(285_750, 320f) → 100.0 px
     * - emuToPixel(285_750, 160f) → 50.0 px
     */
    fun emuToPixel(emu: Int, dpi: Float): Float {
        // DPI 유효성 검증
        val validDpi = validateDPI(dpi)

        // 변환 공식 적용
        val pixelPerEMU = validDpi / EMU_PER_INCH.toFloat()
        return emu.toFloat() * pixelPerEMU
    }

    /**
     * 포인트를 EMU로 변환
     *
     * 타이포그래피 포인트 단위를 EMU로 변환합니다.
     * 폰트 크기, 줄 간격 등의 계산에 사용됩니다.
     *
     * 공식: EMU = point × EMU_PER_PT
     *
     * @param point 포인트 값 (예: 14.0 for 14pt 폰트)
     * @return EMU 값 (Int)
     * @throws IllegalArgumentException point가 음수, NaN, Infinite이거나 10000보다 큰 경우
     *
     * 예시:
     * - pointToEMU(14.0f) → 177,800 EMU (14pt 폰트 높이)
     * - pointToEMU(12.0f) → 152,400 EMU (12pt 폰트 높이)
     *
     * 유효 범위:
     * - 최소값: 0.0 (음수 폰트 크기는 비정상)
     * - 최대값: 10000.0 (실무 범위: 6~144pt, 여유 확보)
     */
    @Throws(IllegalArgumentException::class)
    fun pointToEMU(point: Float): Int {
        require(point >= 0f) {
            "Point must be non-negative: $point"
        }
        require(point <= 10000f) {
            "Point value too large (max 10000): $point"
        }
        require(!point.isNaN()) {
            "Point must not be NaN"
        }
        require(!point.isInfinite()) {
            "Point must not be Infinite"
        }

        return (point * EMU_PER_PT).toInt()
    }

    /**
     * EMU를 포인트로 변환
     *
     * EMU 값을 타이포그래피 포인트 단위로 변환합니다.
     *
     * 공식: point = EMU / EMU_PER_PT
     *
     * @param emu EMU 값 (Int)
     * @return 포인트 값 (Float)
     * @throws IllegalArgumentException emu가 음수인 경우
     *
     * 예시:
     * - emuToPoint(177_800) → 14.0 pt
     * - emuToPoint(152_400) → 12.0 pt
     *
     * 유효 범위:
     * - 최소값: 0 (음수 EMU는 비정상)
     * - 최대값: Int.MAX_VALUE (내부 좌표 시스템 한계)
     */
    @Throws(IllegalArgumentException::class)
    fun emuToPoint(emu: Int): Float {
        require(emu >= 0) {
            "EMU must be non-negative: $emu"
        }

        return emu.toFloat() / EMU_PER_PT.toFloat()
    }

    /**
     * 센티미터를 EMU로 변환
     *
     * 미터법 단위를 EMU로 변환합니다.
     * 페이지 여백, 크기 등의 계산에 사용됩니다.
     *
     * 공식: EMU = cm × EMU_PER_CM
     *
     * @param cm 센티미터 값
     * @return EMU 값 (Int)
     * @throws IllegalArgumentException cm이 음수, NaN, Infinite이거나 1000보다 큰 경우
     *
     * 예시:
     * - cmToEMU(2.54f) → 914,400 EMU (1 inch)
     * - cmToEMU(1.0f) → 360,000 EMU
     *
     * 유효 범위:
     * - 최소값: 0.0 (음수 크기는 비정상)
     * - 최대값: 1000.0 (A0 용지: 118.9cm × 84.1cm, 여유 확보)
     */
    @Throws(IllegalArgumentException::class)
    fun cmToEMU(cm: Float): Int {
        require(cm >= 0f) {
            "Centimeter must be non-negative: $cm"
        }
        require(cm <= 1000f) {
            "Centimeter value too large (max 1000): $cm"
        }
        require(!cm.isNaN()) {
            "Centimeter must not be NaN"
        }
        require(!cm.isInfinite()) {
            "Centimeter must not be Infinite"
        }

        return (cm * EMU_PER_CM).toInt()
    }

    /**
     * EMU를 센티미터로 변환
     *
     * EMU 값을 미터법 센티미터 단위로 변환합니다.
     *
     * 공식: cm = EMU / EMU_PER_CM
     *
     * @param emu EMU 값 (Int)
     * @return 센티미터 값 (Float)
     * @throws IllegalArgumentException emu가 음수인 경우
     *
     * 예시:
     * - emuToCm(914_400) → 2.54 cm (1 inch)
     * - emuToCm(360_000) → 1.0 cm
     *
     * 유효 범위:
     * - 최소값: 0 (음수 EMU는 비정상)
     * - 최대값: Int.MAX_VALUE (내부 좌표 시스템 한계)
     */
    @Throws(IllegalArgumentException::class)
    fun emuToCm(emu: Int): Float {
        require(emu >= 0) {
            "EMU must be non-negative: $emu"
        }

        return emu.toFloat() / EMU_PER_CM.toFloat()
    }

    /**
     * Points를 픽셀로 변환합니다.
     *
     * 타이포그래피 포인트 단위를 화면 픽셀 단위로 변환합니다.
     * 폰트 크기 렌더링 시 사용됩니다.
     *
     * 공식: pixel = points × (DPI / POINTS_PER_INCH)
     *
     * @param points 폰트 크기 등의 points 단위 값 (예: 14.0 for 14pt 폰트)
     * @param dpi 화면 DPI
     * @return 픽셀 단위 값 (Float)
     *
     * 예시:
     * - pointsToPixels(14f, 160f) → 31.11 px (14pt 폰트의 픽셀 크기)
     * - pointsToPixels(14f, 320f) → 62.22 px (고밀도 화면)
     * - pointsToPixels(12f, 160f) → 26.67 px (12pt 폰트)
     *
     * 변환 체인:
     * 1. points → inches: points / POINTS_PER_INCH
     * 2. inches → pixels: inches × dpi
     * 결합: pixels = points × (dpi / POINTS_PER_INCH)
     */
    fun pointsToPixels(points: Float, dpi: Float): Float {
        // DPI 유효성 검증
        val validDpi = validateDPI(dpi)

        // 변환 공식 적용
        return points * validDpi / POINTS_PER_INCH
    }

    /**
     * Points를 픽셀로 변환 (별칭 메서드)
     *
     * pointsToPixels()와 동일한 기능을 제공합니다.
     * HandwritingRenderer에서 사용되는 별칭입니다.
     *
     * @param points 폰트 크기 등의 points 단위 값
     * @param dpi 화면 DPI
     * @return 픽셀 단위 값 (Float)
     */
    fun pointToPixel(points: Float, dpi: Float): Float {
        return pointsToPixels(points, dpi)
    }

    /**
     * DPI 유효성 검증
     *
     * 유효하지 않은 DPI 값을 기본값으로 대체합니다.
     *
     * @param dpi 검증할 DPI 값
     * @return 유효한 DPI 값
     *
     * MVP 간소화: 단순 범위 체크만 수행
     */
    private fun validateDPI(dpi: Float): Float {
        return when {
            dpi <= 0f -> {
                // 로깅은 Phase 2에서 추가
                DEFAULT_DPI
            }
            dpi > 1000f -> {
                // 비정상적으로 높은 DPI 값 제한
                640f
            }
            else -> dpi
        }
    }
}
