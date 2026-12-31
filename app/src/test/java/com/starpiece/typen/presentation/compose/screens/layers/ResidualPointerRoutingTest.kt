package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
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
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.Page
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.PageFlowAxis
import com.starpiece.typen.core.layout.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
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
import com.starpiece.typen.core.layout.DefaultElementPagePlacement
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry

/**
 * 조기 종결 뒤 남은 손가락 — gesture 의 의도 조작이 끝났는데 손가락이 닿아 있으면 잔여 대기로 이어, 두 번째 손가락은
 * viewport 확대 · 이동으로 받고, long-press 가 아무것도 남기지 않은 경우(빈 곳 · 단어 미성립)만 한 손가락 잔여 이동을
 * pan 으로 잇는다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 Compose 테스트 주입기로 넣는다. long-press 는 플랫폼
 * long-press timeout 을 넘겨 test clock 을 진행한다. viewport 는 실 [ViewportManagerImpl] 로 제한하고 변형 콜백의 상태를
 * 되먹인다. 문서는 A5 한 장(여백 0, 빈 단락 하나), dpi 72 — 1 px = 12,700 EMU. 페이지는 y 0~595 px 라 y 900 은 문서
 * 주축 범위 밖(빈 곳)이다.
 *
 * | 테스트 | 입력 | 기대 |
 * |---|---|---|
 * | 빈 곳 long-press 뒤 끌기 | 빈 곳 누름 → timeout 경과 → 100 px 끌기 → 뗌 → 페이지 안 tap | pan 콜백, 이어진 tap 은 caret 이동 |
 * | 단어 없는 곳 long-press 뒤 끌기 | 빈 단락 위 누름(단어 미성립 결과) → timeout → 끌기 | pan 콜백, 선택 확장 0 |
 * | element long-press 뒤 한 손가락 끌기 | 도형 위 누름 → timeout → 끌기 | 메뉴 요청, viewport 무변형 |
 * | element long-press 뒤 두 번째 손가락 | 도형 위 누름 → timeout → 둘째 손가락 pinch | viewport 변형 |
 * | 선택 드래그 외부 소거 뒤 | 핸들 끌기 중 IME 세션 비활성 → ① 한 손가락 계속 ② 두 번째 손가락 | ① 무변형 ② viewport 변형 |
 * | 손가락-펜 회색에서 시작 | 페이지 밖 회색 누름 → ① 끌기 ② 두 번째 손가락 | ① 무변형 ② viewport 변형 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class ResidualPointerRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val controllerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDownScope() {
        controllerScope.cancel()
    }

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f
    private val pageId = PageId.generate()
    private val longPressMillis = android.view.ViewConfiguration.getLongPressTimeout().toLong()

    private val transforms = mutableListOf<TransformState>()
    private var transformState = TransformState.IDENTITY
    private val dispatched = mutableListOf<EditorCommand>()

    // 도형 — px (100,100)~(200,200).
    private val shape = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(1_270_000L, 1_270_000L, 2_540_000L, 2_540_000L),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(1_270_000L, 1_270_000L), PointEMU(2_540_000L, 2_540_000L))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    @Test
    fun `빈 곳을 long-press 한 뒤 손을 떼지 않고 끌면 pan 하고 이어진 tap 은 caret 을 옮긴다`() {
        host()

        touch { down(Offset(200f, 900f)) }
        holdPastLongPress()
        touch { moveBy(Offset(0f, -100f)) }
        touch { up() }

        assertWithMessage("빈 곳 long-press 뒤 끌기가 pan 되지 않았다").that(transforms).isNotEmpty()
        // 잔여 펌프가 끝난 뒤 다음 tap 은 새 gesture — caret 이동이 된다.
        touch {
            down(Offset(100f, 100f))
            up()
        }
        assertThat(dispatched.count { it is EditorCommand.MoveCursor }).isEqualTo(1)
    }

    @Test
    fun `단어가 없는 곳을 long-press 한 뒤 끌면 선택을 넓히지 않고 pan 한다`() {
        host(outcome = ExecutionOutcome.WordAbsentCaretPlaced)

        touch { down(Offset(200f, 100f)) }
        holdPastLongPress()
        touch { moveBy(Offset(0f, 100f)) }
        touch { up() }

        assertWithMessage("단어 미성립 long-press 뒤 끌기가 pan 되지 않았다").that(transforms).isNotEmpty()
        assertThat(dispatched.count { it is EditorCommand.SelectWordAt }).isEqualTo(1)
        assertThat(dispatched.none { it is EditorCommand.ExtendSelection }).isTrue()
    }

    @Test
    fun `element 를 long-press 해 메뉴를 띄운 뒤 한 손가락 끌기는 화면을 옮기지 않는다`() {
        val shapes = hostWithShape()

        touch { down(Offset(150f, 150f)) }
        holdPastLongPress()
        touch { moveBy(Offset(0f, 100f)) }
        touch { up() }

        assertThat(shapes.contextMenuRequest.value).isNotNull()
        assertWithMessage("메뉴를 띄운 손가락의 끌기가 화면을 옮겼다").that(transforms).isEmpty()
    }

    @Test
    fun `element 를 long-press 해 메뉴를 띄운 뒤 두 번째 손가락은 pinch 로 잇는다`() {
        val shapes = hostWithShape()

        touch { down(0, Offset(150f, 150f)) }
        holdPastLongPress()
        touch {
            down(1, Offset(350f, 150f))
            moveTo(1, Offset(450f, 150f))
            moveTo(1, Offset(500f, 150f))
            up(1)
            up(0)
        }

        assertThat(shapes.contextMenuRequest.value).isNotNull()
        assertWithMessage("메뉴 뒤 두 번째 손가락이 viewport 로 이어지지 않았다").that(transforms).isNotEmpty()
    }

    @Test
    fun `선택 드래그가 외부에서 끊긴 뒤 한 손가락 이동은 흡수하고 두 번째 손가락은 pinch 로 잇는다`() {
        var imeSessionActive = true
        host(
            selection = Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5)),
            anchors = handleAnchors(),
            imeSessionActiveProvider = { imeSessionActive }
        )

        // 끝 핸들 grab(slop 초과 이동) — 선택 드래그 진행.
        touch {
            down(0, Offset(300f, 300f))
            moveBy(0, Offset(30f, 0f))
        }
        // 전제 — 끝 핸들을 잡아 선택 드래그가 시작됐다(잡은 끝 정렬 1회).
        assertThat(dispatched.count { it is EditorCommand.AlignSelectionFocus }).isEqualTo(1)
        // 세션 비활성 — 다음 이동에서 드래그가 끊긴다(외부 소거).
        imeSessionActive = false
        touch { moveBy(0, Offset(10f, 0f)) }
        val afterAbort = dispatched.size
        // ① 한 손가락 계속 — 흡수.
        touch { moveBy(0, Offset(0f, 80f)) }
        assertWithMessage("외부 소거 뒤 한 손가락 이동이 화면을 옮겼다").that(transforms).isEmpty()
        // ② 두 번째 손가락 — pinch.
        touch {
            down(1, Offset(500f, 400f))
            moveTo(1, Offset(550f, 450f))
            moveTo(1, Offset(590f, 500f))
            up(1)
            up(0)
        }

        assertThat(dispatched.size).isEqualTo(afterAbort)
        assertWithMessage("외부 소거 뒤 두 번째 손가락이 viewport 로 이어지지 않았다").that(transforms).isNotEmpty()
    }

    @Test
    fun `손가락-펜으로 페이지 밖 회색을 누른 뒤 한 손가락 끌기는 흡수하고 두 번째 손가락은 pinch 로 잇는다`() {
        host(fingerAsPen = true)

        // 페이지 오른쪽(x 420 px 이상)은 교차축 회색 — 그리기 시작 게이트가 막는다.
        touch {
            down(0, Offset(500f, 300f))
            moveBy(0, Offset(0f, 80f))
        }
        assertWithMessage("시작 게이트 미통과 뒤 한 손가락 끌기가 화면을 옮겼다").that(transforms).isEmpty()
        touch {
            down(1, Offset(300f, 300f))
            moveTo(1, Offset(250f, 300f))
            moveTo(1, Offset(200f, 300f))
            up(1)
            up(0)
        }

        assertWithMessage("시작 게이트 미통과 뒤 두 번째 손가락이 viewport 로 이어지지 않았다").that(transforms).isNotEmpty()
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeTestRule.onNodeWithTag(tag).performTouchInput(block)
        composeTestRule.waitForIdle()
    }

    private fun holdPastLongPress() {
        composeTestRule.mainClock.advanceTimeBy(longPressMillis + 200L)
        composeTestRule.waitForIdle()
    }

    // 화면 px → EMU(dpi 72, IDENTITY, margins 0, page top 0): EMU = px × 12,700. 끝 핸들 anchor (287.5, 287.5).
    private fun handleAnchors(): SelectionHandleAnchors = SelectionHandleAnchors(
        start = PageAnchoredPoint(pageId, PointEMU(0L, 0L)),
        end = PageAnchoredPoint(pageId, PointEMU(3_651_250L, 3_651_250L)),
        startFocusRef = PageAnchoredPoint(pageId, PointEMU(0L, 0L)),
        endFocusRef = PageAnchoredPoint(pageId, PointEMU(3_556_000L, 3_683_000L))
    )

    private fun document(overlays: List<PageElement> = emptyList()): Document {
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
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

    private fun hostWithShape(): ElementTransformController<ShapeElement> {
        val document = document(listOf(shape))
        val editorViewModel = editorViewModel(document, Selection.collapsed(Cursor(ParagraphId.generate(), 0)))
        val shapes = ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope)
        val images = ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope)
        val controllers = ElementControllerSet(
            shapes,
            images,
            hitTestOverlay = { _, point, isCandidate ->
                listOf<PageElement>(shape).lastOrNull { element ->
                    isCandidate(element) &&
                        point.x in element.bounds.left..element.bounds.right &&
                        point.y in element.bounds.top..element.bounds.bottom
                }
            }
        )
        compose(document, editorViewModel, elementControllers = controllers)
        return shapes
    }

    private fun host(
        fingerAsPen: Boolean = false,
        outcome: ExecutionOutcome? = null,
        selection: Selection? = null,
        anchors: SelectionHandleAnchors? = null,
        imeSessionActiveProvider: () -> Boolean = { true }
    ) {
        val document = document()
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        val editorViewModel = editorViewModel(document, selection ?: Selection.collapsed(Cursor(firstParagraphId, 0)))
        if (outcome != null) {
            every { editorViewModel.lastOutcome } returns MutableStateFlow(outcome).asStateFlow()
        }
        compose(
            document,
            editorViewModel,
            fingerAsPen = fingerAsPen,
            anchors = anchors,
            imeSessionActiveProvider = imeSessionActiveProvider
        )
    }

    private fun editorViewModel(document: Document, selection: Selection): EditorViewModel {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        every { editorViewModel.selection } returns MutableStateFlow(selection).asStateFlow()
        every { editorViewModel.dispatch(any()) } answers { dispatched += firstArg<EditorCommand>() }
        return editorViewModel
    }

    private fun compose(
        document: Document,
        editorViewModel: EditorViewModel,
        fingerAsPen: Boolean = false,
        elementControllers: ElementControllerSet? = null,
        anchors: SelectionHandleAnchors? = null,
        imeSessionActiveProvider: () -> Boolean = { true }
    ) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = fingerAsPen,
                    penConfig = PenConfig(),
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = hw,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { transformState },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onViewportTransform = {
                        transformState = it
                        transforms += it
                    },
                    imeSessionActiveProvider = imeSessionActiveProvider,
                    viewportCalculator = viewportManager,
                    viewportSizeProvider = { IntSize(nodeWidthPx.toInt(), nodeHeightPx.toInt()) },
                    selectionHandleAnchorsProvider = { anchors },
                    elementControllers = elementControllers,
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.waitForIdle()
    }
}
