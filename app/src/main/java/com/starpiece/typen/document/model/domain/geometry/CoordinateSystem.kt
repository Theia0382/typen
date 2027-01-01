package com.starpiece.typen.document.model.domain.geometry
import kotlin.math.abs

/**
 * 좌표 시스템 변환 유틸리티
 *
 * EMU (English Metric Unit)와 다른 단위 간 변환을 담당합니다.
 * ISO/IEC 29500 (Office Open XML) 표준에서 정의한 좌표 단위 시스템을 따릅니다.
 *
 * 기본 변환 함수:
 * - 픽셀 ↔ EMU
 * - 포인트 → EMU (음수 거부 · 버림 / 부호 있는 대칭 반올림)
 * - EMU → 정수 포인트
 * - 포인트 → 픽셀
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
    // - 변경 시 영향: 모든 EMU ↔ 단위 변환 + .typen 시각 결과 + PDF Export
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
     * Kotlin `const val` 의 컴파일 타임 산술 평가 정책상 `EMU_PER_CM / 10` 표현이
     * 다른 `const val Int` 정의에 사용 가능하며, 본 const 는 그 산출값을 명시한다.
     *
     * # 정책 (단일 변경점)
     *
     * - **하드코딩 금지**: `36_000` 또는 `36000` 직접 사용 금지.
     * - 표준 변경 시 [EMU_PER_CM] 만 수정하면 본 const 도 자동 sync.
     * - 변경 시 영향: PageSettings UI 마진 mm 표시 + .typen 직렬화 호환성.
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
     * 포인트 → EMU 환산은 이 값을 거치지 않고 [EMU_PER_PT] 를 직접 씁니다.
     *
     * 예: 14 points 폰트 크기 = 14/72 inch = 약 4.94mm
     *
     * 용도:
     * - 폰트 크기를 픽셀로 변환 시 표준 기준값
     * - 포인트 → 픽셀 환산([pointToPixel])의 기준값
     */
    const val POINTS_PER_INCH = 72f

    /**
     * 기본 DPI (Android `mdpi` bucket 기준값)
     *
     * Android `DisplayMetrics.DENSITY_MEDIUM` (= 160) 을 Float 로 표현한 mdpi DPI 값의 정의다. 화면 래스터 DPI 등식
     * (`density × 160`)은 이 값을 `ScreenDensity.DEFAULT_DENSITY_DPI` 라는 이름으로 재export 해 쓴다.
     * 환산 함수의 기본 인자가 아니다 — [pixelToEMU] · [emuToPixel] · [pointToPixel] 은 dpi 를 항상 명시적으로 받는다.
     *
     * # ScreenDensity 와의 관계
     *
     * - **본 const ([CoordinateSystem.DEFAULT_DPI])**: mdpi 기준 DPI 값의 정의
     * - **`ScreenDensity.DEFAULT_DENSITY_DPI`**: density × dpi 등식 (`density × 160 = dpi`) 의 분모 의미
     *
     * 두 const 는 동일 값 (160f) 을 공유하지만 의미 분담이 다르며, `ScreenDensity.DEFAULT_DENSITY_DPI`
     * 가 본 const 를 직접 재export 함으로써 SSoT 단일 진실을 보장한다 (한쪽 변경 시 자동 동기화).
     *
     * # 정책 (단일 변경점)
     *
     * - **하드코딩 금지**: `160f` 또는 `160.0f` 직접 사용 금지. 본 const 또는 `ScreenDensity` 헬퍼 사용.
     * - 변경 시 영향: density 등식(화면 래스터 DPI) + 화면 렌더링 시각 결과.
     *   PDF Export / Library 썸네일의 래스터 DPI(`PdfFormat.RASTER_DPI` · `CanvasThumbnailGenerator.THUMBNAIL_DPI` — 둘 다
     *   72f, 값만 같고 독립 상수)는 본 const 에서 파생되지 않는다.
     * - 본 const 는 어디까지나 **래스터** DPI 의 기준값이다. 텍스트 줄바꿈 측정 격자는 이 값과
     *   완전히 별개인 정준 DPI 상수(`CanonicalLayoutDpi.DPI`,
     *   72f 고정, 측정 풀 전용)를 쓴다 — 두 상수는 매체·density 변경에도 서로 영향을 주지 않는다.
     *
     * **단위**: dpi (dots per inch)
     */
    const val DEFAULT_DPI: Float = 160f


    /**
     * 픽셀을 EMU로 변환
     *
     * 픽셀 값을 EMU 값으로 환산합니다 — 좌표 공간을 바꾸지 않는 스칼라 · 길이 환산이라
     * content px → global EMU, page-local px → page-local EMU, 길이 어디에나 쓰고 원점 가산은 호출자 몫입니다.
     *
     * **변환 공식**: `EMU = pixel × (EMU_PER_INCH / DPI)`
     * - EMU_PER_INCH = 914,400 (ISO/IEC 29500 표준)
     *
     * **입력 검증**:
     * - pixel 검증: NaN, Infinite 거부 (이 함수의 인라인 require — 상한 없음, [requireValidDPI] 미경유)
     * - DPI 검증: NaN, Infinite, 유효 범위(72~800) 검증 (PDF 표준 72 허용 — [requireValidDPI])
     * - DPI=0 방지
     *
     * @param pixel 픽셀 값 (Float)
     * @param dpi 그 픽셀 값의 DPI — 매체 래스터 DPI(화면 density × 160 · PDF · 썸네일 72), 텍스트 측정의 정준 DPI(72),
     *   이미지 원본 크기 DPI(96)
     * @return EMU 값 (Long)
     * @throws IllegalArgumentException 다음의 경우 예외 발생:
     * - pixel이 NaN 또는 Infinite인 경우
     * - dpi가 NaN, Infinite이거나 유효 범위(72~800) 밖인 경우
     *
     * @see requireValidDPI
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
     */
    @Throws(IllegalArgumentException::class)
    fun pixelToEMU(pixel: Float, dpi: Float): Long {
        // Content-space 좌표는 screen dimension을 초과할 수 있으므로 NaN/Infinite만 검증
        require(!pixel.isNaN()) { "pixel must not be NaN" }
        require(!pixel.isInfinite()) { "pixel must not be Infinite" }
        val validDpi = requireValidDPI(dpi, "dpi")

        // 변환 공식 적용
        val emuPerPixel = EMU_PER_INCH.toFloat() / validDpi
        val emu = pixel * emuPerPixel

        // Long으로 변환 (버림)
        return emu.toLong()
    }

    /**
     * EMU를 픽셀로 변환
     *
     * EMU 값을 픽셀 값으로 환산합니다 — 좌표 공간을 바꾸지 않는 스칼라 · 길이 환산이라
     * 위치와 길이 어디에나 쓰고 원점 가산은 호출자 몫입니다.
     *
     * 공식: pixel = EMU × (DPI / EMU_PER_INCH)
     *
     * @param emu EMU 값 (Long)
     * @param dpi 결과 픽셀의 DPI — 매체 래스터 DPI(화면 density × 160 · PDF · 썸네일 72) 또는 텍스트 측정의 정준 DPI(72)
     * @return 픽셀 값 (Float)
     * @throws IllegalArgumentException dpi가 NaN, Infinite이거나 유효 범위(72~800) 밖인 경우
     *
     * 예시:
     * - emuToPixel(285_750, 320f) → 100.0 px
     * - emuToPixel(285_750, 160f) → 50.0 px
     */
    fun emuToPixel(emu: Long, dpi: Float): Float {
        // DPI 유효성 검증
        val validDpi = requireValidDPI(dpi, "dpi")

        // 변환 공식 적용
        val pixelPerEMU = validDpi / EMU_PER_INCH.toFloat()
        return emu.toFloat() * pixelPerEMU
    }

    /**
     * 포인트를 EMU로 변환
     *
     * 타이포그래피 포인트 단위 길이를 EMU로 변환합니다.
     * 획 반폭 · 지우개 반경, 기본 줄 높이 등의 계산에 사용됩니다.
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
     * - 최소값: 0.0 (음수 길이는 비정상)
     * - 최대값: 10000.0 (실무 범위: 6~144pt, 여유 확보)
     */
    @Throws(IllegalArgumentException::class)
    fun pointToEMU(point: Float): Long {
        // NaN 은 모든 비교가 거짓이고 ±∞ 는 범위 검사에 먼저 걸리므로 특수 값 검사를 앞에 둔다
        require(!point.isNaN()) {
            "Point must not be NaN"
        }
        require(!point.isInfinite()) {
            "Point must not be Infinite"
        }
        require(point >= 0f) {
            "Point must be non-negative: $point"
        }
        require(point <= 10000f) {
            "Point value too large (max 10000): $point"
        }

        return (point * EMU_PER_PT).toLong()
    }

    /**
     * 부호 있는 포인트를 가장 가까운 EMU 로 반올림 변환 — 정확히 .5 는 0 에서 먼 쪽(대칭)으로 간다.
     *
     * 수식 조판 결과처럼 baseline 기준 음수 위치를 담는 값에 쓴다. [pointToEMU] 는 음수를 거부하고 버림이라 쓸 수 없다 —
     * 두 함수는 정의역 · 반올림이 다른 별개 계약이고 [EMU_PER_PT] 하나를 공유한다. 대칭이라 같은 크기의 위 · 아래 위치가
     * 반올림으로 어긋나지 않는다(`f(-p) == -f(p)`).
     *
     * @param point 포인트 값 (음수 허용)
     * @return 반올림한 EMU 값
     * @throws IllegalArgumentException point 가 NaN · 무한이거나 절댓값이 10000 보다 큰 경우
     *
     * 예시:
     * - pointToEMURounded(6.292) → 79,908 (79,908.4)
     * - pointToEMURounded(-0.528) → -6,706 (-6,705.6)
     */
    @Throws(IllegalArgumentException::class)
    fun pointToEMURounded(point: Double): Long {
        require(!point.isNaN()) {
            "Point must not be NaN"
        }
        require(!point.isInfinite()) {
            "Point must not be Infinite"
        }
        require(abs(point) <= 10000.0) {
            "Point value too large (max |10000|): $point"
        }

        val magnitude = Math.round(abs(point) * EMU_PER_PT)
        return if (point < 0) -magnitude else magnitude
    }

    /**
     * EMU 를 가장 가까운 정수 포인트로 변환 — 정확히 .5 는 올림(half-up).
     *
     * Float 나눗셈을 거치지 않는 정수 산식 `(emu + EMU_PER_PT / 2) / EMU_PER_PT` 라 .5 경계에서도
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
     * 포인트를 픽셀로 변환합니다.
     *
     * 타이포그래피 포인트 단위 길이(획 · 선 · 강조 띠 두께, 화살촉 길이 등)를 매체 픽셀 단위로 변환합니다.
     *
     * 공식: pixel = points × (DPI / POINTS_PER_INCH)
     *
     * @param points 포인트 단위 값 (예: 14.0 for 14pt)
     * @param dpi 매체 래스터 DPI (화면 density × 160 · PDF · 썸네일 72)
     * @return 픽셀 단위 값 (Float)
     * @throws IllegalArgumentException dpi가 NaN, Infinite이거나 유효 범위(72~800) 밖인 경우
     *
     * 예시:
     * - pointToPixel(14f, 160f) → 31.11 px
     * - pointToPixel(14f, 320f) → 62.22 px (고밀도 화면)
     * - pointToPixel(12f, 160f) → 26.67 px
     *
     * 변환 체인:
     * 1. points → inches: points / POINTS_PER_INCH
     * 2. inches → pixels: inches × dpi
     * 결합: pixels = points × (dpi / POINTS_PER_INCH)
     */
    fun pointToPixel(points: Float, dpi: Float): Float {
        // DPI 유효성 검증
        val validDpi = requireValidDPI(dpi, "dpi")

        // 변환 공식 적용
        return points * validDpi / POINTS_PER_INCH
    }

    /*
     * 좌표 환산 입력의 DPI 검증.
     *
     * DPI 를 받는 환산(EMU ↔ px · pt → px — [emuToPixel] · [pixelToEMU] · [pointToPixel])이 받는 DPI 가 유효한 값인지 검사한다 — DPI 가 0 · NaN · 무한이면
     * 환산이 무한대나 NaN 을 내므로 환산 진입에서 거부한다.
     *
     * 좌표 값 자체(EMU · px)의 부호나 크기는 검사하지 않는다 — page-local EMU 는 owner page 왼쪽 · 위로
     * 돌출한 element 에서 음수가 정상이고, page 크기의 상한은 domain 이 강제하지 않는다.
     */

    /**
     * DPI 최소값
     *
     * Dots Per Inch 의 최소 허용값입니다.
     *
     * **근거**:
     * - PDF 표준 (ISO 32000-1 / 32000-2): 1 point = 1/72 inch → 72 DPI
     *   (`PdfFormat.RASTER_DPI`)
     * - 실무 범위 (화면 디스플레이): 120 DPI (구형 태블릿) ~ 640 DPI (프리미엄)
     * - 안전 최소값: 72 DPI (PDF 표준 + DPI=0 방어 유지)
     *
     * **의미**: 72 DPI 미만의 DPI 는 비정상적인 값으로 간주합니다. 화면 렌더링 경로와,
     * 72 를 하한 경계값으로 그대로 쓰는 매체들(PDF Export, Library 썸네일 등 — 각자 독립 상수
     * `PdfFormat.RASTER_DPI` · `CanvasThumbnailGenerator.THUMBNAIL_DPI` 소유)이 모두 단일 검증 경계를 공유합니다.
     * 화면 디스플레이 DPI 는 항상 100 DPI 이상이므로 화면 경로에는 영향 없음 (안전 마진 유지).
     *
     * @see requireValidDPI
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

    /**
     * DPI 검증
     *
     * 환산이 받는 DPI(Dots Per Inch)가 유효한지 검증합니다 — 매체 래스터 DPI · 텍스트 측정 정준 DPI 등 출처를 가리지 않는다.
     * NaN, Infinite, 유효 범위 밖의 DPI 값을 거부합니다.
     *
     * **검증 항목**:
     * - ✅ NaN 거부 (항상)
     * - ✅ Infinite 거부 (항상)
     * - ✅ MIN_DPI (72) 미만 거부 (항상) — PDF 표준 72 허용
     * - ✅ MAX_DPI (800) 초과 거부 (항상)
     *
     * **DPI=0 버그 사례**: DPI가 0이 되어 pixelToEMU() 계산 시 Infinity 발생.
     * 이 함수는 이러한 근본 원인을 조기에 차단합니다.
     *
     * @param dpi 검증할 DPI 값
     * @param name 파라미터 이름 (에러 메시지용)
     * @return 검증된 DPI 값 (입력과 동일)
     * @throws IllegalArgumentException dpi가 NaN, Infinite이거나 유효 범위(72~800) 밖인 경우
     *
     * @see MIN_DPI
     * @see MAX_DPI
     *
     * **사용 예**:
     * ```kotlin
     * fun emuToPixel(emu: Long, dpi: Float): Float {
     *     val validDpi = requireValidDPI(dpi, "dpi")
     *     // 이제 dpi는 72~800 범위임이 보장됨
     *     return emu.toFloat() * (validDpi / EMU_PER_INCH.toFloat())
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
}
