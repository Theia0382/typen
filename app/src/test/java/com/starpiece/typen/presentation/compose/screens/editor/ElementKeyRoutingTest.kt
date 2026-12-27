package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.ui.input.key.Key
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import org.junit.Test

/**
 * [resolveElementKeyAction] — element 선택 · element 클립 키가 텍스트 경로보다 먼저 element 경로로 가는 규칙.
 *
 * 입력은 화면 인터셉터가 넘기는 그대로 — Ctrl 조합은 [resolveCtrlShortcut] 결과, 그 밖은 [resolveBareKeyRoute] 결과다.
 */
class ElementKeyRoutingTest : BaseTest() {

    private fun ctrl(key: Key, transformActive: Boolean = false) =
        resolveCtrlShortcut(key, shiftPressed = false, transformActive = transformActive, isRepeat = false, editableFieldFocused = false)

    private fun bare(key: Key) = resolveBareKeyRoute(key, utf16CodePoint = 0, editableFieldFocused = false, shiftPressed = false)

    private var clipQueries = 0
    private fun clip(latest: Boolean): () -> Boolean = { clipQueries++; latest }

    @Test
    fun `with an element selection ctrl X C and delete keys go to the element path`() {
        assertThat(resolveElementKeyAction(ctrl(Key.X), null, Key.X, false, elementSelected = true, clip(false)))
            .isEqualTo(ElementKeyAction.Cut)
        assertThat(resolveElementKeyAction(ctrl(Key.C), null, Key.C, false, elementSelected = true, clip(false)))
            .isEqualTo(ElementKeyAction.Copy)
        assertThat(resolveElementKeyAction(null, bare(Key.Delete), Key.Delete, false, elementSelected = true, clip(false)))
            .isEqualTo(ElementKeyAction.Delete)
        assertThat(resolveElementKeyAction(null, bare(Key.Backspace), Key.Backspace, false, elementSelected = true, clip(false)))
            .isEqualTo(ElementKeyAction.Delete)
        assertThat(resolveElementKeyAction(null, bare(Key.Cut), Key.Cut, false, elementSelected = true, clip(false)))
            .isEqualTo(ElementKeyAction.Cut)
        // 붙여넣기가 아닌 키는 시스템 클립보드를 보지 않는다.
        assertThat(clipQueries).isEqualTo(0)
    }

    @Test
    fun `without an element selection the same keys stay on the text path`() {
        assertThat(resolveElementKeyAction(ctrl(Key.X), null, Key.X, false, elementSelected = false, clip(true))).isNull()
        assertThat(resolveElementKeyAction(ctrl(Key.C), null, Key.C, false, elementSelected = false, clip(true))).isNull()
        assertThat(resolveElementKeyAction(null, bare(Key.Delete), Key.Delete, false, elementSelected = false, clip(true))).isNull()
    }

    @Test
    fun `paste goes to the element path whenever the element clip is the latest`() {
        assertThat(resolveElementKeyAction(ctrl(Key.V), null, Key.V, false, elementSelected = false, clip(true)))
            .isEqualTo(ElementKeyAction.Paste)
        assertThat(resolveElementKeyAction(null, bare(Key.Paste), Key.Paste, false, elementSelected = true, clip(true)))
            .isEqualTo(ElementKeyAction.Paste)
        // 대조 — 최신 클립이 텍스트면 텍스트 붙여넣기로 둔다.
        assertThat(resolveElementKeyAction(ctrl(Key.V), null, Key.V, false, elementSelected = true, clip(false))).isNull()
    }

    @Test
    fun `nothing goes to the element path while an element is being manipulated`() {
        assertThat(resolveElementKeyAction(ctrl(Key.X, transformActive = true), null, Key.X, true, true, clip(true))).isNull()
        assertThat(resolveElementKeyAction(null, bare(Key.Delete), Key.Delete, true, true, clip(true))).isNull()
    }

    @Test
    fun `other keys are untouched even with a selection`() {
        // 문자 키 · 방향키는 element 경로가 아니다.
        assertThat(resolveElementKeyAction(null, bare(Key.A), Key.A, false, true, clip(true))).isNull()
        val left = bare(Key.DirectionLeft)
        assertThat(left).isInstanceOf(BareKeyRoute.Handle::class.java)
        assertThat((left as BareKeyRoute.Handle).command).isInstanceOf(EditorCommand::class.java)
        assertThat(resolveElementKeyAction(null, left, Key.DirectionLeft, false, true, clip(true))).isNull()
    }
}
