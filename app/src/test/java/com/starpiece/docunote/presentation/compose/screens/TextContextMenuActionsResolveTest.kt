package com.starpiece.docunote.presentation.compose.screens

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import org.junit.Test

/**
 * T-P6 — [resolveTextContextMenuActions] / [isTextContextMenuActionEnabled] 리터럴 오라클.
 *
 * D6 확정 변형(붙여넣기 항목을 언제나 노출하고 클립보드 부재 시 비활성화만 한다)에 따라, 항목
 * 목록은 클립보드 상태(`canPaste`)와 무관하게 고정이고 활성 여부만 별도 함수가 산출한다 —
 * Planning 원안(D6=B, 클립보드 부재 시 항목 자체를 제거)의 4-스칼라 테이블은 이 확정 변형으로
 * 대체됐다.
 */
class TextContextMenuActionsResolveTest {

    @Test
    fun `Selection kind always exposes Copy and Paste regardless of canPaste`() {
        assertThat(resolveTextContextMenuActions(TextContextMenuRequest.Selection))
            .containsExactly(TextContextMenuAction.Copy, TextContextMenuAction.Paste)
            .inOrder()
    }

    @Test
    fun `Caret kind always exposes Paste alone regardless of canPaste`() {
        assertThat(resolveTextContextMenuActions(TextContextMenuRequest.Caret))
            .containsExactly(TextContextMenuAction.Paste)
    }

    @Test
    fun `Copy is always enabled`() {
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Copy, canPaste = true)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Copy, canPaste = false)).isTrue()
    }

    @Test
    fun `Paste enabled state mirrors canPaste`() {
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Paste, canPaste = true)).isTrue()
        assertThat(isTextContextMenuActionEnabled(TextContextMenuAction.Paste, canPaste = false)).isFalse()
    }
}
