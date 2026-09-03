package com.starpiece.docunote.application.viewmodel.text

import com.starpiece.docunote.domain.editor.ExecutionOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [TextContextMenuController] 단위 테스트 — outcome → 신호 파생 규칙(P19)을 검증한다.
 *
 * G-MENU1 은 guard-first 가드다: 소거 규칙("그 밖의 모든 outcome → null") 이 구현되기 전에는
 * [TextContextMenuRequest.Selection] 이 이후 [ExecutionOutcome.Success] 등 무관한 outcome 을
 * applyOutcome 해도 사라지지 않아 RED 로 관측된다.
 */
class TextContextMenuControllerTest {

    @Test
    fun `WordSelected maps to Selection request`() {
        val controller = TextContextMenuController()

        controller.applyOutcome(ExecutionOutcome.WordSelected)

        assertEquals(TextContextMenuRequest.Selection, controller.request.value)
    }

    @Test
    fun `WordAbsentCaretPlaced maps to Caret request`() {
        val controller = TextContextMenuController()

        controller.applyOutcome(ExecutionOutcome.WordAbsentCaretPlaced)

        assertEquals(TextContextMenuRequest.Caret, controller.request.value)
    }

    @Test
    fun `G-MENU1 -- any other outcome after WordSelected clears the request`() {
        val controller = TextContextMenuController()

        controller.applyOutcome(ExecutionOutcome.WordSelected)
        controller.applyOutcome(ExecutionOutcome.Success)

        assertNull(controller.request.value)
    }

    @Test
    fun `any other outcome after WordAbsentCaretPlaced clears the request`() {
        val controller = TextContextMenuController()

        controller.applyOutcome(ExecutionOutcome.WordAbsentCaretPlaced)
        controller.applyOutcome(ExecutionOutcome.NoOp("unrelated"))

        assertNull(controller.request.value)
    }

    @Test
    fun `dismiss clears the request`() {
        val controller = TextContextMenuController()
        controller.applyOutcome(ExecutionOutcome.WordSelected)

        controller.dismiss()

        assertNull(controller.request.value)
    }

    @Test
    fun `initial request is null`() {
        val controller = TextContextMenuController()

        assertNull(controller.request.value)
    }
}
