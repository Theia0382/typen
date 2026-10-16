package com.starpiece.docunote.domain.layout

/**
 * 좌표 환산 입력의 DPI 검증.
 *
 * EMU ↔ px 환산([CoordinateSystem.emuToPixel] · [CoordinateSystem.pixelToEMU] ·
 * [CoordinateSystem.pointsToPixels])이 받는 DPI 가 유효한 값인지 검사한다 — DPI 가 0 · NaN · 무한이면
 * 환산이 무한대나 NaN 을 내므로 환산 진입에서 거부한다.
 *
 * 좌표 값 자체(EMU · px)의 부호나 크기는 검사하지 않는다 — page-local EMU 는 owner page 왼쪽 · 위로
 * 돌출한 element 에서 음수가 정상이고, page 크기의 상한은 domain 이 강제하지 않는다.
 *
 * @see CoordinateSystem
 */
internal object CoordinateValidator {

    /**
     * DPI 최소값
     *
     * Dots Per Inch 의 최소 허용값입니다.
     *
     * **근거**:
     * - PDF 표준 (ISO 32000-1 / 32000-2): 1 point = 1/72 inch → 72 DPI
     *   ([com.starpiece.docunote.presentation.export.PdfFormat.RASTER_DPI])
     * - 실무 범위 (화면 디스플레이): 120 DPI (구형 태블릿) ~ 640 DPI (프리미엄)
     * - 안전 최소값: 72 DPI (PDF 표준 + DPI=0 방어 유지)
     *
     * **의미**: 72 DPI 미만의 DPI 는 비정상적인 값으로 간주합니다. 화면 렌더링 경로와,
     * 72 를 하한 경계값으로 그대로 쓰는 매체들(PDF Export, Library 썸네일 등 — 각자 독립 상수
     * `PdfFormat.RASTER_DPI` · `CanvasThumbnailGenerator.THUMBNAIL_DPI` 소유)이 모두 단일 검증 경계를 공유합니다.
     * 화면 디스플레이 DPI 는 항상 100 DPI 이상이므로 화면 경로에는 영향 없음 (안전 마진 유지).
     *
     * @see requireValidDPI
     * @see com.starpiece.docunote.presentation.export.PdfFormat.RASTER_DPI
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
     * DPI 검증 (강화 버전)
     *
     * 화면 DPI(Dots Per Inch)가 유효한지 검증합니다.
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
     * **Non-inline 함수**: 로직이 복잡하여 인라인 부적합, 대신 반환값을 제공하여 사용성 향상.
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
     *     val validDpi = CoordinateValidator.requireValidDPI(dpi, "dpi")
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
