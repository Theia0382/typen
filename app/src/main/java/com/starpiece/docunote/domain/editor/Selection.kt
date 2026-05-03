package com.starpiece.docunote.domain.editor

/**
 * Editor 의 현재 selection 영역.
 *
 * **표현 방식 (UDQ-2 = C)** — Editor spec v0.3 §3.2:
 * selection 은 두 [Cursor] (anchor / focus) 로 표현됩니다.
 * - [anchor] 는 selection 의 시작점 — 사용자 입력으로 selection 이 시작된 위치.
 * - [focus] 는 selection 의 끝점 — drag / Shift+방향키로 이동되는 활성 끝점.
 *
 * **isCollapsed 정의**:
 * `anchor.paragraphId == focus.paragraphId && anchor.charOffset == focus.charOffset` 이면 true
 * (이때 selection 은 단순 cursor 와 동치 — 시각적 selection rectangle 면적 0).
 *
 * **start / end 의미**:
 * paragraph 순서 / charOffset 순서로 앞서는 쪽이 [start], 뒤서는 쪽이 [end] 입니다.
 * 동일 paragraph 안 비교는 [start] / [end] 메서드가 직접 처리하지만, cross-paragraph
 * 비교는 Document 안 paragraph 순서 정보가 필요하므로 호출자 책임으로 위임됩니다
 * (Editor spec v0.3 §3.2 의 `start(document)` / `end(document)` 외부 helper 참조).
 *
 * 본 entity 의 [start] / [end] 메서드는 동일 paragraph 안 charOffset 비교만 안전 수행하며,
 * cross-paragraph 의 경우 anchor / focus 그대로 반환합니다 (호출자가 [Document] 인자를 받는
 * 외부 helper 로 정확한 정렬을 결정해야 함).
 *
 * @property anchor selection 의 시작점 [Cursor].
 * @property focus selection 의 끝점 [Cursor].
 *
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §3.2</a>
 */
data class Selection(
    val anchor: Cursor,
    val focus: Cursor
) {
    /**
     * selection 이 단순 cursor 와 동치인지 여부.
     *
     * `anchor.paragraphId == focus.paragraphId && anchor.charOffset == focus.charOffset` 이면 true.
     * 이때 시각적 selection rectangle 면적은 0 입니다.
     */
    val isCollapsed: Boolean
        get() = anchor.paragraphId == focus.paragraphId && anchor.charOffset == focus.charOffset

    /**
     * 동일 paragraph 안 charOffset 순서로 앞서는 [Cursor] 반환.
     *
     * **CRITICAL**: cross-paragraph 비교는 본 메서드의 책임이 아닙니다. anchor 와 focus 가
     * 다른 paragraph 에 있을 경우 [anchor] 를 그대로 반환하며, 정확한 paragraph 순서 정렬은
     * 호출자가 [com.starpiece.docunote.domain.document.model.Document] 의 paragraph 순서
     * 정보로 결정해야 합니다.
     *
     * @return 동일 paragraph 면 charOffset 작은 쪽 cursor, 다른 paragraph 면 [anchor].
     */
    fun start(): Cursor = if (anchor.paragraphId == focus.paragraphId) {
        if (anchor.charOffset <= focus.charOffset) anchor else focus
    } else {
        anchor
    }

    /**
     * 동일 paragraph 안 charOffset 순서로 뒤서는 [Cursor] 반환.
     *
     * cross-paragraph 비교는 본 메서드의 책임이 아닙니다 ([start] 와 동일 정책).
     *
     * @return 동일 paragraph 면 charOffset 큰 쪽 cursor, 다른 paragraph 면 [focus].
     */
    fun end(): Cursor = if (anchor.paragraphId == focus.paragraphId) {
        if (anchor.charOffset >= focus.charOffset) anchor else focus
    } else {
        focus
    }

    companion object {
        /**
         * 단일 [Cursor] 로부터 collapsed [Selection] 생성 (anchor == focus).
         *
         * @param cursor collapse 대상 cursor.
         * @return [isCollapsed] 가 true 인 [Selection] 인스턴스.
         */
        fun collapsed(cursor: Cursor): Selection = Selection(cursor, cursor)
    }
}
