package com.starpiece.docunote.domain.layout

/**
 * 좌표 시스템 변환 유틸리티
 *
 * EMU (English Metric Unit)와 다른 단위 간 변환을 담당합니다.
 * ISO/IEC 29500 (Office Open XML) 표준에서 정의한 좌표 단위 시스템을 따릅니다.
 *
 * 기본 변환 함수:
 * - 픽셀 ↔ EMU
 * - 포인트 ↔ EMU
 * - 센티미터 ↔ EMU
 *
 * @see <a href="https://docs.microsoft.com/en-us/openspecs/office_standards/ms-oe376/9bb0c011-38a4-4dbb-9a00-f52e5f6c9ae0">Office Open XML EMU</a>
 */
object CoordinateSystem {

    // ─────────────────────────────────────────────────────────────────────
    // EMU 상수 정의 (SSoT)
    //
    // ISO/IEC 29500 (Office Open XML) EMU 기준값. 본 객체가 코드베이스 전체의
    // EMU SSoT 이며, 외부 사용처는 `CoordinateSystem.EMU_PER_*` 를 통해서만
    // 참조하고 직접 magic 리터럴 (914_400 / 360_000 / 36_000 / 12_700) 사용 금지.
    //
    // 정책:
    // - 하드코딩 금지: 직접 magic 사용 시 Code Review 차단
    // - 단일 변경점: 표준 변경 시 본 위치 1 곳만 수정
    // - 변경 시 영향: 모든 EMU ↔ 단위 변환 + .dnote 시각 결과 + PDF Export
    //
    // 호출처:
    // - PageSizePreset.kt — 표준 용지 EMU 산출 (KDoc 산출 공식)
    // - mm 단위 표시 변환 — Presentation LayoutTab.kt 가 파일 범위 private val 로 위임 참조
    // - ImageEngineImpl.kt — EMU_PER_INCH 위임
    // - AndroidTextMeasurement — 측정 풀의 정준 DPI 로 pixel→EMU 변환
    // ─────────────────────────────────────────────────────────────────────

    /**
     * 1 inch = 914,400 EMU (ISO/IEC 29500 표준 정의)
     *
     * EMU SSoT 의 기본값. 모든 inch 기반 EMU 산출 (LETTER/LEGAL/A 시리즈 변환 등) 의 SSoT.
     *
     * **단위**: EMU/inch
     */
    const val EMU_PER_INCH: Int = 914_400

    /**
     * 1 cm = 360,000 EMU
     *
     * 미터법 cm 변환의 SSoT. [EMU_PER_MM] 의 부모 (× 10) 이며, `PageSizePreset` 의
     * mm 기반 표준 (A4/A5/B5) 산출에도 사용된다 (`mm × EMU_PER_CM / 10`).
     *
     * **단위**: EMU/cm
     */
    const val EMU_PER_CM: Int = 360_000

    /**
     * 1 mm = 36,000 EMU = [EMU_PER_CM] / 10
     *
     * PageSettings 가 한때 자체 보유하던 magic 36,000 을 본 EMU SSoT 로 통합한 const다.
     *
     * Kotlin `const val` 의 컴파일 타임 산술 평가 정책상 `EMU_PER_CM / 10` 표현이
     * 다른 `const val Int` 정의에 사용 가능하며, 본 const 는 그 산출값을 명시한다.
     *
     * # 정책 (단일 변경점)
     *
     * - **하드코딩 금지**: `36_000` 또는 `36000` 직접 사용 금지.
     * - 표준 변경 시 [EMU_PER_CM] 만 수정하면 본 const 도 자동 sync.
     * - 변경 시 영향: PageSettings UI 마진 mm 표시 + .dnote 직렬화 호환성.
     *
     * # 호출처
     *
     * Presentation LayoutTab 이 mm 표시 변환에 본 const 를 위임 참조한다 (파일 범위
     * private val).
     *
     * **단위**: EMU/mm
     *
     * @see EMU_PER_CM
     */
    const val EMU_PER_MM: Int = EMU_PER_CM / 10

    /**
     * 1 point = 12,700 EMU (Adobe/DTP 표준 타이포그래피 단위)
     *
     * 폰트 크기 / 줄 간격 등 타이포그래피 계산의 SSoT.
     *
     * **단위**: EMU/pt
     */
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
     */
    const val POINTS_PER_INCH = 72f

    /**
     * 기본 DPI (Android `mdpi` bucket 기준값)
     *
     * Android `DisplayMetrics.DENSITY_MEDIUM` (= 160) 을 Float 로 표현한 값. EMU 변환 함수의
     * default DPI 로 사용되며, [DpiConstants.DEFAULT_DENSITY_DPI] 와 동일한 값을 공유한다.
     *
     * # DpiConstants 와의 관계
     *
     * - **본 const ([CoordinateSystem.DEFAULT_DPI])**: EMU 변환 함수의 default DPI 의미
     * - **[DpiConstants.DEFAULT_DENSITY_DPI]**: density × dpi 등식 (`density × 160 = dpi`) 의 분모 의미
     *
     * 두 const 는 동일 값 (160f) 을 공유하지만 의미 분담이 다르며, [DpiConstants.DEFAULT_DENSITY_DPI]
     * 가 본 const 를 직접 재export 함으로써 SSoT 단일 진실을 보장한다 (한쪽 변경 시 자동 동기화).
     *
     * # 정책 (단일 변경점)
     *
     * - **하드코딩 금지**: `160f` 또는 `160.0f` 직접 사용 금지. 본 const 또는 [DpiConstants] 헬퍼 사용.
     * - 변경 시 영향: 모든 EMU 변환 default + density 등식 + 화면 렌더링 시각 결과.
     *   PDF Export / Library 썸네일의 래스터 DPI(`PdfFormat.RASTER_DPI` · `CanvasThumbnailGenerator.THUMBNAIL_DPI` — 둘 다
     *   72f, 값만 같고 독립 상수)는 본 const 에서 파생되지 않는다.
     * - 본 const 는 어디까지나 **래스터** 변환 default 다. 텍스트 줄바꿈 측정 격자는 이 값과
     *   완전히 별개인 정준 DPI 상수(`com.starpiece.docunote.presentation.layout.CanonicalLayoutDpi.DPI`,
     *   72f 고정, 측정 풀 전용)를 쓴다 — 두 상수는 매체·density 변경에도 서로 영향을 주지 않는다.
     *
     * **단위**: dpi (dots per inch)
     *
     * @see DpiConstants.DEFAULT_DENSITY_DPI
     */
    const val DEFAULT_DPI: Float = 160f


    /**
     * 픽셀을 EMU로 변환
     *
     * 화면 픽셀 좌표를 .docx 표준 EMU 좌표로 변환합니다.
     * 디바이스 DPI를 고려하여 디바이스 독립적 좌표를 생성합니다.
     *
     * **변환 공식**: `EMU = pixel × (EMU_PER_INCH / DPI)`
     * - EMU_PER_INCH = 914,400 (ISO/IEC 29500 표준)
     *
     * **CoordinateValidator 통합**:
     * - pixel 검증: NaN, Infinite 거부 ([pixelToEMU] 의 인라인 require — 상한 없음, CoordinateValidator 미경유)
     * - DPI 검증: NaN, Infinite, 유효 범위(72~800) 검증 (PDF 표준 72 허용)
     * - DPI=0 방지
     *
     * @param pixel 픽셀 값 (Float)
     * @param dpi 화면 DPI (일반적으로 160~640) 또는 PDF 표준 DPI (72)
     * @return EMU 값 (Long)
     * @throws IllegalArgumentException 다음의 경우 예외 발생:
     * - pixel이 NaN 또는 Infinite인 경우
     * - dpi가 NaN, Infinite이거나 유효 범위(72~800) 밖인 경우
     *
     * @see CoordinateValidator.requireValidDPI
     * @see emuToPixel
     *
     * **예시**:
     * ```kotlin
     * // 동일 물리적 거리는 DPI와 무관하게 같은 EMU 생성
     * pixelToEMU(100f, 320f) // → 285,750 EMU (약 0.79cm)
     * pixelToEMU(50f, 160f)  // → 285,750 EMU (약 0.79cm)
     *
     * // DPI가 높을수록 같은 픽셀이 더 작은 물리적 크기를 의미
     * pixelToEMU(100f, 640f) // → 142,875 EMU (약 0.40cm)
     * ```
     *
     * **현재**: 단순 변환만 수행, 캐싱 없음
     */
    @Throws(IllegalArgumentException::class)
    fun pixelToEMU(pixel: Float, dpi: Float): Long {
        // Content-space 좌표는 screen dimension을 초과할 수 있으므로 NaN/Infinite만 검증
        require(!pixel.isNaN()) { "pixel must not be NaN" }
        require(!pixel.isInfinite()) { "pixel must not be Infinite" }
        val validDpi = CoordinateValidator.requireValidDPI(dpi, "dpi")

        // 변환 공식 적용
        val emuPerPixel = EMU_PER_INCH.toFloat() / validDpi
        val emu = pixel * emuPerPixel

        // Long으로 변환 (버림)
        return emu.toLong()
    }

    /**
     * EMU를 픽셀로 변환
     *
     * .docx 표준 EMU 좌표를 화면 픽셀 좌표로 변환합니다.
     * 렌더링 시 문서 요소의 화면 위치 계산에 사용됩니다.
     *
     * 공식: pixel = EMU × (DPI / EMU_PER_INCH)
     *
     * @param emu EMU 값 (Long)
     * @param dpi 화면 DPI
     * @return 픽셀 값 (Float)
     *
     * 예시:
     * - emuToPixel(285_750, 320f) → 100.0 px
     * - emuToPixel(285_750, 160f) → 50.0 px
     */
    fun emuToPixel(emu: Long, dpi: Float): Float {
        // DPI 유효성 검증
        val validDpi = CoordinateValidator.requireValidDPI(dpi, "dpi")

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
     * @return EMU 값 (Long)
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
    fun pointToEMU(point: Float): Long {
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

        return (point * EMU_PER_PT).toLong()
    }

    /**
     * EMU를 포인트로 변환
     *
     * EMU 값을 타이포그래피 포인트 단위로 변환합니다.
     *
     * 공식: point = EMU / EMU_PER_PT
     *
     * @param emu EMU 값 (Long)
     * @return 포인트 값 (Float)
     * @throws IllegalArgumentException emu가 음수인 경우
     *
     * 예시:
     * - emuToPoint(177_800) → 14.0 pt
     * - emuToPoint(152_400) → 12.0 pt
     *
     * 유효 범위:
     * - 최소값: 0 (음수 EMU는 비정상)
     * - 최대값: Long.MAX_VALUE (Long 격상 후 — 내부 좌표 시스템 한계)
     */
    @Throws(IllegalArgumentException::class)
    fun emuToPoint(emu: Long): Float {
        require(emu >= 0) {
            "EMU must be non-negative: $emu"
        }

        return emu.toFloat() / EMU_PER_PT.toFloat()
    }

    /**
     * EMU 를 가장 가까운 정수 포인트로 변환 — 정확히 .5 는 올림(half-up).
     *
     * Float 환산([emuToPoint])을 거치지 않는 정수 산식 `(emu + EMU_PER_PT / 2) / EMU_PER_PT` 라 .5 경계에서도
     * 결정적이다([EMU_PER_PT] = 12,700 은 짝수라 절반 6,350 이 정확하다). 정수 포인트만 받는 소비자(PDF 페이지 박스)가
     * 쓴다 — 환산 상수와 산식은 이 객체 하나에 두고 소비자는 손으로 나누지 않는다.
     *
     * @param emu EMU 값 (Long)
     * @return 반올림한 포인트 값 (Long)
     * @throws IllegalArgumentException emu가 음수인 경우
     *
     * 예시:
     * - emuToPointRounded(10_692_000) → 842 (A4 높이 841.8898 pt)
     * - emuToPointRounded(7_560_000) → 595 (A4 폭 595.2756 pt)
     * - emuToPointRounded(12_700 * 100 + 6_350) → 101 (정확히 100.5 pt — 올림)
     */
    @Throws(IllegalArgumentException::class)
    fun emuToPointRounded(emu: Long): Long {
        require(emu >= 0) {
            "EMU must be non-negative: $emu"
        }

        return (emu + EMU_PER_PT / 2) / EMU_PER_PT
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
     * @return EMU 값 (Long)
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
    fun cmToEMU(cm: Float): Long {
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

        return (cm * EMU_PER_CM).toLong()
    }

    /**
     * EMU를 센티미터로 변환
     *
     * EMU 값을 미터법 센티미터 단위로 변환합니다.
     *
     * 공식: cm = EMU / EMU_PER_CM
     *
     * @param emu EMU 값 (Long)
     * @return 센티미터 값 (Float)
     * @throws IllegalArgumentException emu가 음수인 경우
     *
     * 예시:
     * - emuToCm(914_400) → 2.54 cm (1 inch)
     * - emuToCm(360_000) → 1.0 cm
     *
     * 유효 범위:
     * - 최소값: 0 (음수 EMU는 비정상)
     * - 최대값: Long.MAX_VALUE (Long 격상 후 — 내부 좌표 시스템 한계)
     */
    @Throws(IllegalArgumentException::class)
    fun emuToCm(emu: Long): Float {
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
        val validDpi = CoordinateValidator.requireValidDPI(dpi, "dpi")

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
}
