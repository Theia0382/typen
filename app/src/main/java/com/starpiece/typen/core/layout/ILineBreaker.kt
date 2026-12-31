package com.starpiece.typen.core.layout

import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.layout.model.ParagraphLineLayout

/**
 * 줄 바꿈 인터페이스 (Domain Layer)
 *
 * Paragraph를 줄 단위로 분할하는 인터페이스.
 * 인터페이스는 Android 를 쓰지 않는 레이아웃(이 패키지)에 두고,
 * 구현([com.starpiece.typen.core.layout.engine.LineBreaker])은 레이아웃 안에 있고 글자 측정만 [ITextMeasurement] 로 받는다.
 *
 * 설계 원칙:
 * - Domain Layer에 위치하므로 Android Framework 의존성 없음
 * - Paragraph 전체를 전달: ParagraphFormat.lineSpacing, firstLineIndent 등
 *   Paragraph 레벨 서식을 참조해야 하므로
 * - 반환 타입 ParagraphLineLayout은 Domain Layer의 data class이므로
 *   Clean Architecture 위반 없음
 * - EMU 좌표계 내에서 완결적으로 동작 (DPI 파라미터 불필요)
 *
 * @see com.starpiece.typen.core.layout.model.ParagraphLineLayout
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
     * (무한 루프 방지). 그 line 의 [com.starpiece.typen.core.layout.model.LineInfo.width]
     * 는 `contentWidthEmu` 를 넘을 수 있다 — 적중 게이트의 텍스트 extent(줄 상자의 합집합)가
     * 이 값을 그대로 소비하므로 구현체는 이 값을 조용히 clamp 해서는 안 된다.
     *
     * # 줄 간격의 세로 배치 계약
     *
     * 줄 간격 배수로 늘어난 공간은 줄 박스 위쪽에 둔다 — 구현체는 그 크기를
     * [com.starpiece.typen.core.layout.model.LineInfo.leading] 에 싣고(줄 간격 1.0 이하이면 0),
     * [com.starpiece.typen.core.layout.model.LineInfo.baselineOffset] 을 그만큼 내린다. caret 질의는
     * 줄 top 에서 이 값을 건너뛴 자리부터 caret 을 세우므로, 채우지 않는 구현은 줄 간격이 늘어난 문단에서
     * caret 을 글자 위 빈 공간에 세운다.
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
