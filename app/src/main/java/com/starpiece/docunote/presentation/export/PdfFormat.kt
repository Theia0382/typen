package com.starpiece.docunote.presentation.export

import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * PDF 파일 형식 상수 정의 (SSoT — DOCUNOTE-99 Stage 2).
 *
 * Docunote 의 PDF Export 결과물에 대한 식별자, MIME 타입, EMU↔point 변환 함수를
 * 정의합니다. PDF 는 단방향 출력 (Presentation 매체 — 화면 렌더링과 동질) 이므로
 * `presentation/export/` 에 배치합니다 (DOCUNOTE-147 D2). `.dnote` 의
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

    /** 확장자 (dot 포함): ".pdf" — SAF intent filter 등에서 사용 */
    const val EXTENSION_WITH_DOT: String = ".pdf"

    // ─────────── MIME 타입 ───────────

    /**
     * PDF 파일의 표준 MIME 타입.
     *
     * RFC 3778 (`application/pdf`) — Adobe / ISO 32000 표준.
     * SAF `ActivityResultContracts.CreateDocument` 의 contract MIME 으로 사용됩니다.
     */
    const val MIME_TYPE: String = "application/pdf"

    // ─────────── 단위 변환 (D8) ───────────

    /**
     * EMU → PDF point 변환.
     *
     * PDF 좌표계는 1 point = 1/72 inch 표준을 사용합니다.
     * - 1 inch = 914,400 EMU ([CoordinateSystem.EMU_PER_INCH])
     * - 1 point = 12,700 EMU ([CoordinateSystem.EMU_PER_PT])
     *
     * # 변환 정확도
     *
     * Int 나눗셈 (버림). EMU 가 12,700 의 배수가 아니면 1 point 미만 오차 발생.
     * 일반적인 페이지 크기 (A4 = 7,560,000 EMU = 595.27... pt) 는 정수 변환 시
     * 595 pt 로 처리되며, 0.27 pt (≈ 0.1 mm) 오차는 시각적으로 무시 가능합니다.
     *
     * # 예시
     *
     * ```kotlin
     * // A4 페이지 크기 (ISO 216, DOCUNOTE-99 Stage 1 보정 결과)
     * PdfFormat.emuToPoint(7_560_000)  // = 595 (210 mm 가로)
     * PdfFormat.emuToPoint(10_692_000) // = 842 (297 mm 세로)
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
