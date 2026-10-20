package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.LayoutBasis
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.FormulaTarget
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.slot
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 수식 tap 재편집의 입력 계층 분기(ADR-0290) — 손가락 tap 의 지점 아래 글자가 수식이면 커서를 놓지 않고 그 수식 자리로
 * `onFormulaTapped` 를 부른다. 지점 아래 수식 판정은 입력 계층이 받는 질의(`formulaAt` — 운영은 [EditorViewModel.formulaAt])의 결과로 정한다(여기서는 그 질의를 고정 —
 * 판정 산식 자체는 domain `FormulaPanelCommandsTest`). 실 `EditorInputLayer` 펌프를 호스팅한다([EntryRoutingTest] 와 같은 하니스).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class FormulaTapRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    private val tapped = mutableListOf<FormulaTarget>()
    private val queries = mutableListOf<Triple<PageId, PointEMU, LayoutBasis?>>()
    private var tapDispatchedCount = 0

    private fun host(formula: FormulaTarget?): EditorViewModel {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize.A5, margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(page.flow.paragraphs.first().id, 0))).asStateFlow()
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        every { editorViewModel.lastOutcome } returns MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success).asStateFlow()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(penType = PenType.PEN),
                    eraserTipConfig = PenConfig(penType = PenType.ERASER, baseWidth = 10f),
                    rotationSnapEnabled = true,
                    handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true),
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onTapDispatched = { tapDispatchedCount++ },
                    formulaAt = { pageId, point, basis -> queries += Triple(pageId, point, basis); formula },
                    onFormulaTapped = { tapped += it },
                    viewportCalculator = viewportManager,
                    viewportSizeProvider = { IntSize(nodeWidthPx.toInt(), nodeHeightPx.toInt()) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.waitForIdle()
        return editorViewModel
    }

    private fun fingerTap() {
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 300f))
            advanceEventTime(90L)
            up(0)
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `수식 위 손가락 tap 은 커서를 놓지 않고 그 수식 자리로 패널 열기를 부른다`() {
        val target = FormulaTarget(ParagraphId("p"), 3)
        val editorViewModel = host(formula = target)

        fingerTap()

        assertThat(tapped).containsExactly(target)
        assertThat(tapDispatchedCount).isEqualTo(0)
        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
    }

    @Test
    fun `대조 — 수식이 아닌 자리의 손가락 tap 은 커서를 놓고 패널을 열지 않는다`() {
        val editorViewModel = host(formula = null)
        val command = slot<EditorCommand>()
        every { editorViewModel.dispatch(capture(command)) } returns Unit

        fingerTap()

        assertThat(tapped).isEmpty()
        verify(exactly = 1) { editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
        // 지점 아래 수식 질의는 커서 배치와 같은 page · page-local 점 · 해석 문서로 물었다(두 경로의 역변환이 같다)
        val caret = (command.captured as EditorCommand.MoveCursor).target as CursorTarget.Coordinate
        assertThat(queries).containsExactly(Triple(caret.pageId, caret.pointPageLocal, caret.basis))
    }
}
