package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * Editor 의 현재 cursor 위치.
 *
 * Editor spec v0.3 §3.1:
 * cursor 는 `(PageId, ParagraphId, charOffset)` 의 3-tuple 식별자로 표현됩니다.
 *
 * - [paragraphId] 는 SSoT 식별자 입니다. paragraph 인스턴스 자체는 reflow / 격상에서 인스턴스
 *   동일성이 보존되며 PermanentPage / EphemeralPage 사이 이동만 발생하므로, [ParagraphId]
 *   동일성으로 cursor 를 안정적으로 추적할 수 있습니다.
 * - [pageId] 는 cursor 화면 매핑용 입니다. caret rendering 시 어느 Page 안에 그릴지 결정
 *   하는 데 사용되며, reflow / 격상 후 LayoutEngine 의 `resolveCaretPosition` 또는 Editor 의
 *   `relocateCursor` 로 재매핑됩니다.
 * - [charOffset] 은 paragraph 안 0-based char 인덱스 입니다. paragraph 의 모든 [Run.text]
 *   를 concat 한 문자열의 인덱스로 정의되며, Run 경계와는 무관합니다. reflow 영향이 0
 *   입니다 (paragraph 내부 char 자체는 reflow 가 변경하지 않음).
 *
 * **불변식**:
 * - I-CUR1: [charOffset] 은 0 이상 — `init` 블록에서 검증.
 * - I-CUR2: [charOffset] <= paragraph 의 char 길이 — paragraph 길이 검증은 모델 변경 시점에
 *   호출자 책임 (Editor 의 `relocateCursor` / `resolveCaretPosition` 호출 결과로 갱신).
 *
 * @property pageId cursor 가 화면상 표시되는 [PageId] (PermanentPage 또는 EphemeralPage).
 * @property paragraphId cursor 가 위치한 paragraph 의 [ParagraphId] (SSoT 식별자).
 * @property charOffset paragraph 안 0-based char 인덱스. Run 경계 무관.
 *
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §3.1</a>
 * @see <a href="/Docs/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a> —
 *   paragraphId 권위·pageId 파생 계약과 소비 시점 재해석 규약의 정본.
 */
data class Cursor(
    val pageId: PageId,
    val paragraphId: ParagraphId,
    val charOffset: Int
) {
    init {
        require(charOffset >= 0) { "charOffset must be non-negative, was $charOffset" }
    }
}
