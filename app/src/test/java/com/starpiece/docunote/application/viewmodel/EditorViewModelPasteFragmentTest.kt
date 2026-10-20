package com.starpiece.docunote.application.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.fragment.FragmentParagraph
import com.starpiece.docunote.domain.editor.fragment.FragmentPiece
import com.starpiece.docunote.domain.formula.FormulaDisplay
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * [EditorViewModel.pasteFragment] · [EditorViewModel.applyPreparedPaste] — 흐름 조각 붙여넣기의 준비(작업 디스패처) · 적용(메인)
 * 두 단계(ADR-0295).
 *
 * 실 [EditorEngineImpl] + [StubLayoutEngine] 로 문서 산출물을 직접 본다. 오라클은 손으로 적은 문단 텍스트 · 서식 리터럴이다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelPasteFragmentTest {

    private val plain = TextFormat(fontSize = 22)
    private val big = TextFormat(fontSize = 40)
    private val alpha = FormulaPiece("x^2", FormulaDisplay.INLINE, null)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        text: String,
        dispatcher: CoroutineDispatcher,
        fill: (FlowFragment) -> FlowFragment = { it },
        store: ViewModelStore? = null,
    ): Pair<EditorViewModel, com.starpiece.docunote.domain.document.model.ParagraphId> {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf(text to plain))
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = DefaultUndoStack(bufferWindowMs = 0L))
        fun create() = EditorViewModel(
            editorEngine = engine,
            initialDocument = built.document,
            // 정리(onCleared)가 저장소를 닫으므로 정리되는 ViewModel 은 공용 저장소 대신 제 저장소를 쓴다
            initialBodies = if (store == null) TestBodies.store else MemoryBodyStore(),
            fragmentLayoutFill = fill,
            pasteDispatcher = dispatcher,
        )
        val viewModel = if (store == null) {
            create()
        } else {
            // [store] 가 소유한 ViewModel — `store.clear()` 가 정리(onCleared · viewModelScope 취소)를 일으킨다
            ViewModelProvider(
                store,
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
                },
            )[EditorViewModel::class.java]
        }
        return viewModel to built.paragraphIds.first()
    }

    private fun EditorViewModel.paragraphText(id: com.starpiece.docunote.domain.document.model.ParagraphId): String =
        document.value.findParagraph(id)!!.plainText()

    private fun formulaFragment(vararg pieces: FragmentPiece) = FlowFragment(listOf(FragmentParagraph.Inline(pieces.toList())))

    @Test
    fun `준비 중 선택이 접혀도 문서가 그대로면 진입 시점 범위를 대체한다`() = runTest {
        val (viewModel, id) = viewModel("abcd", StandardTestDispatcher(testScheduler))
        val range = Selection(Cursor(id, 1), Cursor(id, 3))
        viewModel.setDocument(viewModel.document.value, range.focus, range)

        viewModel.pasteFragment(formulaFragment(FragmentPiece.Formula(alpha, big)))
        viewModel.dispatch(EditorCommand.CollapseSelection)
        testScheduler.advanceUntilIdle()
        viewModel.applyPreparedPaste(viewModel.preparedPastes.tryReceive().getOrThrow())

        assertThat(viewModel.paragraphText(id)).isEqualTo("a${FC}d")
        assertThat(viewModel.document.value.findParagraph(id)!!.runs[1].formula).isEqualTo(alpha)
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(2)
    }

    @Test
    fun `대조 - 준비 중 문서가 바뀌면 지금 커서 자리에 넣는다`() = runTest {
        val (viewModel, id) = viewModel("abcd", StandardTestDispatcher(testScheduler))
        val range = Selection(Cursor(id, 1), Cursor(id, 3))
        viewModel.setDocument(viewModel.document.value, range.focus, range)

        viewModel.pasteFragment(formulaFragment(FragmentPiece.Formula(alpha, big)))
        viewModel.dispatch(EditorCommand.CollapseSelection)
        viewModel.dispatch(EditorCommand.InsertText("z"))
        testScheduler.advanceUntilIdle()
        viewModel.applyPreparedPaste(viewModel.preparedPastes.tryReceive().getOrThrow())

        assertThat(viewModel.paragraphText(id)).isEqualTo("az${FC}bcd")
    }

    @Test
    fun `대기 서식은 진입 때 소비해 준비 중 선택 접기가 지워도 텍스트에 남는다`() = runTest {
        val (viewModel, id) = viewModel("ab", StandardTestDispatcher(testScheduler))
        val end = Cursor(id, 2)
        viewModel.setDocument(viewModel.document.value, end, Selection.collapsed(end))
        viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))
        assertThat(viewModel.pendingFormat.value).isNotNull()

        viewModel.pasteFragment(formulaFragment(FragmentPiece.Text("k"), FragmentPiece.Formula(alpha, big)))
        assertThat(viewModel.pendingFormat.value).isNull()
        viewModel.dispatch(EditorCommand.CollapseSelection)
        testScheduler.advanceUntilIdle()
        viewModel.applyPreparedPaste(viewModel.preparedPastes.tryReceive().getOrThrow())

        val runs = viewModel.document.value.findParagraph(id)!!.runs
        assertThat(runs.map { it.text to it.format.bold }).containsExactly("ab" to false, "k" to true, FC to false).inOrder()
        assertThat(runs[2].format).isEqualTo(big)
    }

    @Test
    fun `결과 채움은 붙여넣기 디스패처 위에서 돌고 그 전에는 준비가 나오지 않는다`() = runTest {
        var fills = 0
        val (viewModel, id) = viewModel("ab", StandardTestDispatcher(testScheduler), fill = { fills++; it })
        val end = Cursor(id, 2)
        viewModel.setDocument(viewModel.document.value, end, Selection.collapsed(end))

        viewModel.pasteFragment(formulaFragment(FragmentPiece.Formula(alpha, big)))

        assertThat(fills).isEqualTo(0)
        assertThat(viewModel.preparedPastes.tryReceive().isSuccess).isFalse()
        testScheduler.advanceUntilIdle()
        assertThat(fills).isEqualTo(1)
        assertThat(viewModel.preparedPastes.tryReceive().isSuccess).isTrue()
    }

    @Test
    fun `준비가 겹쳐도 진입 순서대로 하나씩 돌아 순서대로 나온다`() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            val events = Collections.synchronizedList(mutableListOf<String>())
            val firstStarted = CountDownLatch(1)
            val fill: (FlowFragment) -> FlowFragment = { fragment ->
                val name = ((fragment.paragraphs.single() as FragmentParagraph.Inline).pieces.first() as FragmentPiece.Text).text
                events += "start $name"
                if (name == "A") {
                    firstStarted.countDown()
                    Thread.sleep(150)
                }
                events += "end $name"
                fragment
            }
            val (viewModel, id) = viewModel("ab", executor.asCoroutineDispatcher(), fill)
            val end = Cursor(id, 2)
            viewModel.setDocument(viewModel.document.value, end, Selection.collapsed(end))

            viewModel.pasteFragment(formulaFragment(FragmentPiece.Text("A"), FragmentPiece.Formula(alpha, big)))
            assertThat(firstStarted.await(2, TimeUnit.SECONDS)).isTrue()
            viewModel.pasteFragment(formulaFragment(FragmentPiece.Text("B"), FragmentPiece.Formula(alpha, big)))

            val received = runBlocking {
                withTimeout(5_000) { listOf(viewModel.preparedPastes.receive(), viewModel.preparedPastes.receive()) }
            }
            val names = received.map {
                ((it.fragment.paragraphs.single() as FragmentParagraph.Inline).pieces.first() as FragmentPiece.Text).text
            }
            assertThat(names).containsExactly("A", "B").inOrder()
            assertThat(events).containsExactly("start A", "end A", "start B", "end B").inOrder()

            received.forEach(viewModel::applyPreparedPaste)
            assertThat(viewModel.paragraphText(id)).isEqualTo("abA${FC}B$FC")
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `준비 중 ViewModel 이 정리되면 그 준비는 취소되어 나오지 않는다`() = runTest {
        var fills = 0
        val store = ViewModelStore()
        val (viewModel, id) = viewModel("ab", StandardTestDispatcher(testScheduler), fill = { fills++; it }, store = store)
        val end = Cursor(id, 2)
        viewModel.setDocument(viewModel.document.value, end, Selection.collapsed(end))

        viewModel.pasteFragment(formulaFragment(FragmentPiece.Formula(alpha, big)))
        store.clear()
        testScheduler.advanceUntilIdle()

        assertThat(fills).isEqualTo(0)
        assertThat(viewModel.preparedPastes.tryReceive().isSuccess).isFalse()
    }

    private companion object {
        val FC: String = Run.FORMULA_CHAR.toString()
    }
}
