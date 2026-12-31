package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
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
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.Page
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.ShapeElement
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
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
 * 두 단계 펌프의 deadline 가드 — 의도 미확정 대기를 벗어난 조작은 long-press 시간을 넘겨 이어져도 long-press 를 내지 않는다.
 *
 * 입력 계층은 의도 미확정 대기(`SingleTouch`) 동안만 long-press deadline 을 건 첫 펌프를 돌리고, 그 상태를 벗어나면(pan ·
 * element 끌기 · 두 손가락) 즉시 둘째 펌프로 넘긴다(종료 술어 `shouldExitPump`). 넘기지 않으면 deadline 이 진행 중인 조작
 * 위에서 터져 단어 선택 · 메뉴가 끼어든다. 실 [EditorInputLayer] 를 호스팅해 실 펌프로 잰다(손가락 펜 꺼짐).
 *
 * 문서는 A5 한 장(여백 0), dpi 72 — 1 px = 12,700 EMU. 도형 하나가 px (200, 250) ~ (300, 350) 에 있다. 시각은 Compose 테스트
 * 시계로 기기 long-press 시간 + 200 ms 를 넘긴다.
 *
 * | 입력 | 기대 |
 * |---|---|
 * | 텍스트 위 (100,300) 누름 → 아래로 60 px(slop 밖) → long-press 시간 + 200 ms 동안 이동 지속 → 뗌 | `SelectWordAt` 0, viewport 변형 1 회 이상 |
 * | 미선택 도형 본체 (250,300) 누름 → 오른쪽 40 px → long-press 시간 + 200 ms 동안 끌기 지속 → 뗌 | 메뉴 신호 없음, `ReplaceOverlay` 1 |
 * | 텍스트 위 (300,450) 누름 → 곧 두 번째 손가락 (400,450) → long-press 시간 + 200 ms 동안 벌림 → 모두 뗌 | `SelectWordAt` 0, 배율 증가 |
 *
 * pinch 의 누름점은 페이지 가운데 쪽에 둔다 — 배율이 커진 뒤에도 그 화면점이 페이지 안 텍스트로 사상되어야, deadline 이 진행 중인
 * pinch 위에서 터지는 결함이 단어 선택으로 드러난다(페이지 가장자리면 사상점이 페이지 밖으로 나가 결함이 있어도 dispatch 가 없다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class PumpDeadlineRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    private var longPressMillis = 0L
    private var transformState = TransformState.IDENTITY
    private val transforms = mutableListOf<TransformState>()

    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `한 손가락 pan 이 long-press 시간을 넘겨 이어져도 단어를 고르지 않는다`() {
        val fixture = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 300f))
            moveBy(0, Offset(0f, 60f))
        }
        composeTestRule.waitForIdle()
        holdAndMove(pointerCount = 1)
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { fixture.editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        assertWithMessage("pan 이 viewport 를 움직이지 않았다").that(transforms).isNotEmpty()
    }

    @Test
    fun `element 끌기가 long-press 시간을 넘겨 이어져도 메뉴를 띄우지 않고 이동을 확정한다`() {
        val fixture = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveBy(0, Offset(40f, 0f))
        }
        composeTestRule.waitForIdle()
        holdAndMove(pointerCount = 1)
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()

        assertThat(fixture.controllers.shapeController.contextMenuRequest.value).isNull()
        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.ReplaceOverlay }) }
    }

    @Test
    fun `두 번째 손가락 pinch 가 long-press 시간을 넘겨 이어져도 단어를 고르지 않는다`() {
        val fixture = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(300f, 450f))
            advanceEventTime(30L)
            down(1, Offset(400f, 450f))
            moveTo(1, Offset(420f, 450f))
        }
        composeTestRule.waitForIdle()
        holdAndMove(pointerCount = 2)
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { fixture.editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        assertWithMessage("pinch 가 viewport 로 가지 않았다").that(transforms).isNotEmpty()
        assertThat(transformState.scale).isGreaterThan(1f)
    }

    /**
     * long-press 시간 + 200 ms 를 100 ms 단위로 진행하며 매 단계 이동을 더한다 — 한 손가락이면 포인터 0 을 아래로 5 px,
     * 두 손가락이면 포인터 1 을 오른쪽으로 5 px(벌림).
     */
    private fun holdAndMove(pointerCount: Int) {
        assertWithMessage("전제 — 기기 long-press 시간을 읽었다").that(longPressMillis).isGreaterThan(0L)
        val steps = ((longPressMillis + 200L) / 100L).toInt() + 1
        repeat(steps) {
            composeTestRule.mainClock.advanceTimeBy(100L)
            composeTestRule.onNodeWithTag(tag).performTouchInput {
                if (pointerCount == 1) moveBy(0, Offset(0f, 5f)) else moveBy(1, Offset(5f, 0f))
            }
            composeTestRule.waitForIdle()
        }
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private class Fixture(val editorViewModel: EditorViewModel, val controllers: ElementControllerSet)

    private fun pxToEmu(px: Float): Long = Math.round(px * 12_700.0)

    private fun host(): Fixture {
        val shape = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(pxToEmu(200f), pxToEmu(250f), pxToEmu(300f), pxToEmu(350f)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(pxToEmu(200f), pxToEmu(250f)), PointEMU(pxToEmu(300f), pxToEmu(350f)))
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = listOf(shape),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(page.flow.paragraphs.first().id, 0))).asStateFlow()
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        every { editorViewModel.lastOutcome } returns MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success).asStateFlow()
        val shapeController =
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        val imageController =
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        val controllers = ElementControllerSet(shapeController, imageController, hitTestOverlay = { _, point, _ ->
            shape.takeIf {
                point.x in pxToEmu(200f)..pxToEmu(300f) && point.y in pxToEmu(250f)..pxToEmu(350f)
            }
        })
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        composeTestRule.setContent {
            longPressMillis = LocalViewConfiguration.current.longPressTimeoutMillis
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(penType = PenType.PEN),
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
                    viewportCalculator = viewportManager,
                    viewportSizeProvider = { IntSize(nodeWidthPx.toInt(), nodeHeightPx.toInt()) },
                    elementControllers = controllers,
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.waitForIdle()
        return Fixture(editorViewModel, controllers)
    }
}
