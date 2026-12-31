package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.core.document.model.FontFamily
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * [EditorViewModel] + 실 [EditorEngineImpl] 통합 — Bold 토글 → Enter → 입력의 종단 서식
 * 승계를 [com.starpiece.typen.core.document.model.Document] 산출물에서 직접 관측한다
 * (AC1(iii) 종단).
 *
 * # 검증 전략 (분리 이유)
 *
 * [EditorViewModelTest] 는 [com.starpiece.typen.domain.editor.EditorEngine] 을 `mockk` 로
 * 격리한다 — 그 파일에서 [com.starpiece.typen.core.document.model.Document] 의 Run 서식을
 * 단정하면 스스로 주입한 stub 문서를 재확인하는 tautological 오라클이 된다. 본 파일은
 * [com.starpiece.typen.domain.editor.EditorEngineImplFormatInheritanceTest] 와 마찬가지로 실 [EditorEngineImpl] +
 * [StubLayoutEngine] (`applyTextFlowChange` 가 입력 Document 를 그대로 반환) 을 [EditorViewModel]
 * 에 백킹해, ViewModel 의 pendingFormat 4-phase 처리와 Domain 의 문단 분할·carrier 시드가
 * 결합된 실제 산출물을 관측한다 (`EditorViewModelUndoAvailabilityTest.kt:70-79` 하네스 패턴).
 *
 * 오라클은 독립 리터럴 기대값이다 — 초기 문서의 유일한 Run 을 비기본값
 * (`fontFamily = SERIF`, `fontSize = 96` half-points, `color` 비검정, `bold = false`)으로 두고
 * bold 만 토글하므로, 최종 Run 의 format 이 우연히 일치할 forward 산식이 없다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelRealEngineFormatInheritanceTest {

    private val precedingFormat = TextFormat(
        fontFamily = FontFamily.SERIF,
        fontSize = 96,
        bold = false,
        italic = false,
        underline = false,
        strikethrough = false,
        color = 0xFF224466.toInt()
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * T-I1: 실 [EditorEngineImpl] + [StubLayoutEngine] + [EditorViewModel] 하네스 — 비기본
     * 서식 Run 을 보유한 문서에서 Bold 토글 → Enter → 입력 → [com.starpiece.typen.core.document.model.Document]
     * 의 새 Run 이 `bold = true` 이고 `fontFamily`/`fontSize`/`color` 는 직전 Run 리터럴을
     * 승계해야 한다.
     */
    @Test
    fun `T-I1 Bold 토글 → Enter → 입력 — Document 새 Run 이 직전 Run 서식 승계 + bold true`() = runTest {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("Hello" to precedingFormat)
        )
        val paragraphId = built.paragraphIds.first()
        val cursorAtParagraphEnd = Cursor(paragraphId, "Hello".length)

        val engine = EditorEngineImpl(
            layoutEngine = StubLayoutEngine(),
            undoStack = DefaultUndoStack(bufferWindowMs = 0L),
            pageTranslation = DefaultElementPageTranslation()
        )
        val viewModel = EditorViewModel(
            editorEngine = engine,
            initialDocument = built.document,
            initialBodies = TestBodies.store
        )
        // 초기 cursor 는 EditorViewModel 생성자가 첫 paragraph offset 0 으로 계산 — 본
        // 시나리오가 필요로 하는 문단 끝 위치(offset 5)로 명시 재설정한다.
        viewModel.setDocument(
            built.document,
            cursorAtParagraphEnd,
            Selection.collapsed(cursorAtParagraphEnd)
        )

        // Bold 토글 — collapsed selection 이므로 EditorEngineImpl 이 NoOp 반환 → pendingFormat 설정.
        viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))

        // Enter — 문단 끝 분할. rightPart 에는 직전 Run 서식을 승계하는 zero-length carrier 가 시드된다.
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)

        // 입력 — pendingFormat 이 Enter 를 넘어 생존했다면 base(직전 Run 서식) 위에 overlay 되어 소비된다.
        viewModel.dispatch(EditorCommand.InsertText("x"))

        val finalDocument = viewModel.document.value
        val finalCursor = viewModel.cursor.value
        val landedParagraph = finalDocument.findParagraph(finalCursor.paragraphId)
            ?: error("InsertText 이후 cursor paragraph 를 찾을 수 없음: ${finalCursor.paragraphId}")

        // 오라클을 "'x' 를 포함한 Run" 으로 직접 선택한다 — findRunAtOffset(0) 은 P-3(삽입 시
        // carrier 전량 정리) 위반 시 잔존한 zero-length carrier Run 을 반환할 수 있고, 그러면
        // 이 아래 format 단정이 "서식 승계 실패" 와 "carrier 미정리" 를 구분하지 못한다.
        val insertedRun = landedParagraph.runs.firstOrNull { it.text.contains("x") }
            ?: error("InsertText 이후 'x' 를 포함한 Run 이 없음 (paragraph=${landedParagraph.id}, runs=${landedParagraph.runs})")

        assertEquals(
            "새 Run 의 format 은 직전 Run 서식(SERIF/96/비검정) 승계 + bold=true 여야 한다",
            precedingFormat.copy(bold = true),
            insertedRun.format
        )
        assertTrue(
            "삽입 시 carrier 는 전량 정리되어야 한다 — 빈 Run 이 남아있으면 안 된다 (P-3)",
            landedParagraph.runs.none { it.text.isEmpty() }
        )
    }
}
