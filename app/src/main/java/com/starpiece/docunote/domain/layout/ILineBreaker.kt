package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout

/**
 * 줄 바꿈 인터페이스 (Domain Layer)
 *
 * Paragraph를 줄 단위로 분할하는 인터페이스.
 * Clean Architecture DIP 준수: Domain Layer에 인터페이스 정의,
 * Presentation Layer에서 구현 (AndroidLineBreaker).
 *
 * 설계 원칙:
 * - Domain Layer에 위치하므로 Android Framework 의존성 없음
 * - Paragraph 전체를 전달: ParagraphFormat.lineSpacing, firstLineIndent 등
 *   Paragraph 레벨 서식을 참조해야 하므로
 * - 반환 타입 ParagraphLineLayout은 Domain Layer의 data class이므로
 *   Clean Architecture 위반 없음
 *
 * @see com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
 */
interface ILineBreaker {
    /**
     * Paragraph의 줄 바꿈 레이아웃 계산
     *
     * Paragraph의 Run들을 순회하며 주어진 contentWidth 내에서
     * 줄 바꿈 위치를 결정하고, 각 줄의 LineInfo를 생성한다.
     *
     * @param paragraph 줄 바꿈할 Paragraph
     * @param contentWidthEMU 콘텐츠 영역 너비 (EMU, 여백 제외)
     * @param dpi 화면 DPI (EMU-Pixel 변환용)
     * @return 줄 바꿈 결과 (ParagraphLineLayout)
     */
    fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEMU: Long,
        dpi: Float
    ): ParagraphLineLayout
}
