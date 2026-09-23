package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat

/**
 * 삽입 · 재입력의 base 서식을 산출하는 순수 함수 모음 — 선택 대체 프롤로그
 * (editor Spec §4.1.4 참조), collapsed pending format 소비, 선택 중 새 페이지 첫 문단의 서식 원천
 * (참고: editor Spec §20.3) 세 소비처가 공유하는 base 산식 유일 소유자.
 *
 * `SelectionText` / `PageTextSelection` 과 같은 위치 · 가시성(`internal object`) — Domain
 * Layer 순수성 유지(`android.*` 의존 0), [Document] 모델만 읽는다.
 *
 * editor Spec §4.1.4.
 */
internal object SelectionFormat {

    /**
     * [selection] 의 삽입 base 서식.
     *
     * - **collapsed**: F(커서 문단, [Cursor.charOffset]) — [findRunAtOffset] 의 경계 규약(직전
     *   Run)을 그대로 따른다(editor Spec §20.2 승계 기준).
     * - **비-collapsed**: Document 순서로 정렬한 start 문단에서 `start.charOffset` 이 속하는
     *   **길이 > 0 인 첫 Run**(선택 첫 문자를 포함하는 Run — 전방 경계)의 format. 시작 문단에
     *   그 offset 이후 문자가 없으면(빈 문단 · 문단 끝에서 시작하는 다단락 선택)
     *   F(start 문단, start.charOffset) 로 폴백한다(zero-length carrier 포함) — 경계에서 앞
     *   Run(평문)이 아니라 선택이 실제로 덮는 첫 문자의 서식을 낸다.
     * - start 문단이 어느 PermanentPage 에도 해상되지 않으면 `null`.
     *
     * 비-collapsed 갈래는 반드시 **삭제 전** Document 에서 호출해야 한다 — 삭제 후 접합
     * 문단에서 F(joinPoint) 를 취하면 head 좌측 조각(선택 앞 문자)의 서식이 되어 값이
     * 달라진다.
     */
    fun insertionBase(document: Document, selection: Selection): TextFormat? {
        val point = if (selection.isCollapsed) {
            selection.anchor
        } else {
            orderSelectionByDocumentPosition(document, selection).start
        }
        val (owner, index) = document.findOwningPermanentPage(point.paragraphId) ?: return null
        val paragraph = owner.flow.paragraphs[index]
        if (selection.isCollapsed) return paragraph.findRunAtOffset(point.charOffset)?.format
        return paragraph.forwardRunAt(point.charOffset)?.format
            ?: paragraph.findRunAtOffset(point.charOffset)?.format
    }

    /**
     * [charOffset] 을 **포함하는**(경계에서는 다음 Run, zero-length carrier 는 건너뜀) 첫
     * [Run].
     *
     * [findRunAtOffset] 이 경계에서 직전 Run 을 돌리는 것과 달리, 본 함수는 그 위치에서
     * 시작하거나 그 위치를 내부에 담은 길이 > 0 인 Run 을 찾는다 — 선택 첫 문자의 소유 Run
     * 은 항상 전방이다. 해당 위치 이후 실 문자가 없으면(문단 끝 · 전량 carrier) `null`.
     */
    private fun Paragraph.forwardRunAt(charOffset: Int): Run? {
        var cumulative = 0
        for (run in runs) {
            val runEnd = cumulative + run.text.length
            if (run.text.isNotEmpty() && charOffset in cumulative until runEnd) return run
            cumulative = runEnd
        }
        return null
    }
}
