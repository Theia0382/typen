package com.starpiece.typen.application.viewmodel

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngine
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.EditorResult
import com.starpiece.typen.domain.editor.Selection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 편집 명령 실행의 프레임 측정 구간 — [EditorViewModel.dispatch] 가 [EditorEngine.execute] 를 `Typen:dispatch` 구간
 * 안에서 부르고, 명령마다 구간 하나를 같은 스레드에서 닫는다.
 *
 * 프레임 측정은 이 구간의 횟수로 "문서를 바꾸지 않아야 할 조작(pan · pinch · 유휴)이 명령을 냈다" 를 무효로 가르고, 편집
 * 시나리오가 명령을 실제로 냈는지를 본다. 구간 이름은 앱 상수와 독립인 리터럴이다(이름이 바뀌면 이 가드가 드러낸다).
 *
 * 관측: Robolectric `ShadowTrace` 가 `android.os.Trace` 구간을 스레드별로 기록한다. 실행 안의 구간은
 * [RecordingEngine] 이 `execute` 진입 순간의 열린 구간(안쪽부터)을 채록해 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorViewModelDispatchTraceSectionTest : BaseTest() {

    private lateinit var engine: RecordingEngine
    private lateinit var editorViewModel: EditorViewModel

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun setUp() {
        Dispatchers.resetMain()
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        engine = RecordingEngine(EditorEngineImpl(layoutEngine = layoutEngine, undoStack = DefaultUndoStack(bufferWindowMs = 0L), pageTranslation = DefaultElementPageTranslation()))
        editorViewModel = EditorViewModel(
            editorEngine = engine,
            initialDocument = layoutEngine.layoutDocument(Document.createEmpty())
        )
        ShadowTrace.reset()
    }

    @Test
    fun `편집 명령은 dispatch 구간 안에서 실행되고 명령마다 구간 하나가 닫힌다`() {
        editorViewModel.dispatch(EditorCommand.InsertText("a"))
        editorViewModel.dispatch(EditorCommand.InsertText("b"))

        assertThat(engine.openSectionsAtExecute).containsExactly(
            listOf("Typen:dispatch"),
            listOf("Typen:dispatch")
        ).inOrder()
        assertThat(ShadowTrace.getPreviousSections().toList()).containsExactly("Typen:dispatch", "Typen:dispatch")
        assertThat(ShadowTrace.getCurrentSections()).isEmpty()
    }

    @Test
    fun `대조 - 명령을 거치지 않는 문서 교체는 dispatch 구간을 열지 않는다`() {
        val document = Document.createEmpty()
        val cursor = Cursor(paragraphId = (document.pages.first() as PermanentPage).flow.paragraphs.first().id, charOffset = 0)

        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))

        // 기록기 생존 — 같은 스레드에서 연 구간은 기록된다(부재 단언이 관측 불능으로 통과하지 않게)
        android.os.Trace.beginSection("probe")
        android.os.Trace.endSection()

        assertThat(engine.openSectionsAtExecute).isEmpty()
        assertThat(ShadowTrace.getPreviousSections().toList()).containsExactly("probe")
    }

    /** `execute` 진입 순간 이 스레드에 열린 trace 구간(안쪽부터)을 채록하고 실 엔진에 위임한다. */
    private class RecordingEngine(private val delegate: EditorEngine) : EditorEngine by delegate {
        val openSectionsAtExecute = mutableListOf<List<String>>()

        override fun execute(document: Document, cursor: Cursor, selection: Selection, command: EditorCommand): EditorResult {
            openSectionsAtExecute += ShadowTrace.getCurrentSections().toList()
            return delegate.execute(document, cursor, selection, command)
        }
    }
}
