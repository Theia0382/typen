package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.Page
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.PageMargins
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.document.model.Paragraph
import com.starpiece.typen.domain.document.model.ParagraphFormat
import com.starpiece.typen.domain.document.model.ParagraphId
import com.starpiece.typen.domain.document.model.Run
import com.starpiece.typen.domain.document.model.RunId
import com.starpiece.typen.domain.document.model.TextFlow
import com.starpiece.typen.domain.document.model.TextFormat
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.SelectionEdge
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.domain.handwriting.model.PenType
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.compose.screens.input.TextSelectionGestureSession
import com.starpiece.typen.presentation.compose.screens.input.endSelectionDrag
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.input.InputMode
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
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
 * `SelectionHandleGrab`/`SelectionDragTo`/`SelectionDragEnd` 가 defensive no-op placeholder 이고
 * `resolveHit` 도 텍스트 핸들 판정(step1.5)이 없는 구현에서는 down 이 항상 `Text` 로 해상되고
 * `Panning` 으로 전이했다. 그 상태에서는 `editorViewModel.dispatch` 가 0 회이고
 * `onViewportTransform` 이 호출돼 이 테스트의 `verify(exactly = 1) { dispatch(AlignSelectionFocus) }`
 * 가 실패했다(관측: `Verification failed: call 1 of 1: ... was not called`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-mdpi")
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

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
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
            //   대비 여유 있는 30px). grabOffset 은 down 위치(300,300) 기준으로 고정된다
            //   ([TextSelectionGestureSession.downPx], editor Spec §24.9) —
            //   grab 이 이 move 프레임에서 성립해도 오프셋 기준은 이 프레임 위치가 아니다.
            moveBy(Offset(30f, 0f))
            // 2차 이동 — grab 이후의 순수 드래그 진행(추가 10px).
            moveBy(Offset(10f, 0f))
            up()
        }
        composeTestRule.waitForIdle()

        // grab — AlignSelectionFocus(End) 정확히 1회, Start 는 0회(잡은 끝만 정렬).
        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.AlignSelectionFocus(SelectionEdge.End)) }
        assertThat(dispatched.count { it is EditorCommand.AlignSelectionFocus }).isEqualTo(1)

        // grabOffset = down(300,300) − focusRef(280,290) = (20,10).
        // grab 프레임의 SelectionDragTo(330,300) → target = (330,300)−(20,10) = (310,290) —
        //   down→slop 이동 벡터(30px)가 소실되지 않고 그대로 반영된다(무점프 보증은 down 자체가
        //   기준이라는 뜻이지, grab 프레임이 focusRef 로 스냅한다는 뜻이 아니다).
        val grabFrameTarget = PointEMU(pxToEmu(310f), pxToEmu(290f))
        assertThat(dispatched).contains(
            EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId, grabFrameTarget))
        )
        // focusRef 그대로(280,290)로 스냅하는 구현이 아님을 명시로 배제한다.
        val focusRefSnapTarget = PointEMU(pxToEmu(280f), pxToEmu(290f))
        assertThat(dispatched).doesNotContain(
            EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId, focusRefSnapTarget))
        )
        // 2차 이동(340,300) → target = (340,300)−(20,10) = (320,290).
        val expectedTarget = PointEMU(pxToEmu(320f), pxToEmu(290f))
        assertThat(dispatched).contains(
            EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId, expectedTarget))
        )

        // 드래그 프레임은 tap/long-press 훅을 호출하지 않는다(세션 무접촉).
        assertThat(onTapDispatchedCalls).isEqualTo(0)
        assertThat(onTextSelectionDispatchedCalls).isEqualTo(0)

        // 드래그 진행 신호 — grab 시 true, release 시 false.
        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()
    }

    /**
     * 핸들 위에서 누른 뒤 [moveSteps] 만큼 끌고 뗀다 — 커서 · 선택 변경 직전 훅(`onSelectionChanging`)과 dispatch 를 한
     * 순서 기록에 남긴다. [imeSessionActive] 는 입력 계층이 읽는 IME 세션 활성 축의 값이다.
     */
    private fun runHandleGesture(moveSteps: List<Offset>, imeSessionActive: Boolean = true): List<String> {
        val document = a5PageDoc()
        val pageId = document.pages.first().id
        val events = mutableListOf<String>()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        every { editorViewModel.dispatch(any()) } answers { events += "dispatch:${firstArg<EditorCommand>()::class.simpleName}" }
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    imeSessionActiveProvider = { imeSessionActive },
                    onSelectionChanging = { events += "selectionChanging" },
                    selectionHandleAnchorsProvider = { endHandleAnchors(pageId) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            moveSteps.forEach { moveBy(it) }
            up()
        }
        composeTestRule.waitForIdle()
        return events
    }

    @Test
    fun `handle grab and drag do not call the selection change hook`() {
        val events = runHandleGesture(listOf(Offset(30f, 0f), Offset(10f, 0f)))

        // 핸들 잡기 · 끌기는 편집형 칸을 확정하지 않는다 — 정렬 · 확장만 나간다. 끌기 프레임이 실제로 돌았음을 함께 확인한다.
        assertThat(events).doesNotContain("selectionChanging")
        assertThat(events.first()).isEqualTo("dispatch:AlignSelectionFocus")
        assertThat(events).contains("dispatch:ExtendSelection")
    }

    @Test
    fun `handle drag while the IME session is inactive neither calls the hook nor extends the selection`() {
        // 편집형 칸이 focus 를 쥔 동안처럼 IME 세션이 꺼져 있으면, 잡기는 정렬까지 가고 끌기는 첫 진행 프레임의
        //   외부 소거 관측(세션 비활성)에서 접혀 선택을 넓히지 않는다 — 칸 편집은 그대로 이어진다.
        val events = runHandleGesture(listOf(Offset(30f, 0f), Offset(10f, 0f), Offset(10f, 0f)), imeSessionActive = false)

        assertThat(events).containsExactly("dispatch:AlignSelectionFocus")
    }

    @Test
    fun `handle tap without movement does not call the selection change hook`() {
        val events = runHandleGesture(emptyList())

        assertThat(events).isEmpty()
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

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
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
     * 핸들 위 Timeout(길게 눌러 유지, 이동 없이 [longPressTimeoutMillis] 경과)도
     * `SelectionHandleGrab` 을 산출한다(`DefaultGestureEngine` 의 Timeout 분기 — slop 초과 즉시
     * 진입과 별개의 진입점). 그 뒤 이동하면 slop 초과 즉시 진입과 동일하게 `AlignSelectionFocus`
     * 1 회 + `ExtendSelection` 1 회가 dispatch 된다 — 핸들 위 long-press 유지는 커서 이동이
     * 아니라 드래그 arm 이므로 `MoveCursor` 는 dispatch 되지 않는다.
     */
    @Test
    fun `handle held past the long-press timeout then moved grabs and extends selection`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id
        val longPressTimeoutMillis = android.view.ViewConfiguration.getLongPressTimeout().toLong()

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers { dispatched.add(firstArg()) }

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    selectionHandleAnchorsProvider = { endHandleAnchors(pageId) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
        }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveBy(Offset(10f, 0f))
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(dispatched.count { it is EditorCommand.AlignSelectionFocus }).isEqualTo(1)
        assertThat(dispatched.count { it is EditorCommand.ExtendSelection }).isEqualTo(1)
        assertThat(dispatched.none { it is EditorCommand.MoveCursor }).isTrue()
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

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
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

    /**
     * ⓑ leg — 세션 항의 변별력. `selectionFlow` 는 collapsed 로 바뀌지 않아도(값 비교 항은
     * 통과) `imeSessionActiveProvider` 가 grab 뒤 `false` 로 전환되면 그 자체로 다음 move 에서
     * abort 한다(①의 두 술어는 `∨` — 값 비교 항 없이 세션 항 단독으로도 성립해야 한다).
     */
    @Test
    fun `ime session deactivation during drag aborts without further dispatch`() {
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
        var imeSessionActive = true

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    imeSessionActiveProvider = { imeSessionActive },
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
        val dispatchedBeforeDeactivation = dispatched.size

        // 세션 비활성 — selection 값은 그대로(비-collapsed)인데 세션만 내려간다.
        imeSessionActive = false

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveBy(Offset(10f, 0f))
        }
        composeTestRule.waitForIdle()

        assertThat(dispatched.size).isEqualTo(dispatchedBeforeDeactivation)
        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()
    }

    /**
     * 대조 leg — 자기 산물(dispatch 가 유발한) collapse 는 값 비교 항이 "다르다"로 오판하지
     * 않는다. mock 의 `dispatch` answer 가 매 `ExtendSelection` 직후 `selectionFlow` 를 그
     * 값으로 동기 갱신한다(실 VM 의 반영을 흉내) — [TextSelectionGestureSession
     * .lastSelfSelection] 이 그 갱신된 값을 그대로 포착하므로, 다음 프레임의 값 비교는 항상
     * "같다"가 되어 abort 하지 않고 계속 dispatch 한다.
     */
    @Test
    fun `self-dispatched selection change during drag does not abort the session`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers {
            val command = firstArg<EditorCommand>()
            dispatched.add(command)
            if (command is EditorCommand.ExtendSelection) {
                // 자기 산물 — collapsed 로 바뀌어도 "같은 값"으로 다음 프레임에 관측되게 한다.
                selectionFlow.value = Selection.collapsed(Cursor(ParagraphId.generate(), 0))
            }
        }
        val dragActiveEvents = mutableListOf<Boolean>()

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    selectionHandleAnchorsProvider = { endHandleAnchors(pageId) },
                    onSelectionDragActiveChanged = { dragActiveEvents.add(it) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        // grab 성립(1차 이동, slop 초과) — 이 프레임의 ExtendSelection 이 이미 selectionFlow 를
        //   collapsed 로 자기 갱신한다.
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            moveBy(Offset(30f, 0f))
        }
        composeTestRule.waitForIdle()
        assertThat(dragActiveEvents).containsExactly(true).inOrder()
        val dispatchedAfterGrab = dispatched.size

        // 다음 move — selection 이 collapsed 라도 자기 산물이므로 abort 하지 않고 계속
        //   dispatch 해야 한다.
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveBy(Offset(10f, 0f))
        }
        composeTestRule.waitForIdle()

        assertThat(dispatched.size).isGreaterThan(dispatchedAfterGrab)
        assertThat(dragActiveEvents).containsExactly(true).inOrder()
    }

    /** 실 입력 계층에서 끝 핸들을 30 px 끌어 드래그를 성립시킨 채 둔다. 진행 신호와 dispatch 를 기록으로 돌려준다. */
    private fun startHandleDrag(): Pair<List<Boolean>, List<EditorCommand>> {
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
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(),
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = mockk(relaxed = true),
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    selectionHandleAnchorsProvider = { endHandleAnchors(pageId) },
                    onSelectionDragActiveChanged = { dragActiveEvents.add(it) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(downX, downY))
            moveBy(0, Offset(30f, 0f))
        }
        composeTestRule.waitForIdle()
        assertThat(dragActiveEvents).containsExactly(true)
        assertThat(dispatched.count { it is EditorCommand.ExtendSelection }).isEqualTo(1)
        return dragActiveEvents to dispatched
    }

    @Test
    fun `second finger during a handle drag lowers the drag signal before the fingers are lifted`() {
        val (dragActiveEvents, dispatched) = startHandleDrag()
        val dispatchedBefore = dispatched.size

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(1, Offset(450f, 500f))
            moveBy(1, Offset(20f, 0f))
        }
        composeTestRule.waitForIdle()

        // 손을 떼기 전 — 드래그 진행 신호는 두 번째 손가락이 닿은 프레임에 내려가고 선택은 더 늘지 않는다.
        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()
        assertThat(dispatched).hasSize(dispatchedBefore)
    }

    @Test
    fun `system cancel during a handle drag lowers the drag signal and dispatches nothing more`() {
        val (dragActiveEvents, dispatched) = startHandleDrag()
        val dispatchedBefore = dispatched.size

        composeTestRule.onNodeWithTag(tag).performTouchInput { cancel() }
        composeTestRule.waitForIdle()

        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()
        assertThat(dispatched).hasSize(dispatchedBefore)
    }

    /**
     * G26 — `pointerInput(fingerAsPenEnabled, inputMode, penConfig, elementControllers)` 의
     * key 에 `inputMode` 가 있어, 드래그 진행 중 다른 [InputMode] 로 전환되면 그 gesture 의
     * coroutine 자체가 취소된다. try/finally 로 감싼 [endSelectionDrag] 해제 보증
     * ([TextSelectionGestureSession])이 취소로도 반드시 실행돼 드래그 진행 신호가 내려가야
     * 한다(그렇지 않으면 텍스트 컨텍스트 메뉴 게이트가 영구히 닫힌 채 남는다). 이어 TextInput
     * 으로 복귀하면 새 pointerInput coroutine 이 정상 재기동해 새 grab 이 성립함을 확인한다.
     */
    @Test
    fun `switching input mode during a drag cancels the coroutine and still lowers the drag signal`() {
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

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)
        val inputModeState = mutableStateOf<InputMode>(InputMode.TextInput)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = inputModeState.value,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(),
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    selectionHandleAnchorsProvider = { endHandleAnchors(pageId) },
                    onSelectionDragActiveChanged = { dragActiveEvents.add(it) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        // grab 성립(1차 이동, slop 초과) — release 하지 않고 arm 을 유지한다.
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            moveBy(Offset(30f, 0f))
        }
        composeTestRule.waitForIdle()
        assertThat(dragActiveEvents).containsExactly(true).inOrder()

        // ShapeDrawing 으로 전환 — key 변경으로 이 gesture 의 coroutine 이 취소된다.
        composeTestRule.runOnIdle { inputModeState.value = InputMode.ShapeDrawing }
        composeTestRule.waitForIdle()

        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()

        // 물리 포인터는 아직 눌려 있다(취소는 coroutine 의 일이지 손가락의 일이 아니다) — 같은
        //   pointerId 로 새 down 을 넣으려면 먼저 떼야 한다(주입기 규칙: 진행 중 gesture 에 DOWN
        //   금지). 이 up 은 재기동된 ShapeDrawing coroutine 의 awaitFirstDown 이 무시하는
        //   비-down 이벤트라 신호에 아무것도 더하지 않는다.
        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()

        // TextInput 복귀 — 새 pointerInput coroutine 이 정상 재기동해 새 grab 이 성립한다.
        composeTestRule.runOnIdle { inputModeState.value = InputMode.TextInput }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            moveBy(Offset(30f, 0f))
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(dragActiveEvents).containsExactly(true, false, true, false).inOrder()
    }
}
