package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 단위 테스트 — [DefaultUndoStack] 의 `maxDepth` 인자 검증과 임의 상한.
 *
 * 상한 0 이하는 Undo 를 끄는 것이라 정책이 아니므로 생성을 거부한다. 상한 1 은 가장 최근 항목 하나만 남긴다.
 */
class DefaultUndoStackMaxDepthArgumentTest {

    private fun makeSnapshot(text: String): DocumentSnapshot {
        val scenario = EditorEngineFixtures.singleParagraphDocument(text)
        val cursor = Cursor(paragraphId = scenario.paragraphIds[0], charOffset = 0)
        return DocumentSnapshot(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )
    }

    @Test
    fun `maxDepth 0 is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            DefaultUndoStack(maxDepth = 0)
        }
    }

    @Test
    fun `maxDepth 1 keeps only the latest entry`() {
        val stack = DefaultUndoStack(bufferWindowMs = 0L, timeProvider = { 0L }, maxDepth = 1)
        val first = makeSnapshot("first")
        val second = makeSnapshot("second")
        stack.push(first, bufferable = false)
        stack.push(second, bufferable = false)

        val current = makeSnapshot("current")
        assertSame(second, stack.undo(current))
        assertEquals(null, stack.undo(current))
    }
}
