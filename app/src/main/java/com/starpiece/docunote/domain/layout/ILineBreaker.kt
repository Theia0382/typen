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
 * - EMU 좌표계 내에서 완결적으로 동작 (DPI 파라미터 불필요)
 *
 * @see com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
 */
interface ILineBreaker {
    /**
     * Paragraph의 줄 바꿈 레이아웃 계산
     *
     * Paragraph의 Run들을 순회하며 주어진 contentWidthEmu 내에서
     * 줄 바꿈 위치를 결정하고, 각 줄의 LineInfo를 생성한다.
     *
     * # 강제 1문자 line 의 `width` 계약
     *
     * `contentWidthEmu` 가 1 글자 advance 보다 좁아도 각 line 은 최소 1문자를 배치한다
     * (무한 루프 방지). 그 line 의 [com.starpiece.docunote.domain.layout.model.LineInfo.width]
     * 는 `contentWidthEmu` 를 넘을 수 있다 — 적중 게이트의 x 성분
     * ([com.starpiece.docunote.domain.layout.model.ParagraphLineLayout.maxLineWidth] 경유)
     * 이 이 값을 그대로 소비하므로 구현체는 이 값을 조용히 clamp 해서는 안 된다.
     *
     * @param paragraph 줄 바꿈할 Paragraph
     * @param contentWidthEmu 콘텐츠 영역 너비 (EMU, 여백 제외)
     * @return 줄 바꿈 결과 (ParagraphLineLayout)
     */
    fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout
}
