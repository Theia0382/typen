package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.document.Emu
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
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.compose.screens.input.SelectionDragSession
import com.starpiece.typen.presentation.compose.screens.input.TextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.edgeTickPointer
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.gesture.GestureState
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 텍스트 선택 드래그 중 뷰포트 가장자리 자동 스크롤 — pumpLoop tick 래퍼·[TextInputHandler.dragTo]
 * edge 갈래·armed-by-exit·문서 끝 clamp 가드.
 *
 * # 조립 — 어댑터 단위(하네스는 [SelectionHandleDragAdapterTest] 동형)
 *
 * 실 [EditorInputLayer] pointerInput 펌프를 bare `Box` 위에 호스팅하고, `EditorViewModel` 은
 * mockk 로 `selection`/`dispatch` 만 관측한다(비-collapsed selection 고정값 — 매 프레임 값이
 * 바뀌지 않아 외부 소거 오판 없음). `selectionHandleAnchorsProvider` 는 이 파일이 원하는
 * 화면 px 위치에 End 핸들 원 중심이 정확히 오도록 EMU 좌표를 역산한 고정값을 반환한다
 * ([fixedEndHandleAnchors]) — 실 텍스트 measurement 를 거치지 않으므로 좌표를 정수 px 로 완전히
 * 통제한다. `viewportCalculator`/`viewportSizeProvider` 는 실 [ViewportManagerImpl] +
 * 고정 [IntSize] 를 배선해, 가장자리 자동 스크롤이 만드는 `TransformState.offsetY` 변화를
 * 그대로 관측한다(`onViewportTransform` 콜백이 호출 횟수까지 셀 수 있는 유일한 지점 — 실
 * [EditorScreenHost] 종단 호스팅으로는 이 계측이 불가능하다).
 *
 * # 리터럴 산식(수기 — `TextSelectionEdgeScroll` 심볼로 산출하지 않는다)
 *
 * 밴드 폭 48px, 뷰포트 바닥까지 거리 10px 인 지점에서: penetration = (48−10)/48 = 0.791667,
 * 속도 = 300 + (1500−300)×0.791667 = 1250 px/s(density=1, mdpi), 8ms tick 당 스텝 =
 * 1250×8/1000 = 10px. 10 회 tick(80ms) 뒤 누적 이동 = **100px**.
 *
 * # tick 시각 소스(주입 시계)
 *
 * tick 프레임의 Δt 는 명목 8ms 가 아니라 `EditorInputLayer(tickClock = …)` 로 주입한 시계의 실
 * 경과다(renderer Spec §22 "Δt 적분"). 위 100px 리터럴은 `{ mainClock.currentTime }` 을 주입했을 때
 * 성립한다 — compose-ui-test 는 이벤트 시각을 `mainClock` 축으로 찍고 `advanceTimeBy(80)` 은
 * 타임아웃을 정확히 8ms 간격으로 재개시키므로 tick 마다 dt=8 이다. 주입 시계가 명목보다 더
 * 흘렀을 때의 리터럴(24ms → 30px, 200ms → 상한 32ms → 40px)은 아래 시계 override 두 leg 가
 * 봉인한다.
 *
 * @see EditorInputLayer
 * @see com.starpiece.typen.presentation.compose.screens.layers.SelectionHandleDragAdapterTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-mdpi")
class TextSelectionEdgeScrollGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    // G41 스코프 leg 의 ElementTransformController stateIn 용 — select 는 MutableStateFlow 동기
    // 대입이라 이 스코프의 dispatcher 선택은 결과에 영향 없다(Unconfined 로 충분,
    // [TextLongPressExecuteGuardTest] 동형).
    private val controllerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDownScope() {
        controllerScope.cancel()
    }

    private val dpi = 72f
    private val tag = "edgeScrollInputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    /** 화면 px → EMU(dpi 72, IDENTITY, margins 0, page top 0): EMU = px × 12,700. */
    private fun pxToEmu(px: Float): Long = Math.round(px * 12_700.0)

    /** 폭 400px(임의) × [heightPx] 단일 단락 [PermanentPage] 1 개 문서. */
    private fun tallPageDoc(heightPx: Float, overlays: List<PageElement> = emptyList()): Document {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = Emu(pxToEmu(400f)), heightEmu = Emu(pxToEmu(heightPx))),
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = overlays,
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

    /**
     * End 핸들 원 중심이 정확히 [circleCenterPx] 에 오도록 역산한 고정 anchor — 원 중심은
     * `anchor + (12.5, 12.5)`(size=25px, density=1) 이므로 anchor = center − (12.5, 12.5).
     * `endFocusRef` 는 grab 오프셋 계산 기준점인데, 이 값도 [circleCenterPx] 와 동일하게 둬
     * grabOffset = down − focusRef = 0(target = pointerPx 그대로)이 되게 한다.
     * Start 는 이 파일의 어느 테스트도 hit 하지 않도록 원점에 멀리 둔다.
     */
    private fun fixedEndHandleAnchors(pageId: PageId, circleCenterPx: Offset): SelectionHandleAnchors {
        val anchorPx = Offset(circleCenterPx.x - 12.5f, circleCenterPx.y - 12.5f)
        return SelectionHandleAnchors(
            start = PageAnchoredPoint(pageId, PointEMU(Emu(0L), Emu(0L))),
            end = PageAnchoredPoint(pageId, PointEMU(Emu(pxToEmu(anchorPx.x)), Emu(pxToEmu(anchorPx.y)))),
            startFocusRef = PageAnchoredPoint(pageId, PointEMU(Emu(0L), Emu(0L))),
            endFocusRef = PageAnchoredPoint(pageId, PointEMU(Emu(pxToEmu(circleCenterPx.x)), Emu(pxToEmu(circleCenterPx.y))))
        )
    }

    /** `onViewportTransform` 호출 값·횟수를 함께 관측하는 캡처 — 어댑터 pan write 오라클. */
    private class TransformProbe {
        var state: TransformState = TransformState.IDENTITY
        var callCount: Int = 0
    }

    private fun mockNonCollapsedEditorViewModel(): EditorViewModel {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        return editorViewModel
    }

    /** G41 스코프 leg 용 — px 사각형([left]~[right], [top]~[bottom])을 EMU 로 환산한 도형. */
    private fun shapeAt(left: Float, top: Float, right: Float, bottom: Float): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(pxToEmu(left)), Emu(pxToEmu(top)), Emu(pxToEmu(right)), Emu(pxToEmu(bottom))),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(Emu(pxToEmu(left)), Emu(pxToEmu(top))), PointEMU(Emu(pxToEmu(right)), Emu(pxToEmu(bottom))))
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    private fun mount(
        circleCenterPx: Offset,
        contentHeightPx: Float,
        probe: TransformProbe,
        editorViewModel: EditorViewModel,
        dragActiveEvents: MutableList<Boolean>,
        tickClock: () -> Long = { composeTestRule.mainClock.currentTime }
    ): PageId {
        val document = tallPageDoc(contentHeightPx)
        val pageId = document.pages.first().id
        val anchors = fixedEndHandleAnchors(pageId, circleCenterPx)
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
                    transformStateProvider = { probe.state },
                    dpi = dpi,
                    tickClock = tickClock,
                    onViewportTransform = {
                        probe.state = it
                        probe.callCount++
                    },
                    viewportCalculator = viewportManager,
                    viewportSizeProvider = { IntSize(nodeWidthPx.toInt(), nodeHeightPx.toInt()) },
                    selectionHandleAnchorsProvider = { anchors },
                    onSelectionDragActiveChanged = { dragActiveEvents.add(it) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        return pageId
    }

    /**
     * tick 반복 뒤 이벤트 배달 프로브 — `withTimeoutOrNull(TICK_MS){ awaitPointerEvent() }` 를
     * 한 제스처 안에서 여러 번
     * 반복해도(정지 손가락 tick) 그 뒤에 오는 실 포인터 이벤트(move·up)가 정상 배달되는지.
     *
     * 밴드 안(바닥에서 10px)에서 grab 한 뒤 `mainClock.autoAdvance = false` 로 tick 3 회(24ms)를
     * 강제하고, 그 직후 실 `moveBy`(위로 5px, 여전히 밴드 안)와 `up()` 이 예외·행 없이 정상
     * 처리됨을 확인한다 — tick 뒤에도 `onSelectionDragActiveChanged(false)` 가 정확히 도달하면
     * (release 가 이 콜백을 낸다) 반복 tick 이 이후 이벤트 배달을 막지 않았다는 뜻이다.
     */
    @Test
    fun `tick 반복 후 실 이벤트가 정상 배달된다`() {
        val editorViewModel = mockNonCollapsedEditorViewModel()
        val probe = TransformProbe()
        val dragActiveEvents = mutableListOf<Boolean>()
        // 시작 지점: 밴드 밖(600,600) → grab 프레임에서 armed=true.
        mount(Offset(300f, 600f), contentHeightPx = 3000f, probe = probe, editorViewModel = editorViewModel, dragActiveEvents = dragActiveEvents)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(300f, 600f))
            moveBy(Offset(30f, 0f)) // slop 초과 → grab, 여전히 밴드 밖(600,600 근방).
            moveBy(Offset(0f, 590f)) // 밴드 진입(바닥에서 10px) — 이 프레임은 스텝 0.
        }
        composeTestRule.waitForIdle()
        assertThat(probe.callCount).isEqualTo(0)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(24L) // tick 3 회(8ms × 3).
        composeTestRule.waitForIdle()
        assertWithMessage("tick 3 회가 pan 을 만들지 못했다(callCount=${probe.callCount})")
            .that(probe.callCount).isGreaterThan(0)

        // tick 뒤 실 move — 반복 tick 이 이후 이벤트 배달을 막지 않아야 한다.
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveBy(Offset(0f, -5f))
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertWithMessage("tick 반복 뒤 실 move·up 이 배달되지 못했다(dragActiveEvents=$dragActiveEvents)")
            .that(dragActiveEvents).containsExactly(true, false).inOrder()
    }

    /**
     * edge 자동 스크롤 tick — 문서 끝에서 먼 위치(밴드 밖 → 밴드 진입) 뒤 10 회 tick(80ms)이
     * 정확히 100px(수기 리터럴, 클래스 KDoc 산식) 을 pan 한다.
     *
     * pre-fix RED — [TextInputHandler.dragTo] 가 armed 전이만 관측하고 스텝을 적용하지 않는
     * 구현(`bandPx = 0f` 하드코딩, `InputViewportWriter.apply` 미호출)에서는 이 가드가 그 상태에서
     * `probe.callCount == 0`(스크롤 전혀 없음)으로 실패했다(실측: RED).
     */
    @Test
    fun `밴드 진입 뒤 10회 tick 이 100px 를 pan 한다`() {
        val editorViewModel = mockNonCollapsedEditorViewModel()
        val probe = TransformProbe()
        val dragActiveEvents = mutableListOf<Boolean>()
        mount(Offset(300f, 600f), contentHeightPx = 3000f, probe = probe, editorViewModel = editorViewModel, dragActiveEvents = dragActiveEvents)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(300f, 600f))
            moveBy(Offset(30f, 0f)) // 밴드 밖(330,600) — armed=true.
            moveBy(Offset(0f, 590f)) // 밴드 진입(330,1190 — 바닥까지 10px) — 스텝 0.
        }
        composeTestRule.waitForIdle()
        assertWithMessage("밴드 진입 프레임 자체가 스텝을 냈다(스텝은 0 이어야 한다)")
            .that(probe.state.offsetY).isEqualTo(Px(0f))

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(80L) // tick 10 회(8ms × 10).
        composeTestRule.waitForIdle()

        assertWithMessage("10 회 tick 뒤 offsetY 가 100px(±0.5) 이어야 한다 — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY.value.toDouble()).isWithin(0.5).of(100.0)

        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /**
     * tick 의 Δt 는 명목 8ms 가 아니라 **주입 시계의 실 경과**다(renderer Spec §22 "Δt 적분").
     *
     * 밴드 진입 프레임이 타이머를 이벤트 시각 `T`(= 진입 직후의 `mainClock.currentTime`, 같은 축)로
     * 기동한 뒤, 주입 시계만 `T + 24` 로 옮기고 가상 시계를 정확히 8ms(`ignoreFrameDuration = true`
     * — 기본 전진은 16ms 프레임 배수로 올림돼 tick 이 2 회 돈다) 전진시켜 tick 을 **정확히 1 회**
     * 발화시킨다. tick 이 주입 시계를 읽으면 dt = 24 → 스텝 = 1250 × 24 / 1000 = **30px**(수기).
     * 명목 Δt 구현은 dt = 8 → 10px 이다.
     *
     * 이어서 시계를 `T + 32` 로 옮기고 8ms 를 더 전진시키면(두 번째 tick) 타이머가 직전 tick 의
     * 주입 시각 `T + 24` 로 재동기돼 있으므로 dt = 8 → +10px, 누적 **40px** — tick 의 시각이
     * 타이머의 새 기준이 됨(실 이동 이벤트와 같은 축에서 이어 적분)을 함께 봉인한다.
     *
     * 실기기 대응: 8ms 명목의 실 tick 주기는 10~11ms 이고 약 8Hz 의 +30ms 정지가 얹힌다 — 명목 Δt
     * 는 이 실 경과를 버려 실효 속도가 명목의 59~64% 로 떨어졌다. 이 leg 은 그 결손이 사라지는
     * 계약(실 경과 적분)을 리터럴로 고정한다.
     *
     * pre-fix RED — tick 시각을 `lastEdgeStepUptimeMs + TICK_MS` 명목으로 산출하던 구현에서는
     * 첫 단언이 `expected 30.0 but was 10.0` 으로 실패했다(실측: RED, 주입 시계가 무시된다).
     */
    @Test
    fun `tick 의 Δt 는 명목이 아니라 주입 시계의 실 경과다`() {
        val editorViewModel = mockNonCollapsedEditorViewModel()
        val probe = TransformProbe()
        val dragActiveEvents = mutableListOf<Boolean>()
        var clockOverride: Long? = null
        mount(
            Offset(300f, 600f), contentHeightPx = 3000f, probe = probe, editorViewModel = editorViewModel,
            dragActiveEvents = dragActiveEvents,
            tickClock = { clockOverride ?: composeTestRule.mainClock.currentTime }
        )

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(300f, 600f))
            moveBy(Offset(30f, 0f)) // 밴드 밖(330,600) — armed=true.
            moveBy(Offset(0f, 590f)) // 밴드 진입(330,1190) — 타이머 기동(스텝 0), 시각 T.
        }
        composeTestRule.waitForIdle()
        assertThat(probe.state.offsetY).isEqualTo(Px(0f))
        // 진입 이벤트 시각 T — compose-ui-test 는 flush 시 mainClock 을 이벤트 시각까지 전진시킨다.
        val entryTimeMs = composeTestRule.mainClock.currentTime

        // 주입 시계만 24ms 앞으로 — 가상 시계 8ms 전진으로 tick 1 회.
        clockOverride = entryTimeMs + 24L
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(8L, ignoreFrameDuration = true)
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 8ms 전진으로 tick 이 정확히 1 회(write 1 회) 돌아야 한다(callCount=${probe.callCount})")
            .that(probe.callCount).isEqualTo(1)
        assertWithMessage("tick 의 Δt 는 주입 시계의 실 경과(24ms → 30px) 여야 한다 — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY.value.toDouble()).isWithin(0.5).of(30.0)

        // 두 번째 tick — 타이머 기준은 직전 tick 의 주입 시각(T+24). 시계 T+32 → dt=8 → +10px.
        clockOverride = entryTimeMs + 32L
        composeTestRule.mainClock.advanceTimeBy(8L, ignoreFrameDuration = true)
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 두 번째 8ms 전진으로 write 가 1 회 더(총 2 회) 있어야 한다(callCount=${probe.callCount})")
            .that(probe.callCount).isEqualTo(2)
        assertWithMessage("두 번째 tick 은 직전 tick 시각을 기준으로 dt=8 → 누적 40px 여야 한다 — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY.value.toDouble()).isWithin(0.5).of(40.0)

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /**
     * 인접 대조 — 주입 시계의 경과가 상한(32ms)을 넘으면 그 상한만 적분한다(긴 정지·GC 뒤 점프 방지).
     *
     * 진입 시각 `T` 뒤 시계를 `T + 200` 으로 옮기고 tick 1 회 → dt = clamp(200, 0, 32) = 32 →
     * 스텝 = 1250 × 32 / 1000 = **40px**(수기). 무제한 적분이면 250px, 명목 Δt 면 10px.
     *
     * pre-fix RED — 명목 Δt 구현에서 `expected 40.0 but was 10.0` 으로 실패했다(실측: RED).
     */
    @Test
    fun `주입 시계 경과가 상한을 넘으면 32ms 만 적분한다`() {
        val editorViewModel = mockNonCollapsedEditorViewModel()
        val probe = TransformProbe()
        val dragActiveEvents = mutableListOf<Boolean>()
        var clockOverride: Long? = null
        mount(
            Offset(300f, 600f), contentHeightPx = 3000f, probe = probe, editorViewModel = editorViewModel,
            dragActiveEvents = dragActiveEvents,
            tickClock = { clockOverride ?: composeTestRule.mainClock.currentTime }
        )

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(300f, 600f))
            moveBy(Offset(30f, 0f))
            moveBy(Offset(0f, 590f)) // 밴드 진입 — 타이머 기동, 시각 T.
        }
        composeTestRule.waitForIdle()
        val entryTimeMs = composeTestRule.mainClock.currentTime

        clockOverride = entryTimeMs + 200L
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(8L, ignoreFrameDuration = true)
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — tick 이 정확히 1 회 돌아야 한다(callCount=${probe.callCount})")
            .that(probe.callCount).isEqualTo(1)
        assertWithMessage("200ms 경과는 상한 32ms 로 잘려 40px 여야 한다(무제한이면 250px, 명목이면 10px) — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY.value.toDouble()).isWithin(0.5).of(40.0)

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /**
     * 정지 손가락에서도 tick 마다 [EditorCommand.ExtendSelection] 을 재-dispatch 해 선택이 계속
     * 자라야 한다(포인터 px 는 고정이어도 pan 으로 그 지점의 문서 좌표가 바뀐다) — 매 dispatch
     * 대상의 page-local Y(EMU) 가 tick 을 거듭할수록 단조 증가함으로 이를 확인한다(문단 경계가
     * 없는 단일 문단 fixture 라 문단 전이 자체는 관측하지 않는다 — 세로 좌표 성장이 오라클).
     */
    @Test
    fun `tick 마다 ExtendSelection 목표 Y 가 단조 증가한다`() {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers { dispatched.add(firstArg()) }
        val probe = TransformProbe()
        val dragActiveEvents = mutableListOf<Boolean>()
        mount(Offset(300f, 600f), contentHeightPx = 3000f, probe = probe, editorViewModel = editorViewModel, dragActiveEvents = dragActiveEvents)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(300f, 600f))
            moveBy(Offset(30f, 0f))
            moveBy(Offset(0f, 590f))
        }
        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(80L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()

        val targetYs = dispatched
            .filterIsInstance<EditorCommand.ExtendSelection>()
            .map { (it.target as CursorTarget.Coordinate).pointPageLocal.y }
        assertWithMessage("전제 — tick 이 ExtendSelection 을 여러 회 내지 못했다(count=${targetYs.size})")
            .that(targetYs.size).isAtLeast(5)
        for (i in 1 until targetYs.size) {
            assertWithMessage("targetYs[$i]=${targetYs[i]} 가 이전(${targetYs[i - 1]}) 보다 커야 한다 — 전체=$targetYs")
                .that(targetYs[i].value).isGreaterThan(targetYs[i - 1].value)
        }
    }

    /**
     * 문서 끝 clamp — pan 이 `maxOffsetY`(주축 상한 cumulativeContentHeightPx − viewportHeightPx/2 =
     * 3000 − 600 = 2400 — 화면 세로 중앙이 문서 끝, [ViewportManagerImpl.constrainTransform] 의
     * 주축 clamp 산식, 이 파일이 재유도하지 않고 클래스 문서 높이·뷰포트 높이로 직접 계산한 값)에 도달하면
     * 그 값에 고정되고, 그 뒤 tick 은 `onViewportTransform` 을 추가 호출하지 않는다
     * (`InputViewportWriter.apply(skipIfUnchanged = true)`).
     */
    @Test
    fun `문서 끝에서 offsetY 가 clamp 되고 추가 write 가 없다`() {
        val editorViewModel = mockNonCollapsedEditorViewModel()
        val probe = TransformProbe()
        val dragActiveEvents = mutableListOf<Boolean>()
        mount(Offset(300f, 600f), contentHeightPx = 3000f, probe = probe, editorViewModel = editorViewModel, dragActiveEvents = dragActiveEvents)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(300f, 600f))
            moveBy(Offset(30f, 0f))
            moveBy(Offset(0f, 590f))
        }
        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        // 300 회 tick(2400ms) — 10px/tick 무제한 누적이면 출발 offsetY 0 에서 3000px, maxOffsetY(2400)
        //   를 넘겨 확실히 clamp.
        composeTestRule.mainClock.advanceTimeBy(2_400L)
        composeTestRule.waitForIdle()

        val maxOffsetY = 3000f - 1200f / 2f
        assertWithMessage("clamp 도달 뒤 offsetY 가 maxOffsetY(${maxOffsetY}) 여야 한다 — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY.value.toDouble()).isWithin(0.01).of(maxOffsetY.toDouble())
        val callsAtClamp = probe.callCount

        // 추가 10 회 tick — 이미 clamp 된 뒤라 write 가 하나도 없어야 한다(`skipIfUnchanged`).
        composeTestRule.mainClock.advanceTimeBy(80L)
        composeTestRule.waitForIdle()

        assertWithMessage("clamp 뒤 추가 tick 이 onViewportTransform 을 또 불렀다(전=$callsAtClamp, 후=${probe.callCount})")
            .that(probe.callCount).isEqualTo(callsAtClamp)
        assertWithMessage("clamp 뒤 offsetY 가 변해서는 안 된다 — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY.value.toDouble()).isWithin(0.01).of(maxOffsetY.toDouble())

        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /**
     * armed-by-exit — 밴드 안에서 잡으면(밴드 밖을 한 번도 거치지 않음) tick 을 아무리 보내도
     * 움직이지 않고, 이후 밴드 밖으로 한 번 나갔다 돌아오면(exit → re-entry) 그때부터 움직인다.
     *
     * pre-fix RED — [TextInputHandler.dragTo] 에 스텝 로직 자체가 없어 armed 여부와 무관하게
     * 스텝을 내지 않는 구현에서는 이 가드의 "재진입 뒤 이동" 단언이 실패했다(실측: RED, 아래
     * 회귀 절차로 직접 재현·복원).
     */
    @Test
    fun `밴드 안 grab 은 armed 전까지 무동작이고 재진입 뒤 이동한다`() {
        val editorViewModel = mockNonCollapsedEditorViewModel()
        val probe = TransformProbe()
        val dragActiveEvents = mutableListOf<Boolean>()
        // 시작 지점을 처음부터 밴드 안(바닥에서 10px)에 둔다 — grab 프레임부터 armed=false.
        mount(Offset(300f, 1190f), contentHeightPx = 3000f, probe = probe, editorViewModel = editorViewModel, dragActiveEvents = dragActiveEvents)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(300f, 1190f))
            moveBy(Offset(30f, 0f)) // slop 초과 grab — 여전히 밴드 안(330,1190), armed=false 유지.
        }
        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(80L) // armed=false 라 tick 자체가 무장되지 않는다.
        composeTestRule.waitForIdle()
        assertWithMessage("armed 전인데도 offsetY 가 움직였다(callCount=${probe.callCount})")
            .that(probe.state.offsetY).isEqualTo(Px(0f))

        composeTestRule.mainClock.autoAdvance = true
        // 밴드 밖으로 한 번 나간다(330,600) — armed=true 전이, 아직 밴드 밖이라 스텝 없음.
        composeTestRule.onNodeWithTag(tag).performTouchInput { moveBy(Offset(0f, -590f)) }
        composeTestRule.waitForIdle()
        assertThat(probe.state.offsetY).isEqualTo(Px(0f))

        // 다시 밴드 안으로(330,1190) — 이 프레임은 밴드 진입(스텝 0).
        composeTestRule.onNodeWithTag(tag).performTouchInput { moveBy(Offset(0f, 590f)) }
        composeTestRule.waitForIdle()
        assertThat(probe.state.offsetY).isEqualTo(Px(0f))

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(80L) // 재진입 이후 tick 10 회.
        composeTestRule.waitForIdle()

        assertWithMessage("재진입 뒤 10 회 tick 이 100px(±0.5) 를 pan 해야 한다 — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY.value.toDouble()).isWithin(0.5).of(100.0)

        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /**
     * ADR-0117 동기 사례 — 핸들 grab 이 아니라 밴드 안 하단 단어 long-press(Timeout, WordSelected)도
     * 같은 armed-by-exit 게이트를 탄다. Timeout 진입 자체는 드래그를 열기만 하고([TextInputHandler.longPress])
     * [TextInputHandler.dragTo] 를 아직 돌리지 않으므로([TextLongPressExecuteGuardTest] G24
     * 동형 — "이어지는 move 가 ExtendSelection 을 1 회 dispatch"), 밴드 안 소이동으로 첫 드래그
     * 프레임을 만든 뒤 정지 상태로 tick 을 흘려보내도 armed=false(밴드 밖을 거친 적 없음)라
     * 스크롤도 추가 dispatch 도 일어나지 않는다. 그 뒤 밴드 밖을 한 번 거쳐 재진입하면 같은
     * 정지 tick 이 100px(클래스 KDoc 리터럴)을 pan 한다 — 두 반쪽이 함께 있어야 "무동작"이
     * 게이트 때문이지 tick 부재 때문이 아님이 갈린다.
     *
     * # anchors 픽스처
     *
     * 드래그 시작은 provider 가 null 이면 arm 을 세우지 않으므로(프로덕션은 SelectWordAt
     * 직후 같은 세대 layoutEngine 질의로 anchors 를 얻는다) provider 가 anchors 를 돌려줘야 한다.
     * 단 down 지점이 End 핸들 원(반지름 24px hit) 안이면 hit 이 `Text` 가 아니라 `SelectionHandle`
     * 이 되어 long-press 경로가 아니게 되므로, 시각 anchor(`end`)는 down 에서 멀리 두고 grab
     * 오프셋 기준점(`endFocusRef`)만 down 지점에 둔다(grabOffset = 0 → target = pointerPx).
     */
    @Test
    fun `밴드 안 하단 단어 long-press timeout 진입도 armed 전까지 무동작이다`() {
        val document = tallPageDoc(3000f)
        val pageId = document.pages.first().id
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val selectionFlow = MutableStateFlow(
            Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.WordSelected).asStateFlow()
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers { dispatched.add(firstArg()) }
        val dragActiveEvents = mutableListOf<Boolean>()
        val probe = TransformProbe()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)
        val longPressTimeoutMillis = android.view.ViewConfiguration.getLongPressTimeout().toLong()
        val downPx = Offset(300f, 1190f)
        // 시각 anchor 는 down 에서 멀리(원 중심 (62.5, 112.5)), focusRef 는 down 지점 그대로.
        val anchors = SelectionHandleAnchors(
            start = PageAnchoredPoint(pageId, PointEMU(Emu(0L), Emu(0L))),
            end = PageAnchoredPoint(pageId, PointEMU(Emu(pxToEmu(50f)), Emu(pxToEmu(100f)))),
            startFocusRef = PageAnchoredPoint(pageId, PointEMU(Emu(0L), Emu(0L))),
            endFocusRef = PageAnchoredPoint(pageId, PointEMU(Emu(pxToEmu(downPx.x)), Emu(pxToEmu(downPx.y))))
        )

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
                    transformStateProvider = { probe.state },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onViewportTransform = {
                        probe.state = it
                        probe.callCount++
                    },
                    viewportCalculator = viewportManager,
                    viewportSizeProvider = { IntSize(nodeWidthPx.toInt(), nodeHeightPx.toInt()) },
                    selectionHandleAnchorsProvider = { anchors },
                    onSelectionDragActiveChanged = { dragActiveEvents.add(it) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        // 밴드 안 하단(바닥에서 10px) 단어 위 long-press — 이동 없이 timeout 대기.
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(downPx)
        }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()

        assertWithMessage("Timeout(WordSelected) 진입이 드래그 arm 을 세워야 한다(dispatched=$dispatched)")
            .that(dragActiveEvents).containsExactly(true).inOrder()
        assertThat(dispatched.count { it is EditorCommand.SelectWordAt }).isEqualTo(1)

        // 밴드 안 소이동 — 첫 드래그 프레임(ExtendSelection 1건), 여전히 밴드 안이라 armed=false.
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveBy(Offset(10f, 0f))
        }
        composeTestRule.waitForIdle()
        assertThat(dispatched.count { it is EditorCommand.ExtendSelection }).isEqualTo(1)
        val dispatchedBeforeIdleTicks = dispatched.size

        // 정지 상태로 tick 만 흘려보낸다 — armed=false 라 무동작이어야 한다.
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(80L)
        composeTestRule.waitForIdle()

        assertWithMessage("armed 전인데도 viewport 가 움직였다(callCount=${probe.callCount})")
            .that(probe.callCount).isEqualTo(0)
        assertWithMessage("정지 tick 만으로 ExtendSelection 이 추가로 나가면 안 된다")
            .that(dispatched.size).isEqualTo(dispatchedBeforeIdleTicks)

        // 밴드 밖 경유(armed) → 재진입(바닥에서 10px, 스텝 0) → 같은 정지 tick 이 100px 을 pan 한다.
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveTo(Offset(310f, 600f))
            moveTo(Offset(310f, 1190f))
        }
        composeTestRule.waitForIdle()
        assertWithMessage("재진입 프레임 자체는 스텝을 내지 않는다").that(probe.state.offsetY).isEqualTo(Px(0f))

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(80L)
        composeTestRule.waitForIdle()
        assertWithMessage("밴드 밖 경유 뒤 재진입 tick 10 회가 100px(±0.5) 을 pan 해야 한다 — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY.value.toDouble()).isWithin(0.5).of(100.0)

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()
    }

    /**
     * 포인터가 grab 부터 up 까지 가장자리 밴드 안에만 머물면(밖으로 한 번도 나가지 않으면)
     * `edgeArmed` 가 끝까지 서지 않아 스크롤이 전혀 일어나지 않는다 — 밴드 안에서의 작은
     * 흔들림(여전히 밴드 안)도 armed 를 세우지 못함을 함께 확인한다.
     */
    @Test
    fun `포인터가 up 까지 밴드 안에만 머물면 스크롤이 전혀 없다`() {
        val editorViewModel = mockNonCollapsedEditorViewModel()
        val probe = TransformProbe()
        val dragActiveEvents = mutableListOf<Boolean>()
        mount(Offset(300f, 1190f), contentHeightPx = 3000f, probe = probe, editorViewModel = editorViewModel, dragActiveEvents = dragActiveEvents)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(300f, 1190f))
            moveBy(Offset(30f, 0f)) // grab, 밴드 안(330,1190).
        }
        composeTestRule.waitForIdle()

        // 밴드 안에서만 작게 흔든다(여전히 바닥에서 5~15px, 48px 밴드 안).
        composeTestRule.onNodeWithTag(tag).performTouchInput { moveBy(Offset(0f, -5f)) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).performTouchInput { moveBy(Offset(0f, 5f)) }
        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(160L) // tick 20 회 상당의 시간.
        composeTestRule.waitForIdle()

        assertWithMessage("밴드 안에만 머물렀는데 offsetY 가 움직였다(callCount=${probe.callCount})")
            .that(probe.state.offsetY).isEqualTo(Px(0f))
        assertWithMessage("밴드 안에만 머물렀는데 onViewportTransform 이 호출됐다")
            .that(probe.callCount).isEqualTo(0)

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertWithMessage("release 뒤에도 offsetY 가 0 이어야 한다 — 실측=${probe.state.offsetY}")
            .that(probe.state.offsetY).isEqualTo(Px(0f))
    }

    /**
     * 스코프 가드 — [edgeTickPointer] 는 [GestureState.SelectionDragging] 상태에서만 tick 을
     * 허가한다. armed·밴드 조건이 모두 성립해도 상태가 다르면(예: 1-finger pan·element 조작
     * 진행) 구조적으로 `false`이므로, 그 상태들에서는 pumpLoop 가 tick 을 재주입하지 않는다
     * (element·손글씨·pan 스코프 무접촉).
     */
    @Test
    fun `가장자리 tick 은 SelectionDragging 상태에서만 성립한다`() {
        val drag = SelectionDragSession(
            downPx = PointPx(Px(300f), Px(600f)),
            viewportSizeProvider = { IntSize(600, 1200) },
            edgeBandPx = Px(48f)
        )
        drag.edgeArmed = true
        drag.lastPointerPx = PointPx(Px(300f), Px(1190f))

        assertWithMessage("대조 — armed+밴드 안+SelectionDragging 은 성립해야 한다")
            .that(edgeTickPointer(GestureState.SelectionDragging, drag))
            .isEqualTo(PointPx(Px(300f), Px(1190f)))

        assertWithMessage("Idle 상태는 armed·밴드 조건이 같아도 성립하면 안 된다")
            .that(edgeTickPointer(GestureState.Idle, drag))
            .isNull()
        assertWithMessage("Panning(1-finger pan) 상태는 armed·밴드 조건이 같아도 성립하면 안 된다")
            .that(edgeTickPointer(GestureState.Panning(PointPx(Px(300f), Px(1190f))), drag))
            .isNull()
    }

    /**
     * 스코프 가드 — pumpLoop 진입점 수준. 선택된 shape 본체를 잡아 하단 밴드(바닥 10px)에
     * 그대로 두어도(`GestureState.ElementDragging`) tick 이 서지 않는다 — 위 순수 단위 가드가
     * 확인한 [edgeTickPointer] 의 상태 검사가 실 gesture 진입점(pumpLoop)에서도 걸림을, element
     * 조작 스코프로 직접 재현해 확인한다([TextLongPressExecuteGuardTest] A1 의 shape 픽스처
     * 동형 조립).
     *
     * 전제 단언 — element 드래그가 실제로 성립했음을 controller 의 `mode == MOVING` 으로 먼저
     * 고정한다. 이 전제가 없으면 본체 hit 실패로 Idle/long-press 대기에 머문 경우에도
     * `callCount == 0` 이 그대로 성립해 vacuous 가 된다.
     */
    @Test
    fun `element drag lingering in the edge band does not tick the viewport`() {
        val shape = shapeAt(200f, 1100f, 380f, 1200f)
        val document = tallPageDoc(3000f, overlays = listOf(shape))

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(ParagraphId.generate(), 0))).asStateFlow()

        val sc = ElementTransformController(
            editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope
        )
        val ic = ElementTransformController(
            editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope
        )
        sc.select(shape.id)
        val elementControllers = ElementControllerSet(sc, ic)

        val probe = TransformProbe()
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
                    transformStateProvider = { probe.state },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onViewportTransform = {
                        probe.state = it
                        probe.callCount++
                    },
                    viewportCalculator = viewportManager,
                    viewportSizeProvider = { IntSize(nodeWidthPx.toInt(), nodeHeightPx.toInt()) },
                    elementControllers = elementControllers,
                    selectionHandleAnchorsProvider = { null },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        // shape 본체(200~380, 1100~1200) 안 down — self-body hit → ElementDragging.
        // slop 초과 이동은 여전히 하단 밴드 안(1190).
        //
        // x = 245 인 이유: 핸들 hit 반경은 화면 상수 24 dp 이고, dpi 72 · density 1 에서 EMU 로
        // 304,800(= 24 px)이다. 본체 안이라도 어느 핸들 중심에서 24 px 안이면 body 가 아니라 그
        // 핸들이 잡혀 전제(MOVING)가 깨진다 — 예컨대 (300, 1190) 은 BOTTOM_CENTER(290, 1200)에서
        // 약 14.1 px 이라 RESIZING 이 된다. (245, 1190) 은 가장 가까운 핸들
        // (BOTTOM_LEFT(200,1200) · BOTTOM_CENTER(290,1200))에서도 약 46.1 px 로 반경 밖이면서
        // 하단 밴드(뷰포트 1200 − 48 = 1152 이하) 안이라, 이 가드가 보려는 상태를 그대로 만든다.
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(245f, 1190f))
            moveBy(Offset(30f, 0f))
        }
        composeTestRule.waitForIdle()

        assertWithMessage("전제 — shape 본체 hit 으로 element 드래그(MOVING)가 성립해야 스코프 가드가 판별력을 갖는다")
            .that(sc.mode.value).isEqualTo(ElementTransformMode.MOVING)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(80L)
        composeTestRule.waitForIdle()

        assertWithMessage("ElementDragging 중인데도 viewport 가 움직였다(callCount=${probe.callCount})")
            .that(probe.callCount).isEqualTo(0)

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()
    }
}
