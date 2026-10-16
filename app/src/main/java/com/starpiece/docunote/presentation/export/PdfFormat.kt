package com.starpiece.docunote.presentation.export

import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * PDF 파일 형식 상수 정의.
 *
 * Docunote 의 PDF Export 결과물에 대한 식별자, MIME 타입, EMU↔point 변환 함수를
 * 정의합니다. PDF 는 단방향 출력 (Presentation 매체 — 화면 렌더링과 동질) 이므로
 * `presentation/export/` 에 배치합니다. `.dnote` 의
 * [com.starpiece.docunote.data.serializer.dnote.DnoteFormat] 은 양방향 (read + write —
 * 외부 데이터 소스) 이므로 위치 비대칭은 본질 차이로 정당화됩니다.
 *
 * 본 object 는 상수 + 변환 함수만 보유하며, PDF 직렬화 로직은
 * [PdfExporterImpl] 가 담당합니다 (SRP).
 *
 * # 참고 사양
 *
 * - **PDF 표준**: ISO 32000-1 (PDF 1.7) / ISO 32000-2 (PDF 2.0). 1 point = 1/72 inch.
 * - **EMU 표준**: ISO/IEC 29500 (Office Open XML). 1 inch = 914,400 EMU.
 * - **변환 비율**: 1 point = 12,700 EMU ([CoordinateSystem.EMU_PER_PT]).
 *
 * @see PdfExporterImpl
 * @see com.starpiece.docunote.data.serializer.dnote.DnoteFormat
 */
object PdfFormat {

    // ─────────── 파일 확장자 ───────────

    /** 확장자 (dot 제외): "pdf" */
    const val EXTENSION: String = "pdf"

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
     * 측정 격자는 이 값에서 파생하지 않는다 — 측정 정준 DPI([com.starpiece.docunote.presentation.layout.CanonicalLayoutDpi.DPI])
     * 와 썸네일 래스터 DPI 는 값만 같은 별개 권위다.
     */
    const val RASTER_DPI: Float = 72f

    // ─────────── 단위 변환 ───────────

    /**
     * EMU → PDF point 변환.
     *
     * PDF 좌표계는 1 point = 1/72 inch 표준을 사용합니다.
     * - 1 inch = 914,400 EMU ([CoordinateSystem.EMU_PER_INCH])
     * - 1 point = 12,700 EMU ([CoordinateSystem.EMU_PER_PT])
     *
     * # 변환 정확도
     *
     * Int 나눗셈 (버림). EMU 가 12,700 의 배수가 아니면 1 point 미만이 잘려 PDF 페이지
     * 박스가 그만큼 작아진다. A4 는 가로 7,560,000 EMU = 595.28 pt → 595 pt(0.28 pt ≈
     * 0.1 mm 손실), 세로 10,692,000 EMU = 841.89 pt → 841 pt(0.89 pt ≈ 0.31 mm 손실)다.
     *
     * # 예시
     *
     * ```kotlin
     * // A4 페이지 크기 (ISO 216)
     * PdfFormat.emuToPoint(7_560_000)  // = 595 (210 mm 가로)
     * PdfFormat.emuToPoint(10_692_000) // = 841 (297 mm 세로)
     *
     * // A5 페이지 크기 (ISO 216)
     * PdfFormat.emuToPoint(5_328_000)  // = 419 (148 mm 가로)
     * PdfFormat.emuToPoint(7_560_000)  // = 595 (210 mm 세로)
     * ```
     *
     * @param emu EMU 값 (Int)
     * @return PDF point 값 (Int, 버림)
     */
    fun emuToPoint(emu: Int): Int = emu / CoordinateSystem.EMU_PER_PT
}
