package com.starpiece.typen.application.formula

import com.google.common.truth.Truth.assertThat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.core.document.formula.FormulaDiagnostic
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFailureKind
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.formula.FormulaRequest
import com.starpiece.typen.core.document.formula.FormulaTypesetResult
import com.starpiece.typen.core.document.formula.FormulaTypesetter
import com.starpiece.typen.core.document.formula.UnavailableFormulaTypesetter
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.core.layout.model.CursorAffinity
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.FormulaTarget
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.TextFormatPatch
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 수식 편집 패널 상태 보유자 — 조판 스케줄(인터럽트 없는 최신 1 건) · 성공만 반영 · 세션 Undo 1 단위 · 닫힘 처분(ADR-0289 ·
 * ADR-0291).
 *
 * 실 [EditorEngineImpl] + [StubLayoutEngine] 을 [EditorViewModel] 에 백킹해 반영 결과를 문서 산출물로 관측한다. 조판은 요청을
 * 기록하는 가짜 조판기다 — `(` 가 든 소스는 소스 오류로 실패한다. 오라클은 문단 Run 열 · 조각 리터럴이다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FormulaPanelViewModelTest {

    private val plain = TextFormat(fontSize = 22)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ── 하니스 ───────────────────────────────────────────────────────────────────────────────

    /** 요청을 기록하는 가짜 조판기 — [gate] 가 있으면 첫 호출이 그 latch 가 풀릴 때까지 막힌다. */
    private class FakeTypesetter(private val gate: CountDownLatch? = null) : FormulaTypesetter {
        val requests: MutableList<FormulaRequest> = Collections.synchronizedList(mutableListOf())
        @Volatile var interruptedCount = 0

        override fun typeset(request: FormulaRequest): FormulaTypesetResult {
            val first = requests.isEmpty()
            requests += request
            // 막힌 동안의 인터럽트는 await 가 예외로 알린다 — 그것도 인터럽트 1 회로 센다
            val interruptedWhileBlocked = try {
                if (first && gate != null) gate.await(5, TimeUnit.SECONDS)
                false
            } catch (_: InterruptedException) {
                true
            }
            if (interruptedWhileBlocked || Thread.currentThread().isInterrupted) interruptedCount++
            return if ('(' in request.source) {
                FormulaTypesetResult.Failure(FormulaFailureKind.SOURCE_ERROR, listOf(FormulaDiagnostic("unclosed delimiter", 1..1)))
            } else {
                FormulaTypesetResult.Success(layoutFor(request))
            }
        }
    }

    private fun text(value: String) = Run(RunId.generate(), value, plain, null)

    private fun formulaRun(piece: FormulaPiece) = Run(RunId.generate(), FC, plain, piece)

    private fun paragraph(vararg runs: Run) = Paragraph(ParagraphId.generate(), ParagraphFormat(), runs.toList())

    private fun documentOf(vararg paragraphs: Paragraph): Document = Document(
        id = DocumentId.generate(),
        pages = listOf(
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = paragraphs.toList()),
                ephemeralPageIds = emptyList()
            )
        ),
        metadata = null
    )

    private fun Document.paragraphs(): List<Paragraph> = (pages.first() as PermanentPage).flow.paragraphs

    private fun Document.formulaPieces(): List<FormulaPiece> = paragraphs().flatMap { p -> p.runs.mapNotNull { it.formula } }

    /** [engineTypesetter] 는 편집 엔진의 조판 포트(글자 크기 서식의 명령 안 재조판) — 패널 조판기와 같은 것을 주면 둘의 호출을 한 기록에서 센다. */
    private fun editorFor(
        document: Document,
        cursor: Cursor,
        engineTypesetter: FormulaTypesetter = UnavailableFormulaTypesetter(),
    ): EditorViewModel {
        val engine = EditorEngineImpl(
            layoutEngine = StubLayoutEngine(),
            undoStack = DefaultUndoStack(bufferWindowMs = 0L),
            formulaTypesetter = engineTypesetter,
            pageTranslation = DefaultElementPageTranslation()
        )
        return EditorViewModel(editorEngine = engine, initialDocument = document, initialBodies = TestBodies.store).also {
            it.setDocument(document, cursor, Selection.collapsed(cursor))
        }
    }

    private fun panelFor(
        editor: EditorViewModel,
        typesetter: FakeTypesetter,
        dispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    ) = FormulaPanelViewModel(editor = editor, typesetter = typesetter, typesetDispatcher = dispatcher)

    /** [store] 가 소유한 패널 — `store.clear()` 가 ViewModel 정리(onCleared · 코루틴 취소)를 일으킨다. */
    private fun providedPanel(
        store: ViewModelStore,
        editor: EditorViewModel,
        typesetter: FakeTypesetter,
        dispatcher: CoroutineDispatcher,
    ): FormulaPanelViewModel = ViewModelProvider(
        store,
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = panelFor(editor, typesetter, dispatcher) as T
        },
    )[FormulaPanelViewModel::class.java]

    private fun FormulaPanelViewModel.collectClosed(): MutableList<FormulaPanelClosed> {
        val events = Collections.synchronizedList(mutableListOf<FormulaPanelClosed>())
        CoroutineScope(Dispatchers.Unconfined).launch { closed.collect { events += it } }
        return events
    }

    private fun awaitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "condition not reached within 5 s" }
            Thread.sleep(5)
        }
    }

    // ── 새 수식 ──────────────────────────────────────────────────────────────────────────────

    @Test
    fun `새 수식은 첫 성공 조판에서 커서 자리에 들어가고 패널 세션이 되돌리기 1 단위다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val typesetter = FakeTypesetter()
        val panel = panelFor(editor, typesetter)

        panel.openNew(imeSessionActive = false)
        assertThat(editor.document.value.formulaPieces()).isEmpty()
        panel.onSourceChanged("x")
        panel.onSourceChanged("x^2")
        panel.close(FormulaPanelCloseReason.DISMISS)

        val request = FormulaRequest("x^2", FormulaDisplay.INLINE, 22)
        assertThat(editor.document.value.formulaPieces()).containsExactly(FormulaPiece("x^2", FormulaDisplay.INLINE, layoutFor(request)))
        assertThat(editor.cursor.value.charOffset).isEqualTo(3)
        // 반영이 조판을 더 부르지 않는다 — 조판 호출은 미리보기 요청 둘뿐
        assertThat(typesetter.requests.map { it.source }).containsExactly("x", "x^2").inOrder()
        assertThat(panel.state.value).isNull()

        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.formulaPieces()).isEmpty()
        assertThat(editor.canUndo.value).isFalse()
        editor.dispatch(EditorCommand.Redo)
        assertThat(editor.document.value.formulaPieces()).containsExactly(FormulaPiece("x^2", FormulaDisplay.INLINE, layoutFor(request)))
    }

    @Test
    fun `반영과 닫힘 처분은 편집 엔진의 조판 포트를 부르지 않는다`() {
        val p = paragraph(text("ab"))
        val typesetter = FakeTypesetter()
        val editor = editorFor(documentOf(p), Cursor(p.id, 2), engineTypesetter = typesetter)
        val panel = panelFor(editor, typesetter)

        panel.openNew(imeSessionActive = false)
        panel.onSourceChanged("x")
        panel.onDisplayChanged(FormulaDisplay.BLOCK)
        panel.onSourceChanged("x(")
        panel.close(FormulaPanelCloseReason.DISMISS)

        // 패널 미리보기 요청 셋뿐 — 넣기 · 블록 전환 · 닫힘의 결과 없는 반영이 엔진 포트를 더 부르지 않는다
        assertThat(typesetter.requests).containsExactly(
            FormulaRequest("x", FormulaDisplay.INLINE, 22),
            FormulaRequest("x", FormulaDisplay.BLOCK, 22),
            FormulaRequest("x(", FormulaDisplay.BLOCK, 22),
        ).inOrder()
        val paragraphs = editor.document.value.paragraphs()
        assertThat(paragraphs.map { para -> para.runs.map { it.text to it.formula } }).containsExactly(
            listOf("ab" to null),
            listOf(FC to FormulaPiece("x(", FormulaDisplay.BLOCK, null)),
        ).inOrder()

        // 대조 — 같은 결선에서 수식의 글자 크기를 바꾸는 서식은 명령 안에서 엔진 포트를 한 번 부른다
        val block = paragraphs[1]
        editor.setDocument(editor.document.value, Cursor(block.id, 1), Selection(Cursor(block.id, 0), Cursor(block.id, 1)))
        editor.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(fontSize = 30)))
        assertThat(typesetter.requests).hasSize(4)
        assertThat(typesetter.requests.last()).isEqualTo(FormulaRequest("x(", FormulaDisplay.BLOCK, 30))
    }

    @Test
    fun `새 수식을 블록으로 넣으면 문단을 나누고 이후 입력은 그 블록 수식을 고친다`() {
        val p = paragraph(text("abcd"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val panel = panelFor(editor, FakeTypesetter())

        panel.openNew(imeSessionActive = false)
        panel.onDisplayChanged(FormulaDisplay.BLOCK)
        panel.onSourceChanged("x")
        panel.onSourceChanged("y")
        panel.close(FormulaPanelCloseReason.DISMISS)

        val paragraphs = editor.document.value.paragraphs()
        assertThat(paragraphs.map { para -> para.runs.map { it.text to it.formula?.source } }).containsExactly(
            listOf("ab" to null),
            listOf(FC to "y"),
            listOf("cd" to null),
        ).inOrder()
        assertThat(paragraphs[1].runs.single().formula!!.display).isEqualTo(FormulaDisplay.BLOCK)
        assertThat(editor.cursor.value).isEqualTo(Cursor(paragraphs[1].id, 1, CursorAffinity.Upstream))

        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.paragraphs().single().runs.joinToString("") { it.text }).isEqualTo("abcd")
        assertThat(editor.canUndo.value).isFalse()
    }

    @Test
    fun `아무것도 치지 않고 닫으면 문서와 되돌리기가 그대로다`() {
        val p = paragraph(text("ab"))
        val document = documentOf(p)
        val editor = editorFor(document, Cursor(p.id, 2))
        val typesetter = FakeTypesetter()
        val panel = panelFor(editor, typesetter)

        panel.openNew(imeSessionActive = false)
        panel.close(FormulaPanelCloseReason.DISMISS)

        assertThat(editor.document.value).isSameInstanceAs(document)
        assertThat(editor.canUndo.value).isFalse()
        assertThat(typesetter.requests).isEmpty()
    }

    @Test
    fun `새 수식을 넣었다가 소스를 비우고 닫으면 넣지 않은 문서로 돌아가고 되돌리기 항목이 없다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val panel = panelFor(editor, FakeTypesetter())

        panel.openNew(imeSessionActive = false)
        panel.onSourceChanged("x")
        assertThat(editor.document.value.formulaPieces()).hasSize(1)
        panel.onSourceChanged("  ")
        assertThat(editor.document.value.formulaPieces()).hasSize(1) // 세션 동안 빈 소스는 반영하지 않는다
        panel.close(FormulaPanelCloseReason.DISMISS)

        assertThat(editor.document.value.formulaPieces()).isEmpty()
        assertThat(editor.document.value.paragraphs().single().runs.joinToString("") { it.text }).isEqualTo("ab")
        assertThat(editor.cursor.value).isEqualTo(Cursor(p.id, 2))
        assertThat(editor.canUndo.value).isFalse()
    }

    // ── 재편집 ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `재편집은 같은 자리 수식 조각을 바꾸고 Run id 를 지킨다`() {
        val original = FormulaPiece("a", FormulaDisplay.INLINE, null)
        val formula = formulaRun(original)
        val p = paragraph(text("ab"), formula)
        val editor = editorFor(documentOf(p), Cursor(p.id, 0))
        val panel = panelFor(editor, FakeTypesetter())

        panel.openEdit(FormulaTarget(p.id, 2), imeSessionActive = false)
        assertThat(panel.state.value!!.source).isEqualTo("a")
        panel.onSourceChanged("b")
        panel.close(FormulaPanelCloseReason.DISMISS)

        val run = editor.document.value.paragraphs().single().runs[1]
        assertThat(run.id).isEqualTo(formula.id)
        assertThat(run.formula!!.source).isEqualTo("b")
        assertThat(editor.cursor.value).isEqualTo(Cursor(p.id, 0))

        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.formulaPieces()).containsExactly(original)
    }

    @Test
    fun `연 그대로 닫은 재편집은 결과 없는 수식을 채우지 않고 문서를 건드리지 않는다`() {
        val p = paragraph(formulaRun(FormulaPiece("a", FormulaDisplay.INLINE, null)))
        val document = documentOf(p)
        val editor = editorFor(document, Cursor(p.id, 0))
        val typesetter = FakeTypesetter()
        val panel = panelFor(editor, typesetter)

        panel.openEdit(FormulaTarget(p.id, 0), imeSessionActive = false)
        assertThat(panel.state.value!!.preview).isNotNull() // 미리보기는 조판한다
        panel.close(FormulaPanelCloseReason.DISMISS)

        assertThat(editor.document.value).isSameInstanceAs(document)
        assertThat(editor.canUndo.value).isFalse()
    }

    @Test
    fun `재편집에서 블록으로 바꾸면 문단을 나누고 이후 입력은 블록 수식을 고친다`() {
        val p = paragraph(text("ab"), formulaRun(FormulaPiece("a", FormulaDisplay.INLINE, null)), text("cd"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 0))
        val panel = panelFor(editor, FakeTypesetter())

        panel.openEdit(FormulaTarget(p.id, 2), imeSessionActive = false)
        panel.onDisplayChanged(FormulaDisplay.BLOCK)
        panel.onSourceChanged("b")
        panel.close(FormulaPanelCloseReason.DISMISS)

        val paragraphs = editor.document.value.paragraphs()
        assertThat(paragraphs.map { para -> para.runs.map { it.text to it.formula?.source } }).containsExactly(
            listOf("ab" to null),
            listOf(FC to "b"),
            listOf("cd" to null),
        ).inOrder()
        assertThat(paragraphs[1].runs.single().formula!!.display).isEqualTo(FormulaDisplay.BLOCK)

        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.paragraphs().single().runs.map { it.text to it.formula?.source })
            .containsExactly("ab" to null, FC to "a", "cd" to null).inOrder()
    }

    @Test
    fun `재편집 소스를 비우고 닫으면 그 수식을 지우고 되돌리기 1 회로 돌아온다`() {
        val original = FormulaPiece("a", FormulaDisplay.INLINE, null)
        val p = paragraph(text("ab"), formulaRun(original))
        val editor = editorFor(documentOf(p), Cursor(p.id, 0))
        val panel = panelFor(editor, FakeTypesetter())

        panel.openEdit(FormulaTarget(p.id, 2), imeSessionActive = false)
        panel.onSourceChanged("")
        panel.close(FormulaPanelCloseReason.DISMISS)

        assertThat(editor.document.value.formulaPieces()).isEmpty()
        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.formulaPieces()).containsExactly(original)
    }

    // ── 실패 · 미리보기 ──────────────────────────────────────────────────────────────────────

    @Test
    fun `실패 동안 문서와 미리보기는 마지막 성공을 지키고 실패인 채 닫으면 결과 없이 반영한다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val panel = panelFor(editor, FakeTypesetter())

        panel.openNew(imeSessionActive = false)
        panel.onSourceChanged("x")
        val lastSuccess = panel.state.value!!.preview
        panel.onSourceChanged("x(")

        val failing = panel.state.value!!
        assertThat(failing.preview).isSameInstanceAs(lastSuccess)
        assertThat(failing.previewCurrent).isFalse()
        assertThat(failing.failure).isEqualTo(
            FormulaPanelFailure(FormulaFailureKind.SOURCE_ERROR, listOf(FormulaDiagnostic("unclosed delimiter", 1..1)))
        )
        assertThat(editor.document.value.formulaPieces().single().source).isEqualTo("x")

        panel.close(FormulaPanelCloseReason.DISMISS)

        assertThat(editor.document.value.formulaPieces()).containsExactly(FormulaPiece("x(", FormulaDisplay.INLINE, null))
        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.formulaPieces()).isEmpty()
    }

    // ── 조판 스케줄 ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `진행 중 조판은 끝까지 기다리고 그 사이 입력은 최신 하나만 조판하며 인터럽트하지 않는다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val gate = CountDownLatch(1)
        val typesetter = FakeTypesetter(gate)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val panel = panelFor(editor, typesetter, executor.asCoroutineDispatcher())

            panel.openNew(imeSessionActive = false)
            val versionAtOpen = editor.documentVersion.value
            panel.onSourceChanged("a")
            awaitUntil { typesetter.requests.size == 1 } // "a" 조판이 막혀 있다
            panel.onSourceChanged("ab")
            panel.onSourceChanged("abc")
            gate.countDown()
            awaitUntil { editor.document.value.formulaPieces().singleOrNull()?.source == "abc" }
            executor.submit {}.get(5, TimeUnit.SECONDS) // 조판 스레드의 앞선 작업(결과 처리 포함)이 다 끝났다

            assertThat(typesetter.requests.map { it.source }).containsExactly("a", "abc").inOrder()
            assertThat(typesetter.interruptedCount).isEqualTo(0)
            // 낡은 "a" 결과는 반영되지 않았다 — 문서 변경은 "abc" 넣기 한 번뿐이다
            assertThat(editor.documentVersion.value - versionAtOpen).isEqualTo(1L)
            panel.close(FormulaPanelCloseReason.DISMISS)
            awaitUntil { panel.state.value == null }
            editor.dispatch(EditorCommand.Undo)
            assertThat(editor.document.value.formulaPieces()).isEmpty()
        } finally {
            gate.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `조판이 끝나기 전에 닫으면 마지막 입력을 반영한 뒤에 닫히고 그동안 입력을 받지 않는다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val gate = CountDownLatch(1)
        val typesetter = FakeTypesetter(gate)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val panel = panelFor(editor, typesetter, executor.asCoroutineDispatcher())
            val closedEvents = panel.collectClosed()

            panel.openNew(imeSessionActive = true)
            panel.onSourceChanged("a")
            awaitUntil { typesetter.requests.size == 1 }
            panel.close(FormulaPanelCloseReason.DISMISS)

            assertThat(panel.state.value!!.closing).isTrue()
            panel.onSourceChanged("zzz") // 닫는 중 — 무시
            assertThat(panel.state.value!!.source).isEqualTo("a")
            assertThat(closedEvents).isEmpty()

            gate.countDown()
            awaitUntil { closedEvents.isNotEmpty() }

            assertThat(panel.state.value).isNull()
            assertThat(editor.document.value.formulaPieces().map { it.source }).containsExactly("a")
            assertThat(closedEvents).containsExactly(FormulaPanelClosed(resumeImeSession = true))
            assertThat(typesetter.interruptedCount).isEqualTo(0)
        } finally {
            gate.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `닫힘 처분 중에 일시정지가 오면 앱 안 닫힘이어도 세션을 다시 켜지 않는다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val gate = CountDownLatch(1)
        val typesetter = FakeTypesetter(gate)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val panel = panelFor(editor, typesetter, executor.asCoroutineDispatcher())
            val closedEvents = panel.collectClosed()

            panel.openNew(imeSessionActive = true)
            panel.onSourceChanged("a")
            awaitUntil { typesetter.requests.size == 1 }
            panel.close(FormulaPanelCloseReason.DISMISS)
            panel.close(FormulaPanelCloseReason.PAUSE) // 처분 중 편집 화면 일시정지 — 처분은 다시 하지 않는다
            gate.countDown()
            awaitUntil { closedEvents.isNotEmpty() }

            // 대조는 위 "조판이 끝나기 전에 닫으면…" — 같은 흐름에 일시정지가 없으면 재개가 참이다
            assertThat(closedEvents).containsExactly(FormulaPanelClosed(resumeImeSession = false))
            assertThat(editor.document.value.formulaPieces().map { it.source }).containsExactly("a")
        } finally {
            gate.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `ViewModel 이 정리돼도 진행 중 조판을 인터럽트하지 않고 그 결과를 반영하지 않는다`() {
        val p = paragraph(text("ab"))
        val document = documentOf(p)
        val editor = editorFor(document, Cursor(p.id, 2))
        val gate = CountDownLatch(1)
        val typesetter = FakeTypesetter(gate)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val store = ViewModelStore()
            val panel = providedPanel(store, editor, typesetter, executor.asCoroutineDispatcher())

            panel.openNew(imeSessionActive = false)
            panel.onSourceChanged("a")
            awaitUntil { typesetter.requests.size == 1 } // "a" 조판이 막혀 있다
            store.clear()
            gate.countDown()
            executor.submit {}.get(5, TimeUnit.SECONDS)

            assertThat(typesetter.interruptedCount).isEqualTo(0)
            assertThat(editor.document.value).isSameInstanceAs(document)
        } finally {
            gate.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `ViewModel 정리는 열린 Undo 묶음을 확정한다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val store = ViewModelStore()
        val panel = providedPanel(store, editor, FakeTypesetter(), Dispatchers.Unconfined)

        panel.openNew(imeSessionActive = false)
        panel.onSourceChanged("x")
        assertThat(editor.canUndo.value).isFalse() // 묶음이 열려 있어 아직 항목이 없다
        store.clear()

        assertThat(editor.canUndo.value).isTrue()
        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.formulaPieces()).isEmpty()
    }

    // ── 닫힘 신호 · Undo 묶음 ────────────────────────────────────────────────────────────────

    @Test
    fun `세션 재개는 열 때 켜져 있었고 앱 안에서 닫혔을 때만이다`() {
        val p = paragraph(text("ab"))

        fun closeWith(active: Boolean, reason: FormulaPanelCloseReason): List<FormulaPanelClosed> {
            val panel = panelFor(editorFor(documentOf(p), Cursor(p.id, 2)), FakeTypesetter())
            val events = panel.collectClosed()
            panel.openNew(imeSessionActive = active)
            panel.close(reason)
            return events
        }

        assertThat(closeWith(true, FormulaPanelCloseReason.DISMISS)).containsExactly(FormulaPanelClosed(true))
        assertThat(closeWith(true, FormulaPanelCloseReason.PAUSE)).containsExactly(FormulaPanelClosed(false))
        assertThat(closeWith(false, FormulaPanelCloseReason.DISMISS)).containsExactly(FormulaPanelClosed(false))
    }

    @Test
    fun `패널 세션 중 조합 끝 알림은 패널 묶음을 닫지 못한다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val panel = panelFor(editor, FakeTypesetter())

        panel.openNew(imeSessionActive = false)
        panel.onSourceChanged("x")
        editor.notifyComposingStateChanged(isComposing = false)
        panel.onSourceChanged("y")
        panel.close(FormulaPanelCloseReason.DISMISS)

        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.formulaPieces()).isEmpty()
        assertThat(editor.canUndo.value).isFalse()
    }

    @Test
    fun `대조 — 패널 밖 편집은 패널 세션과 별도 되돌리기 항목이다`() {
        val p = paragraph(text("ab"))
        val editor = editorFor(documentOf(p), Cursor(p.id, 2))
        val panel = panelFor(editor, FakeTypesetter())

        panel.openNew(imeSessionActive = false)
        panel.onSourceChanged("x")
        panel.close(FormulaPanelCloseReason.DISMISS)
        editor.dispatch(EditorCommand.InsertText("z"))

        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.formulaPieces()).hasSize(1)
        editor.dispatch(EditorCommand.Undo)
        assertThat(editor.document.value.formulaPieces()).isEmpty()
    }

    private companion object {
        val FC: String = Run.FORMULA_CHAR.toString()

        /** 요청마다 다른 수기 결과 — 소스 · 표시 형식 · 크기를 키에 싣는다. */
        fun layoutFor(request: FormulaRequest) = FormulaLayout(
            advance = request.fontSizeHalfPoints * 1_000L,
            ascent = 500,
            descent = 100,
            items = emptyList(),
            key = FormulaLayoutKey(request.source, request.display, request.fontSizeHalfPoints, "f", "typst 0.15.1"),
        )
    }
}
