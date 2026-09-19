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
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.docunote.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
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
 * 선택 핸들 grab → 드래그 → release 어댑터 결선 — 실 [EditorInputLayer] pointerInput pump 를
 * 호스팅하고, `EditorViewModel` 은 mockk 로 `selection`/`dispatch` 만 관측한다.
 * `inputCoordinateResolver` 는 실 [ViewportManagerImpl](`TransformState.IDENTITY` · dpi 72 ·
 * margins 0 · page top 0 → EMU = px × 12,700)이라 좌표 산식을 재유도하지 않고 독립 리터럴로
 * 기대값을 고정한다.
 *
 * 핸들 anchor — end 시각 anchor 화면 px `(287.5, 287.5)`(→ 원 중심 `(300,300)`, size 25 半 12.5),
 * endFocusRef 화면 px `(280, 290)`. grabOffset = down `(300,300)` − focusRef `(280,290)` =
 * `(20,10)`.
 *
 * # pre-fix RED
 *
 * S5 이전에는 `SelectionHandleGrab`/`SelectionDragTo`/`SelectionDragEnd` 가 defensive no-op
 * placeholder 였다(S2) — `resolveHit` 도 텍스트 핸들 판정(step1.5)이 없어 down 이 항상 `Text` 로
 * 해상되고 `Panning` 으로 전이했다. 그 상태에서는 `editorViewModel.dispatch` 가 0 회이고
 * `onViewportTransform` 이 호출돼 이 테스트의 `verify(exactly = 1) { dispatch(AlignSelectionFocus) }`
 * 가 실패했다(관측: `Verification failed: call 1 of 1: ... was not called`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-mdpi")
class SelectionHandleDragAdapterTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // 원 중심 (300,300) 위 down — end 핸들 hit 거리 0.
    private val downX = 300f
    private val downY = 300f

    private fun a5PageDoc(): Document {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = TextFlow(
                listOf(
                    Paragraph(
                        id = ParagraphId.generate(),
                        format = ParagraphFormat(),
                        runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat()))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
    }

    // 화면 px → EMU(dpi 72, IDENTITY, margins 0, page top 0): EMU = px * 12_700.
    private fun endHandleAnchors(pageId: PageId): SelectionHandleAnchors = SelectionHandleAnchors(
        // start 는 이 테스트에서 hit 되지 않도록 멀리 둔다(간섭 방지).
        start = PageAnchoredPoint(pageId, PointEMU(0L, 0L)),
        end = PageAnchoredPoint(pageId, PointEMU(pxToEmu(287.5f), pxToEmu(287.5f))),
        startFocusRef = PageAnchoredPoint(pageId, PointEMU(0L, 0L)),
        endFocusRef = PageAnchoredPoint(pageId, PointEMU(pxToEmu(280f), pxToEmu(290f)))
    )

    private fun pxToEmu(px: Float): Long = Math.round(px * 12_700.0)

    @Test
    fun `handle grab then move dispatches AlignSelectionFocus once and ExtendSelection per frame then ends drag on up`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers { dispatched.add(firstArg()) }
        val dragActiveEvents = mutableListOf<Boolean>()
        var onTapDispatchedCalls = 0
        var onTextSelectionDispatchedCalls = 0

        val viewportManager = ViewportManagerImpl()
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(),
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    onTapDispatched = { onTapDispatchedCalls++ },
                    onTextSelectionDispatched = { onTextSelectionDispatchedCalls++ },
                    selectionHandleAnchorsProvider = { endHandleAnchors(pageId) },
                    onSelectionDragActiveChanged = { dragActiveEvents.add(it) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            // 1차 이동 — touchSlop 을 넘겨 grab 이 성립하는 프레임(Compose 기본 touchSlop 18dp
            //   대비 여유 있는 30px). 이 프레임의 grabOffset 은 이 프레임 위치(330,300) 기준으로
            //   산출된다(SelectionHandleGrab 은 change.position 을 downPx 로 쓴다 — grab 과
            //   dragTo 가 같은 이벤트에서 함께 산출되므로).
            moveBy(Offset(30f, 0f))
            // 2차 이동 — grab 이후의 순수 드래그 진행(추가 10px).
            moveBy(Offset(10f, 0f))
            up()
        }
        composeTestRule.waitForIdle()

        // grab — AlignSelectionFocus(End) 정확히 1회, Start 는 0회(잡은 끝만 정렬).
        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.AlignSelectionFocus(SelectionEdge.End)) }
        assertThat(dispatched.count { it is EditorCommand.AlignSelectionFocus }).isEqualTo(1)

        // grabOffset = grab 프레임 위치(330,300) − focusRef(280,290) = (50,10).
        // grab 프레임 자체의 SelectionDragTo(330,300) → target = (330,300)−(50,10) = focusRef
        //   그대로(280,290) — 무점프 보증: 잡는 순간 초기 선택이 줄지 않는다.
        val grabFrameTarget = PointEMU(pxToEmu(280f), pxToEmu(290f))
        assertThat(dispatched).contains(
            EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId, grabFrameTarget))
        )
        // 2차 이동(340,300) → target = (340,300)−(50,10) = (290,290) — grab 이후 순수 10px 진행.
        val expectedTarget = PointEMU(pxToEmu(290f), pxToEmu(290f))
        assertThat(dispatched).contains(
            EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId, expectedTarget))
        )

        // 드래그 프레임은 tap/long-press 훅을 호출하지 않는다(세션 무접촉).
        assertThat(onTapDispatchedCalls).isEqualTo(0)
        assertThat(onTextSelectionDispatchedCalls).isEqualTo(0)

        // 드래그 진행 신호 — grab 시 true, release 시 false.
        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()
    }

    @Test
    fun `tap on handle without movement does not dispatch MoveCursor or ExtendSelection`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers { dispatched.add(firstArg()) }

        val viewportManager = ViewportManagerImpl()
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(),
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    selectionHandleAnchorsProvider = { endHandleAnchors(pageId) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            up()
        }
        composeTestRule.waitForIdle()

        // 핸들 위 tap(이동 0) — 선택 무동작. MoveCursor·ExtendSelection·AlignSelectionFocus 모두 0.
        assertThat(dispatched).isEmpty()
    }

    /**
     * 드래그 중 selection 값이 dispatch 밖에서(외부 소거) collapse 되면, 다음 move 에서 더
     * 이상 ExtendSelection 을 재dispatch 하지 않고 드래그를 종료한다(값 비교 → abort → 다음
     * pumpLoop 반복이 `GestureEvent.Cancel` 을 주입 → `onSelectionDragActiveChanged(false)`).
     * `up()` 을 명시 호출하지 않고도 종료됨을 봉인한다(어댑터가 스스로 정리).
     */
    @Test
    fun `external selection collapse during drag aborts without further dispatch`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers { dispatched.add(firstArg()) }
        val dragActiveEvents = mutableListOf<Boolean>()

        val viewportManager = ViewportManagerImpl()
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(),
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    selectionHandleAnchorsProvider = { endHandleAnchors(pageId) },
                    onSelectionDragActiveChanged = { dragActiveEvents.add(it) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        // grab 성립(1차 이동, slop 초과).
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            moveBy(Offset(30f, 0f))
        }
        composeTestRule.waitForIdle()
        assertThat(dragActiveEvents).containsExactly(true).inOrder()
        val dispatchedBeforeCollapse = dispatched.size

        // 외부 소거 — dispatch 를 거치지 않고 selection 을 collapse 로 바꾼다(값 비교 대상).
        selectionFlow.value = Selection.collapsed(Cursor(ParagraphId.generate(), 0))

        // 다음 move — 어댑터가 값 변화를 관측해 abort 하고 즉시 Cancel 로 정리되어야 한다(추가 dispatch 없음).
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveBy(Offset(10f, 0f))
        }
        composeTestRule.waitForIdle()

        assertThat(dispatched.size).isEqualTo(dispatchedBeforeCollapse)
        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()
    }
}
