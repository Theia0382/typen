package com.starpiece.docunote.presentation.compose.screens

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import org.junit.Test

/**
 * T-P6 — [resolveTextContextMenuActions] / [isTextContextMenuActionEnabled] 리터럴 오라클.
 *
 * D6 확정 변형(붙여넣기 항목을 언제나 노출하고 클립보드 부재 시 비활성화만 한다)에 따라, 항목
 * 목록은 클립보드 상태(`canPaste`)와 무관하게 고정이고 활성 여부만 별도 함수가 산출한다 —
 * Planning 원안(D6=B, 클립보드 부재 시 항목 자체를 제거)의 4-스칼라 테이블은 이 확정 변형으로
 * 대체됐다.
 *
 * GATE-T — [resolveRenderedTextContextMenuRequest] 진리표 6행 전수(text ∈ {null, Selection,
 * Caret} × element ∈ {null, non-null}). 선택 element context menu 신호와의 표출 상호배제(editor
 * Spec §24.4 게이트 6번)를 Compose host 없이 직접 검증한다.
 */
class TextContextMenuActionsResolveTest {

    @Test
    fun `Selection kind exposes Cut, Copy, Paste, SelectAll, Delete in order regardless of canPaste`() {
        assertThat(resolveTextContextMenuActions(TextContextMenuRequest.Selection))
            .containsExactly(
                TextContextMenuAction.Cut,
                TextContextMenuAction.Copy,
                TextContextMenuAction.Paste,
                TextContextMenuAction.SelectAll,
                TextContextMenuAction.Delete
            )
            .inOrder()
    }

    @Test
    fun `Caret kind exposes Paste and SelectAll in order regardless of canPaste`() {
        assertThat(resolveTextContextMenuActions(TextContextMenuRequest.Caret))
            .containsExactly(TextContextMenuAction.Paste, TextContextMenuAction.SelectAll)
            .inOrder()
    }

    @Test
    fun `Cut is always enabled`() {
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Cut, canPaste = true, canSelectAll = true)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Cut, canPaste = false, canSelectAll = false)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Cut, canPaste = true, canSelectAll = false)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Cut, canPaste = false, canSelectAll = true)).isTrue()
    }

    @Test
    fun `Copy is always enabled`() {
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Copy, canPaste = true, canSelectAll = true)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Copy, canPaste = false, canSelectAll = false)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Copy, canPaste = true, canSelectAll = false)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Copy, canPaste = false, canSelectAll = true)).isTrue()
    }

    @Test
    fun `Paste enabled state mirrors canPaste`() {
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Paste, canPaste = true, canSelectAll = false)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Paste, canPaste = false, canSelectAll = false)).isFalse()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Paste, canPaste = true, canSelectAll = true)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Paste, canPaste = false, canSelectAll = true)).isFalse()
    }

    /**
     * SelectAll 활성 여부는 [canSelectAll] 을 그대로 반영하며 [canPaste] 와 독립된 축이다 — 다른
     * enabled 오라클([Paste enabled state mirrors canPaste])과 표기를 맞춰 두 축의 4조합을 전수
     * 확인한다.
     */
    @Test
    fun `SelectAll enabled state mirrors canSelectAll independently of canPaste`() {
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.SelectAll, canPaste = true, canSelectAll = true)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.SelectAll, canPaste = false, canSelectAll = false)).isFalse()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.SelectAll, canPaste = false, canSelectAll = true)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.SelectAll, canPaste = true, canSelectAll = false)).isFalse()
    }

    @Test
    fun `Delete is always enabled`() {
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Delete, canPaste = true, canSelectAll = true)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Delete, canPaste = false, canSelectAll = false)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Delete, canPaste = true, canSelectAll = false)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Delete, canPaste = false, canSelectAll = true)).isTrue()
    }

    /**
     * GATE-T 진리표 행 — `expected` 는 element 신호가 non-null 이면 항상 `null`, element 신호가
     * null 이면 `textRequest` 그대로다(Planning §2.4.1 진리표 정의를 그대로 리터럴화).
     */
    private data class Row(
        val label: String,
        val textRequest: TextContextMenuRequest?,
        val elementRequest: ContextMenuRequest?,
        val expected: TextContextMenuRequest?
    )

    @Test
    fun `resolveRenderedTextContextMenuRequest 진리표 6행 전수`() {
        val elementRequest = ContextMenuRequest(elementId = ElementId("elem-1"))
        val table = listOf(
            Row("text=null, element=null", null, null, null),
            Row(
                "text=Selection, element=null",
                TextContextMenuRequest.Selection,
                null,
                TextContextMenuRequest.Selection
            ),
            Row("text=Caret, element=null", TextContextMenuRequest.Caret, null, TextContextMenuRequest.Caret),
            Row("text=null, element=non-null", null, elementRequest, null),
            Row("text=Selection, element=non-null", TextContextMenuRequest.Selection, elementRequest, null),
            Row("text=Caret, element=non-null", TextContextMenuRequest.Caret, elementRequest, null)
        )

        for (row in table) {
            assertWithMessage(row.label)
                .that(resolveRenderedTextContextMenuRequest(row.textRequest, row.elementRequest))
                .isEqualTo(row.expected)
        }
    }
}
