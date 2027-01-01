package com.starpiece.typen.application.viewmodel

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.RevealArea
import com.starpiece.typen.domain.editor.UndoGroupOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt

/**
 * 지우개 한 번의 문지르기가 Undo/Redo 한 단위가 되는지 — 실 편집 엔진 · Undo 스택 위에서 손글씨 ViewModel 의 지우기와
 * 문지르기 끝([HandwritingViewModel.endErasing])을 생산 경로 그대로 부른다(ADR-0297, editor Spec §10.7).
 *
 * 획 세 개(A · B · C)는 같은 페이지에 생산 확정 경로로 그린 가로 획이다(y = 200,000 · 600,000 · 700,000 EMU, x 100,000 ~
 * 900,000). 지우기 한 번이 입력 한 프레임이다 — A 만 닿는 지우개(y 200,000 · 반경 5,000), B · C 둘 다 닿는 지우개(y 650,000 ·
 * 반경 60,000), B 만 · C 만 닿는 지우개(각 y · 반경 5,000), 아무 획에도 닿지 않는 지우개(y 3,000,000).
 *
 * - **한 단위**: 두 프레임에 걸쳐 세 획을 지우고 끝내면 Undo 한 번에 셋이 돌아오고, Redo 한 번에 셋이 다시 사라진다.
 * - **흔적 없음**: 아무것도 지우지 않은 문지르기는 Undo 이력도 타자 디바운스 사슬도 건드리지 않는다.
 * - **조합과 분리**: 한글 조합 중 지우면 조합 글자와 지운 획이 각각 한 단위다.
 * - **도중 Undo**: 문지르는 도중 Undo 가 지우개 묶음을 확정하면, 같은 문지르기의 이후 지움은 새 한 단위다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class HandwritingViewModelEraseUndoGroupTest : BaseTest() {

    private lateinit var engine: EditorEngineImpl
    private lateinit var editorViewModel: EditorViewModel
    private lateinit var handwritingViewModel: HandwritingViewModel

    @Before
    fun setUp() {
        Dispatchers.resetMain()
        install(DefaultUndoStack(bufferWindowMs = 0L))
    }

    private fun install(undoStack: DefaultUndoStack) {
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        engine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
        editorViewModel = EditorViewModel(
            editorEngine = engine,
            initialDocument = layoutEngine.layoutDocument(Document.createEmpty()),
            initialBodies = MemoryBodyStore()
        )
        handwritingViewModel = HandwritingViewModel(editorViewModel)
    }

    private fun page(): PermanentPage = editorViewModel.document.value.pages.first() as PermanentPage

    private fun strokeIds(): Set<ElementId> = page().overlays.filterIsInstance<StrokeElement>().map { it.id }.toSet()

    private fun text(): String = page().flow.paragraphs.first().runs.joinToString("") { it.text }

    /** y 에 가로 획 하나를 생산 확정 경로로 그린다. */
    private fun drawAt(y: Long): StrokeElement {
        handwritingViewModel.startLiveStroke(page().id, StrokePoint(x = Emu(100_000), y = Emu(y), pressure = 0.5f, timestamp = 0L))
        handwritingViewModel.continueLiveStroke(StrokePoint(x = Emu(500_000), y = Emu(y), pressure = 0.5f, timestamp = 8L))
        handwritingViewModel.continueLiveStroke(StrokePoint(x = Emu(900_000), y = Emu(y), pressure = 0.5f, timestamp = 16L))
        return handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), Pt(2.0f))!!
    }

    private fun eraseAt(y: Long, radius: Long) =
        handwritingViewModel.eraseStrokeElementsAt(page().id, eraserCenterX = Emu(500_000L), eraserCenterY = Emu(y), eraserRadius = Emu(radius))

    private fun drawThree(): Triple<StrokeElement, StrokeElement, StrokeElement> =
        Triple(drawAt(200_000L), drawAt(600_000L), drawAt(700_000L))

    /** 두 프레임에 걸쳐 세 획을 지우고 문지르기를 끝낸다 — 첫 프레임 A, 둘째 프레임 B · C. */
    private fun rubAllThree() {
        eraseAt(200_000L, 5_000L)
        eraseAt(650_000L, 60_000L)
        handwritingViewModel.endErasing()
    }

    // ============================================================
    // 한 단위
    // ============================================================

    @Test
    fun `두 프레임에 걸쳐 지운 세 획은 Undo 한 번에 모두 돌아온다`() {
        val (a, b, c) = drawThree()
        rubAllThree()
        assertThat(strokeIds()).isEmpty()

        editorViewModel.undo()
        assertThat(strokeIds()).containsExactly(a.id, b.id, c.id)

        // 지우기가 항목 하나였다 — 한 번 더 되돌리면 마지막으로 그린 C 의 그리기가 되돌려진다.
        editorViewModel.undo()
        assertThat(strokeIds()).containsExactly(a.id, b.id)
    }

    @Test
    fun `Redo 한 번에 세 획이 모두 다시 지워지고 다시 Undo 하면 셋이 돌아온다`() {
        val (a, b, c) = drawThree()
        rubAllThree()

        editorViewModel.undo()
        editorViewModel.redo()
        assertThat(strokeIds()).isEmpty()

        editorViewModel.undo()
        assertThat(strokeIds()).containsExactly(a.id, b.id, c.id)
    }

    @Test
    fun `묶음 Undo 의 되돌림 지점은 그 페이지의 세 획 전부다`() {
        val (a, b, c) = drawThree()
        rubAllThree()

        editorViewModel.undo()

        val target = editorViewModel.revealRequest.value!!.target
        assertThat(target.ownerPageId).isEqualTo(page().id)
        val area = target.area as RevealArea.Overlays
        assertThat(area.elements.map { it.id }).containsExactly(a.id, b.id, c.id)
    }

    @Test
    fun `문지르기를 끝내면 지우개 묶음이 닫힌다`() {
        drawThree()
        eraseAt(200_000L, 5_000L)
        assertThat(engine.activeUndoGroupOwner).isEqualTo(UndoGroupOwner.ERASER)

        handwritingViewModel.endErasing()

        assertThat(engine.activeUndoGroupOwner).isNull()
    }

    // ============================================================
    // 흔적 없음
    // ============================================================

    @Test
    fun `아무것도 지우지 않은 문지르기는 Undo 이력을 늘리지 않는다`() {
        val (a, b, _) = drawThree()
        val canUndoBefore = editorViewModel.canUndo.value

        eraseAt(3_000_000L, 5_000L)
        eraseAt(3_000_000L, 5_000L)
        eraseAt(3_000_000L, 5_000L)
        handwritingViewModel.endErasing()

        assertThat(editorViewModel.canUndo.value).isEqualTo(canUndoBefore)
        // Undo 한 번이 문지르기 전 마지막 편집(C 그리기)을 되돌린다.
        editorViewModel.undo()
        assertThat(strokeIds()).containsExactly(a.id, b.id)
    }

    @Test
    fun `아무것도 지우지 않은 문지르기는 타자 디바운스 사슬을 끊지 않는다`() {
        // 고정 시각 — 두 입력 사이 경과 0 < 800 ms 라 디바운스가 성립한다.
        install(DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { 1_000L }))
        editorViewModel.dispatch(EditorCommand.InsertText("a"))

        eraseAt(3_000_000L, 5_000L)
        eraseAt(3_000_000L, 5_000L)
        eraseAt(3_000_000L, 5_000L)
        handwritingViewModel.endErasing()

        editorViewModel.dispatch(EditorCommand.InsertText("b"))
        assertThat(text()).isEqualTo("ab")

        editorViewModel.undo()
        assertWithMessage("두 글자가 한 항목 — 문지르기가 사슬을 끊지 않았다").that(text()).isEqualTo("")
    }

    @Test
    fun `대조 - 문지르기 없이 두 글자를 치면 Undo 한 번에 함께 사라진다`() {
        install(DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { 1_000L }))
        editorViewModel.dispatch(EditorCommand.InsertText("a"))
        editorViewModel.dispatch(EditorCommand.InsertText("b"))

        editorViewModel.undo()

        assertThat(text()).isEqualTo("")
    }

    // ============================================================
    // 조합과 분리
    // ============================================================

    @Test
    fun `한글 조합 중 지우면 조합 글자와 지운 획이 각각 한 단위다`() {
        val a = drawAt(200_000L)
        editorViewModel.notifyComposingStateChanged(true)
        editorViewModel.dispatch(EditorCommand.InsertText("가"))

        eraseAt(200_000L, 5_000L)
        handwritingViewModel.endErasing()
        editorViewModel.notifyComposingStateChanged(false)
        assertThat(strokeIds()).isEmpty()
        assertThat(text()).isEqualTo("가")

        editorViewModel.undo()
        assertThat(strokeIds()).containsExactly(a.id)
        assertThat(text()).isEqualTo("가")

        editorViewModel.undo()
        assertThat(text()).isEqualTo("")
        assertThat(strokeIds()).containsExactly(a.id)
    }

    // ============================================================
    // 도중 Undo
    // ============================================================

    @Test
    fun `문지르는 도중 Undo 뒤 같은 문지르기의 이후 지움은 새 한 단위다`() {
        val (a, _, _) = drawThree()

        eraseAt(200_000L, 5_000L)
        editorViewModel.undo()
        assertThat(strokeIds()).hasSize(3)

        // 같은 문지르기에서 B · C 를 두 프레임에 걸쳐 지운다.
        eraseAt(600_000L, 5_000L)
        eraseAt(700_000L, 5_000L)
        handwritingViewModel.endErasing()
        assertThat(strokeIds()).containsExactly(a.id)
        assertThat(engine.activeUndoGroupOwner).isNull()

        editorViewModel.undo()
        assertThat(strokeIds()).hasSize(3)
    }
}
