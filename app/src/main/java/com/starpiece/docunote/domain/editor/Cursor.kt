package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.model.CursorAffinity

/**
 * Editor 의 현재 cursor 위치 — 논리 위치 `(paragraphId, charOffset)` 2-tuple 에 시각 축
 * [affinity] 1 비트를 더한 값입니다.
 *
 * - [paragraphId] 는 유일한 SSoT 식별자입니다 (ADR-0031 규정 1). 페이지 정체는 cursor 가
 *   보유하지 않으며, 필요한 소비자가 소비 시점에 산출합니다 (ADR-0031 규정 3, ADR-0037) —
 *   소유 PermanentPage 는 [com.starpiece.docunote.domain.document.findOwningPermanentPage],
 *   표시 페이지는 `LayoutEngine.resolveCaretPosition` 이 권위입니다.
 * - [paragraphId] 는 격상(promote) 시작 경계 split 에서 재발급될 수 있으며, 그 경우
 *   promote 반환 표면의 splitMappings 로 Editor 가 재매핑합니다 (`PromotionResult`).
 * - [charOffset] 은 paragraph 안 0-based char 인덱스 입니다. paragraph 의 모든 [Run.text]
 *   를 concat 한 문자열의 인덱스로 정의되며, Run 경계와는 무관합니다. reflow 영향이 0
 *   입니다 (paragraph 내부 char 자체는 reflow 가 변경하지 않음).
 * - [affinity] 는 wrap 경계·페이지 fit 경계 offset 에서 caret 을 앞 줄 끝(Upstream)과 다음 줄
 *   시작(Downstream) 중 어디에 그릴지를 정하는 시각 축입니다 — 세션 안에서만 의미를
 *   갖는 힌트이며 `.dnote` 로 영속되지 않습니다(재열기 시 Downstream 으로 되돌아갑니다).
 *
 * **불변식**:
 * - I-CUR1: [charOffset] 은 0 이상 — `init` 블록에서 검증.
 * - I-CUR2: [charOffset] <= paragraph 의 char 길이 — paragraph 길이 검증은 모델 변경 시점에
 *   호출자 책임.
 * - I-CUR3: [affinity] 는 힌트입니다. 유효성은 소비 질의(`LayoutEngine`)가 그 시점의 라인
 *   격자로 판정하며, 무효한 Upstream(그 offset 이 비말단 라인의 끝이 아닌 경우)은 Downstream
 *   과 같은 결과를 냅니다 — 재-layout 뒤에도 값을 그대로 들고 있어도 안전한
 *   이유입니다.
 *
 * @property paragraphId cursor 가 위치한 paragraph 의 [ParagraphId] (유일 SSoT 식별자).
 * @property charOffset paragraph 안 0-based char 인덱스. Run 경계 무관.
 * @property affinity wrap·페이지 fit 경계에서의 caret 시각 축. 기본값 [CursorAffinity.Downstream].
 *
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor Spec</a>
 * @see <a href="/Docs/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a> —
 *   paragraphId 권위·소비 시점 산출 규약의 정본.
 * @see <a href="/Docs/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약">ADR-0037</a> —
 *   pageId 필드 소거와 소비 시점 산출 계약의 정본.
 * @see <a href="/Docs/Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화">ADR-0106</a> —
 *   [affinity] 필드 신설과 값 동등 편입의 정본.
 */
data class Cursor(
    val paragraphId: ParagraphId,
    val charOffset: Int,
    val affinity: CursorAffinity = CursorAffinity.Downstream
) {
    init {
        require(charOffset >= 0) { "charOffset must be non-negative, was $charOffset" }
    }

    /**
     * [paragraphId] 와 [charOffset] 만으로 논리 위치 동등을 판정한다 — [affinity] 무감.
     *
     * caret 이 실제로 같은 자리에 그려지는지를 묻는 것이 아니라, 편집 명령이 겨냥하는
     * 문서 안 위치가 같은지를 묻는 소비자(IME 왕복 대조, 선택 영역 경계 대조)가 쓴다.
     */
    fun samePositionAs(other: Cursor): Boolean =
        paragraphId == other.paragraphId && charOffset == other.charOffset
}
