package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * Editor 의 현재 cursor 위치 — `(paragraphId, charOffset)` 2-tuple.
 *
 * - [paragraphId] 는 유일한 SSoT 식별자입니다 (ADR-0031 규정 1). 페이지 정체는 cursor 가
 *   보유하지 않으며, 필요한 소비자가 소비 시점에 산출합니다 (ADR-0031 규정 3, ADR-0037) —
 *   소유 PermanentPage 는 [com.starpiece.docunote.domain.document.model.Document.findOwningPermanentPage],
 *   표시 페이지는 `LayoutEngine.resolveCaretPosition` 이 권위입니다.
 * - [paragraphId] 는 격상(promote) 시작 경계 split 에서 재발급될 수 있으며, 그 경우
 *   promote 반환 표면의 splitMappings 로 Editor 가 재매핑합니다 (`PromotionResult`).
 * - [charOffset] 은 paragraph 안 0-based char 인덱스 입니다. paragraph 의 모든 [Run.text]
 *   를 concat 한 문자열의 인덱스로 정의되며, Run 경계와는 무관합니다. reflow 영향이 0
 *   입니다 (paragraph 내부 char 자체는 reflow 가 변경하지 않음).
 *
 * **불변식**:
 * - I-CUR1: [charOffset] 은 0 이상 — `init` 블록에서 검증.
 * - I-CUR2: [charOffset] <= paragraph 의 char 길이 — paragraph 길이 검증은 모델 변경 시점에
 *   호출자 책임.
 *
 * @property paragraphId cursor 가 위치한 paragraph 의 [ParagraphId] (유일 SSoT 식별자).
 * @property charOffset paragraph 안 0-based char 인덱스. Run 경계 무관.
 *
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor Spec</a>
 * @see <a href="/Docs/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a> —
 *   paragraphId 권위·소비 시점 산출 규약의 정본.
 * @see <a href="/Docs/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약">ADR-0037</a> —
 *   pageId 필드 소거와 소비 시점 산출 계약의 정본.
 */
data class Cursor(
    val paragraphId: ParagraphId,
    val charOffset: Int
) {
    init {
        require(charOffset >= 0) { "charOffset must be non-negative, was $charOffset" }
    }
}
