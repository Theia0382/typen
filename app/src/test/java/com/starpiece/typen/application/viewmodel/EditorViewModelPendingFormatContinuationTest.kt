package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.TextFormatPatch
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * [EditorViewModel] + 실 [EditorEngineImpl] 통합 — Pending Format 이 소비된 뒤 이어치는
 * 둘째 글자가 그 소비 결과 Run 에 착지하는지를 종단 [com.starpiece.typen.document.model.Document]
 * 산출물에서 직접 관측한다(ADR-0095 ③).
 *
 * # 검증 전략 (분리 이유)
 *
 * [EditorViewModelSelectionPendingFormatTest] 는 `mockk` [com.starpiece.typen.domain.editor.EditorEngine]
 * 위에서 `insertionBase` 위임의 **입력**(dispatch 된 command 의 overrideFormat)만 검증할 수
 * 있고, 실 착지 서식(둘째 dispatch 가 산출하는 실제 Run)은 mock 응답을 그대로 되돌려주므로
 * 관측할 수 없다. 본 파일은 [EditorViewModelRealEngineFormatInheritanceTest] 와 같은 하네스
 * (실 [EditorEngineImpl] + [StubLayoutEngine])로 그 종단 산출물을 직접 본다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelPendingFormatContinuationTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * T42: `["abcd"(plain)]` cursor 2 에서 pending(bold) 을 설정하고 `InsertText("X")` 로
     * 소비한 뒤(Case 2A — override 분할), 곧바로 이어치는 `InsertText("Y")`(Case 2B, override
     * 없음)가 그 "X" Run(경계)에 착지해야 한다 — 착지 정책이 어긋나면 "Y" 가 뒤 평문 Run 에
     * 붙어 bold 가 끊긴다.
     */
    @Test
    fun `pending format 소비 직후 이어치는 둘째 글자가 소비 결과 Run 에 착지한다`() = runTest {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("abcd" to TextFormat())
        )
        val paragraphId = built.paragraphIds.first()
        val cursorAtOffset2 = Cursor(paragraphId, 2)

        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation())
        val viewModel = EditorViewModel(editorEngine = engine, initialDocument = built.document, initialBodies = TestBodies.store)
        viewModel.setDocument(built.document, cursorAtOffset2, Selection.collapsed(cursorAtOffset2))

        // collapsed selection 위 ApplyTextFormat → EditorEngineImpl NoOp → pendingFormat 설정.
        viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))
        assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)

        // pending 소비(Case 2A) — "ab" + "X"(bold) + "cd".
        viewModel.dispatch(EditorCommand.InsertText("X"))
        assertNull("InsertText 는 pending 을 소비해 해제해야 한다", viewModel.pendingFormat.value)

        // 이어치는 둘째 글자(Case 2B, override 없음) — "X" Run 경계에 착지해야 한다.
        viewModel.dispatch(EditorCommand.InsertText("Y"))

        val finalDocument = viewModel.document.value
        val finalCursor = viewModel.cursor.value
        val landedParagraph = finalDocument.findParagraph(finalCursor.paragraphId)
            ?: error("InsertText 이후 cursor paragraph 를 찾을 수 없음: ${finalCursor.paragraphId}")

        assertEquals("abXYcd", landedParagraph.runs.joinToString("") { it.text })
        val landingRun = landedParagraph.runs.firstOrNull { it.text == "XY" }
            ?: error("'XY' 단일 Run 이 없음 (둘째 글자가 다른 Run 에 착지) — runs=${landedParagraph.runs}")
        assertEquals(TextFormat(bold = true), landingRun.format)
    }
}
