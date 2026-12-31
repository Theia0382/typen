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
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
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
import com.starpiece.typen.core.layout.LayoutEngineImpl
import com.starpiece.typen.core.layout.PageFlowAxis
import com.starpiece.typen.core.layout.TransformState
import com.starpiece.typen.core.layout.cache.LayoutCacheConfig
import com.starpiece.typen.core.layout.model.HandlePosition
import com.starpiece.typen.core.layout.testing.MockSingleLineBreaker
import com.starpiece.typen.core.layout.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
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
import com.starpiece.typen.core.document.testing.testImage
import com.starpiece.typen.core.document.testing.testMedia
import io.mockk.every
import io.mockk.mockk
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
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.core.layout.DefaultElementPagePlacement
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 자르기 세션의 입력 라우팅 — 실 [EditorInputLayer] · 실 펌프 · 실 hit 엔진([LayoutEngineImpl])으로 잰다(손가락 펜 꺼짐).
 *
 * 자르기 세션은 커밋(세션 종료)까지 문서를 바꾸지 않는다. 문서의 이미지는 진입 시점 bounds(crop 없음 — 이미지 전체) 그대로이고,
 * crop 마크로 줄인 crop rect 는 controller 의 라이브 기하에만 있다. 이 차이가 crop rect 밖 down 을 그 이미지로 잡지 않는지,
 * 그리고 자르는 이미지의 long-press 가 메뉴 대신 조작으로 이어지는지를 본다.
 *
 * 문서는 A5 한 장(여백 0), dpi 72 — 1 px = 12,700 EMU. 이미지는 px (100, 100) ~ (500, 400), crop 마크 오른쪽 아래를
 * (300, 250) 으로 끌어 crop rect 가 px (100, 100) ~ (300, 250) 이다. 도형은 이미지 밖 px (150, 450) ~ (250, 520). A5 폭은 약
 * 419.5 px 라 이미지 오른쪽은 페이지 밖으로 나가 있고, 누르는 점은 모두 페이지 안이다.
 * 시각은 Compose 테스트 시계로 기기 long-press 시간 + 200 ms 를 넘긴다.
 *
 * | 입력 | 기대 |
 * |---|---|
 * | crop rect 안 (200, 175) 누름 → long-press 시간 + 200 ms 유지 → 오른쪽 40 px 끌기 → 뗌 | 메뉴 신호 없음, crop rect 가 오른쪽으로 40 px(508,000 EMU) 이동, 자르기 유지 |
 * | crop rect 밖 · 이미지 안 (400, 350) 누름 → 아래로 60 px 끌기 → 뗌 | crop rect 불변, viewport 변형 1 회 이상, 자르기 유지 |
 * | 자르기 중 이미지 밖 도형 (200, 485) long-press | 도형 선택 · 이미지 선택 해제(자르기 끝) · 도형의 메뉴 신호(자르기 세션 밖과 같다) |
 * | 대조 — 자르기 없이 선택만 한 이미지 본체 (200, 175) long-press | 이미지의 메뉴 신호 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class CropSessionGestureRoutingTest : BaseTest() {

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
    fun `자르는 이미지의 crop rect 안 long-press 는 메뉴 없이 끌기로 이어져 crop rect 를 옮긴다`() {
        val fixture = host(cropping = true)
        val before = fixture.image().bounds

        composeTestRule.onNodeWithTag(tag).performTouchInput { down(0, Offset(200f, 175f)) }
        composeTestRule.waitForIdle()
        hold()
        assertThat(fixture.controllers.imageController.contextMenuRequest.value).isNull()
        composeTestRule.onNodeWithTag(tag).performTouchInput { moveBy(0, Offset(40f, 0f)) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()

        assertThat(fixture.controllers.imageController.contextMenuRequest.value).isNull()
        assertThat(fixture.image().bounds).isEqualTo(
            RectEMU(before.left + 508_000L, before.top, before.right + 508_000L, before.bottom)
        )
        assertThat(fixture.controllers.imageController.mode.value).isEqualTo(ElementTransformMode.CROPPING)
    }

    @Test
    fun `crop rect 밖 · 이미지 안을 끌면 crop rect 는 그대로이고 화면이 이동한다`() {
        val fixture = host(cropping = true)
        val before = fixture.image().bounds

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(400f, 350f))
            moveBy(0, Offset(0f, 60f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()

        assertThat(fixture.image().bounds).isEqualTo(before)
        assertWithMessage("끌기가 화면 이동으로 가지 않았다").that(transforms).isNotEmpty()
        assertThat(fixture.controllers.imageController.mode.value).isEqualTo(ElementTransformMode.CROPPING)
    }

    @Test
    fun `자르기 중 다른 도형의 long-press 는 자르기 밖과 같이 메뉴를 낸다`() {
        val fixture = host(cropping = true)

        longPressAt(Offset(200f, 485f))

        assertThat(fixture.controllers.shapeController.selectedId.value).isEqualTo(fixture.shapeId)
        assertThat(fixture.controllers.imageController.mode.value).isEqualTo(ElementTransformMode.IDLE)
        assertThat(fixture.controllers.shapeController.contextMenuRequest.value?.elementId).isEqualTo(fixture.shapeId)
    }

    /** 대조 leg — 자르기 없이 선택만 한 이미지 본체의 long-press 는 메뉴다. */
    @Test
    fun `자르기 없이 선택한 이미지 본체의 long-press 는 메뉴를 낸다`() {
        val fixture = host(cropping = false)

        longPressAt(Offset(200f, 175f))

        assertThat(fixture.controllers.imageController.contextMenuRequest.value?.elementId).isEqualTo(fixture.imageId)
    }

    private fun longPressAt(position: Offset) {
        composeTestRule.onNodeWithTag(tag).performTouchInput { down(0, position) }
        composeTestRule.waitForIdle()
        hold()
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()
    }

    /** long-press 시간 + 200 ms 를 100 ms 단위로 진행한다(포인터는 움직이지 않는다). */
    private fun hold() {
        assertWithMessage("전제 — 기기 long-press 시간을 읽었다").that(longPressMillis).isGreaterThan(0L)
        val steps = ((longPressMillis + 200L) / 100L).toInt() + 1
        repeat(steps) {
            composeTestRule.mainClock.advanceTimeBy(100L)
            composeTestRule.waitForIdle()
        }
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private class Fixture(val controllers: ElementControllerSet, val imageId: ElementId, val shapeId: ElementId) {
        fun image(): ImageElement = controllers.imageController.selectedElement.value!!
    }

    private fun pxToEmu(px: Float): Long = Math.round(px * 12_700.0)

    private fun host(cropping: Boolean): Fixture {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(pxToEmu(100f), pxToEmu(100f), pxToEmu(500f), pxToEmu(400f)),
            zOrder = 0,
            media = testMedia("media/img-crop-session-routing.png"),
            mimeType = "image/png"
        )
        val shape = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(pxToEmu(150f), pxToEmu(450f), pxToEmu(250f), pxToEmu(520f)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(pxToEmu(150f), pxToEmu(450f)), PointEMU(pxToEmu(250f), pxToEmu(520f)))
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
            overlays = listOf(image, shape),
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
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val controllers = ElementControllerSet(shapeController, imageController, hitTestOverlay = { pid, point, isCandidate ->
            engine.hitTestOverlay(document, pid, point, isCandidate)
        })
        imageController.select(image.id)
        if (cropping) {
            imageController.enterCropMode()
            imageController.beginTransform()
            imageController.crop(
                HandlePosition.CROP_BOTTOM_RIGHT,
                PointEMU(pxToEmu(500f), pxToEmu(400f)),
                PointEMU(pxToEmu(300f), pxToEmu(250f))
            )
            imageController.finishTransform()
            assertWithMessage("전제 — crop rect 를 줄였다")
                .that(imageController.selectedElement.value!!.bounds)
                .isEqualTo(RectEMU(pxToEmu(100f), pxToEmu(100f), pxToEmu(300f), pxToEmu(250f)))
        }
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
        return Fixture(controllers, image.id, shape.id)
    }
}
