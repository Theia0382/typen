package com.starpiece.typen.presentation.export

import com.starpiece.typen.document.model.domain.geometry.CoordinateSystem

/**
 * PDF 파일 형식 상수 정의.
 *
 * Typen 의 PDF Export 결과물에 대한 식별자, MIME 타입, 래스터 DPI, 페이지 박스 환산을
 * 정의합니다. PDF 는 단방향 출력 (Presentation 매체 — 화면 렌더링과 동질) 이므로
 * `presentation/export/` 에 배치합니다. `.typen` 의
 * [com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat] 은 양방향 (read + write —
 * 외부 데이터 소스) 이므로 위치 비대칭은 본질 차이로 정당화됩니다.
 *
 * 본 object 는 상수 + 페이지 박스 정책만 보유하며, PDF 직렬화 로직은
 * [PdfExporterImpl] 가 담당합니다 (SRP).
 *
 * # 참고 사양
 *
 * - **PDF 표준**: ISO 32000-1 (PDF 1.7) / ISO 32000-2 (PDF 2.0). 1 point = 1/72 inch.
 * - **EMU 표준**: ISO/IEC 29500 (Office Open XML). 1 inch = 914,400 EMU.
 * - **변환 비율**: 1 point = 12,700 EMU ([CoordinateSystem.EMU_PER_PT]).
 *
 * @see PdfExporterImpl
 * @see com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
 */
object PdfFormat {

    // ─────────── 파일 확장자 ───────────

    /** 확장자 (dot 포함): ".pdf" — PDF 내보내기의 제안 파일명 접미(Editor · Library 진입점) */
    const val EXTENSION_WITH_DOT: String = ".pdf"

    // ─────────── MIME 타입 ───────────

    /**
     * PDF 파일의 표준 MIME 타입.
     *
     * RFC 3778 (`application/pdf`) — Adobe / ISO 32000 표준.
     * SAF `ActivityResultContracts.CreateDocument` 의 contract MIME 으로 사용됩니다.
     */
    const val MIME_TYPE: String = "application/pdf"

    // ─────────── 래스터 DPI ───────────

    /**
     * PDF 매체의 래스터 DPI = 72f — PDF 좌표계는 1 point = 1/72 inch 라, EMU → 매체 단위 환산을 72 dpi 로 하면 매체 단위가 곧
     * point 다.
     *
     * [PdfExporterImpl] 이 이 값을 렌더 매체 문맥의 dpi 에 싣고, 렌더러는 그 dpi 로 좌표 · 두께 · 글자 크기를 환산한다. 텍스트
     * 측정 격자는 이 값에서 파생하지 않는다 — 측정 정준 DPI([com.starpiece.typen.typography.adapter.android.CanonicalLayoutDpi.DPI])
     * 와 썸네일 래스터 DPI 는 값만 같은 별개 권위다.
     */
    const val RASTER_DPI: Float = 72f

    // ─────────── 페이지 박스 ───────────

    /**
     * 실효 치수(EMU) 한 변 → PDF 페이지 박스의 정수 point.
     *
     * `android.graphics.pdf.PdfDocument.PageInfo.Builder` 는 페이지 폭 · 높이를 정수 point 로만 받으므로 실효 치수를
     * 정수로 맞춰야 한다. 그 정책은 **가장 가까운 정수(정확히 .5 는 올림)** 다 — 환산과 반올림 산식은
     * [CoordinateSystem.emuToPointRounded] 에 위임하고 여기서는 손으로 나누지 않는다.
     *
     * 렌더는 같은 치수를 72 dpi 실수로 환산해 그리므로 박스와 렌더 extent 는 한 변에서 0.5 pt 이하로 어긋날 수 있다 —
     * 소수부가 0.5 미만인 변은 그만큼 박스 밖으로 잘리고(A4 폭 595.2756 → 595, 0.28 pt), 0.5 이상인 변은 박스가
     * (1 − 소수부)만큼 커져 아무것도 그려지지 않는 띠가 남는다(A4 높이 841.8898 → 842, 0.11 pt).
     *
     * ```kotlin
     * PdfFormat.pageBoxPoint(7_560_000)  // = 595 (A4 폭 210 mm)
     * PdfFormat.pageBoxPoint(10_692_000) // = 842 (A4 높이 297 mm)
     * PdfFormat.pageBoxPoint(5_328_000)  // = 420 (A5 폭 148 mm)
     * PdfFormat.pageBoxPoint(7_772_400)  // = 612 (Letter 폭 8.5 inch — 정수 point)
     * ```
     *
     * @param emu 페이지 실효 치수 한 변 (EMU, 0 이상)
     * @return 정수 point
     * @throws IllegalArgumentException [emu] 가 음수인 경우
     * @throws ArithmeticException 결과가 `Int` 를 넘는 경우(약 2.7 × 10¹³ EMU 이상 — 실재 용지 범위 밖). 잘린 박스를
     *   조용히 쓰지 않고 실패한다
     */
    fun pageBoxPoint(emu: Long): Int = Math.toIntExact(CoordinateSystem.emuToPointRounded(emu))
}
