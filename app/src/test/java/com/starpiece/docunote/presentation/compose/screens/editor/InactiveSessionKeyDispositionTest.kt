package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.editor.BareKeyRoute
import com.starpiece.docunote.presentation.compose.editor.ClipboardAction
import com.starpiece.docunote.presentation.compose.editor.CtrlShortcutAction
import com.starpiece.docunote.presentation.compose.editor.InactiveSessionKeyDisposition
import com.starpiece.docunote.presentation.compose.editor.PageNavRequest
import com.starpiece.docunote.presentation.compose.editor.resolveInactiveSessionKeyDisposition
import org.junit.Test

/**
 * 비활성 IME 세션에서 도달한 KeyDown 의 처분 판정 SSoT [resolveInactiveSessionKeyDisposition]
 * 단위 테스트(editor Spec §18.8, DOCUNOTE-254 D4·P6·P23) — [CtrlShortcutAction]/[BareKeyRoute]
 * 라우팅 결과(이미 산출된 값)를 입력으로 받아 커서 비의존 5종(Undo/Redo/PageNavigate/
 * JumpFirstPage/JumpLastPage)은 [InactiveSessionKeyDisposition.Delegate], 커서 의존 키
 * (Handle/Clipboard/Cut/Copy/Paste/SelectAll)는 [InactiveSessionKeyDisposition.Swallow], 그 외
 * (Consume/PassThrough)는 [InactiveSessionKeyDisposition.Untouched] 로 분류하는 표를 전수
 * 검증한다. production 이 실제로 호출하는 함수를 직접 검증한다(forward replica 가 아니다).
 */
class InactiveSessionKeyDispositionTest : BaseTest() {

    // ================================================================================
    // ctrl != null — CtrlShortcutAction 라우팅 결과 전수
    // ================================================================================

    @Test
    fun ctrlUndo_isDelegate() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.Undo, null))
            .isEqualTo(InactiveSessionKeyDisposition.Delegate)
    }

    @Test
    fun ctrlRedo_isDelegate() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.Redo, null))
            .isEqualTo(InactiveSessionKeyDisposition.Delegate)
    }

    @Test
    fun ctrlJumpFirstPage_isDelegate() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.JumpFirstPage, null))
            .isEqualTo(InactiveSessionKeyDisposition.Delegate)
    }

    @Test
    fun ctrlJumpLastPage_isDelegate() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.JumpLastPage, null))
            .isEqualTo(InactiveSessionKeyDisposition.Delegate)
    }

    @Test
    fun ctrlCut_isSwallow() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.Cut, null))
            .isEqualTo(InactiveSessionKeyDisposition.Swallow)
    }

    @Test
    fun ctrlCopy_isSwallow() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.Copy, null))
            .isEqualTo(InactiveSessionKeyDisposition.Swallow)
    }

    @Test
    fun ctrlPaste_isSwallow() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.Paste, null))
            .isEqualTo(InactiveSessionKeyDisposition.Swallow)
    }

    @Test
    fun ctrlSelectAll_isSwallow() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.SelectAll, null))
            .isEqualTo(InactiveSessionKeyDisposition.Swallow)
    }

    @Test
    fun ctrlConsume_isUntouched() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.Consume, null))
            .isEqualTo(InactiveSessionKeyDisposition.Untouched)
    }

    @Test
    fun ctrlPassThrough_isUntouched() {
        assertThat(resolveInactiveSessionKeyDisposition(CtrlShortcutAction.PassThrough, null))
            .isEqualTo(InactiveSessionKeyDisposition.Untouched)
    }

    // ================================================================================
    // bare != null — BareKeyRoute 라우팅 결과 전수
    // ================================================================================

    @Test
    fun barePageNavigateNext_isDelegate() {
        assertThat(
            resolveInactiveSessionKeyDisposition(null, BareKeyRoute.PageNavigate(PageNavRequest.NEXT_PAGE))
        ).isEqualTo(InactiveSessionKeyDisposition.Delegate)
    }

    @Test
    fun barePageNavigatePrevious_isDelegate() {
        assertThat(
            resolveInactiveSessionKeyDisposition(null, BareKeyRoute.PageNavigate(PageNavRequest.PREVIOUS_PAGE))
        ).isEqualTo(InactiveSessionKeyDisposition.Delegate)
    }

    @Test
    fun bareHandle_isSwallow() {
        val commands = listOf(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)),
            EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)),
            EditorCommand.DeleteBackward,
            EditorCommand.DeleteForward,
            EditorCommand.InsertParagraphBreak,
        )
        for (command in commands) {
            assertThat(resolveInactiveSessionKeyDisposition(null, BareKeyRoute.Handle(command)))
                .isEqualTo(InactiveSessionKeyDisposition.Swallow)
        }
    }

    @Test
    fun bareClipboard_isSwallow() {
        for (action in listOf(ClipboardAction.Cut, ClipboardAction.Copy, ClipboardAction.Paste)) {
            assertThat(resolveInactiveSessionKeyDisposition(null, BareKeyRoute.Clipboard(action)))
                .isEqualTo(InactiveSessionKeyDisposition.Swallow)
        }
    }

    @Test
    fun barePassThrough_isUntouched() {
        assertThat(resolveInactiveSessionKeyDisposition(null, BareKeyRoute.PassThrough))
            .isEqualTo(InactiveSessionKeyDisposition.Untouched)
    }

    // ================================================================================
    // 둘 다 null
    // ================================================================================

    @Test
    fun bothNull_isUntouched() {
        assertThat(resolveInactiveSessionKeyDisposition(null, null))
            .isEqualTo(InactiveSessionKeyDisposition.Untouched)
    }
}
