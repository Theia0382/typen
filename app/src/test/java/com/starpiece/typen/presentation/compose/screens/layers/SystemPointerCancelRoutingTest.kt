package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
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
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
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
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 편집 캔버스 입력 계층의 시스템 터치 취소 처분(element 끌기는 두 번째 손가락도) — 실 [EditorInputLayer] 노드에
 * "누르기 → 끌기 → 취소" 를 주입해, 진행 중 조작이 확정되지 않음을 잰다. 각 leg 는 같은 입력을 손을 떼어 끝낸 대조 leg 와 짝이다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 실 [ViewportManagerImpl] 을 resolver 로 쓴다.
 * 문서는 A5 한 장(여백 0) — dpi 72 에서 1 px = 12,700 EMU 정확이라 페이지가 420 × 595 px 다. 취소는
 * `performTouchInput { cancel() }` 로 주입한다 — 이 주입이 "모든 포인터가 떨어졌고 그 떨어짐이 이미 소비됨"
 * 으로 도착하는 것은 `SystemPointerCancelTest` 의 실노드 탐침이 확정한다. 기대 좌표는 `px × 12,700` 으로 손
 * 계산한 리터럴이다.
 *
 * # 공허 통과 방지
 *
 * 끌기 leg 는 취소 직전에 진행 상태(조작 mode · 바뀐 기하 · 시작된 그리기)를 먼저 단언한다 — 취소 전에
 * 아무것도 진행되지 않았다면 "확정 없음" 은 공허하다.
 *
 * 검증 항목:
 * 1. 미선택 도형 본체를 바로 끌다 취소 — 변형 확정 dispatch 0, 기하는 끌기 전, 선택은 남음 / 대조: 떼면 확정.
 *    끌다 두 번째 손가락이 닿아도 같고, 그 gesture 는 viewport 변형으로 이어진다
 * 2. crop 세션의 crop 핸들을 끌다 취소 — crop rect 가 끌기 전, 세션 유지 / 대조: 떼면 끈 창이 남음
 * 3. tap 대기 — 텍스트 위 누름 취소: 커서 이동 0 / 미선택 도형 위 누름 취소: 선택 없음 / 도형 선택 중 텍스트 위
 *    누름 취소: 선택 유지. 대조: 각각 떼면 기존 처분
 * 4. 손글씨 — 그리던 획을 버리고(확정 없음), 이어진 tap 이 새 획으로 시작한다 / 대조: 떼면 확정
 * 5. 도형 그리기 — 그리던 도형을 버리고, 이어진 tap 이 새 도형으로 시작한다 / 대조: 떼면 확정
 * 6. 지우개 — 커서를 거두고 라이브 상태를 정리한다(이미 지운 획은 되살리지 않는다). 첫 down 점은 손가락 판정이 잉크로 나는
 *    첫 이동(slop 초과)에서 재생된다. 판정 전(이동 ≤ slop)에 취소되면 미룬 지우기를 버려 아무것도 지우지 않는다. 창 시간이
 *    지난 뒤 이동 없이 취소가 와도 버린다 — 시작 창이 닫히는 것만으로는 재생하지 않고, 합성 취소는 직전 프레임의 위치 · 시각을
 *    그대로 실어(`isSystemPointerCancel` KDoc) 판정을 잉크로 내지 않는다
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class SystemPointerCancelRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    // controller 의 stateIn 용 — select · 조작은 MutableStateFlow 동기 대입이라 Unconfined 로 충분하다.
    private val controllerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDownScope() {
        controllerScope.cancel()
    }

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // 도형 — px (100,100)~(200,200). 본체 이동은 bounds 가 아니라 transform.offset 에 누적된다 — 80 px 를 끌면
    // offsetX = 80 × 12,700 = 1,016,000 EMU.
    private val shape = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(1_270_000L), Emu(1_270_000L), Emu(2_540_000L), Emu(2_540_000L)),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(1_270_000L), Emu(1_270_000L)), PointEMU(Emu(2_540_000L), Emu(2_540_000L)))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    // 이미지 — px (100,300)~(300,450).
    private val image = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(1_270_000L), Emu(3_810_000L), Emu(3_810_000L), Emu(5_715_000L)),
        zOrder = 0,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY,
        style = ImageStyle.DEFAULT
    )

    // 이미지의 오른쪽 아래 crop 핸들을 (-40, -40) px 끈 crop rect — 오른쪽 · 아래 변이 40 × 12,700 = 508,000 EMU 씩
    // 안으로: right 3,810,000 − 508,000 = 3,302,000 · bottom 5,715,000 − 508,000 = 5,207,000.
    private val cropDraggedBounds = RectEMU(Emu(1_270_000L), Emu(3_810_000L), Emu(3_302_000L), Emu(5_207_000L))

    private val pageId = PageId.generate()

    private val transforms = mutableListOf<TransformState>()

    // ========================================================================
    // 1. element 본체 끌기
    // ========================================================================

    @Test
    fun `미선택 도형을 바로 끌다 시스템 취소 - 확정하지 않고 기하는 끌기 전으로, 선택은 남는다`() {
        val h = elementHarness(overlays = listOf(shape))

        touch { down(Offset(150f, 150f)); moveTo(Offset(190f, 150f)); moveTo(Offset(230f, 150f)) }
        // 취소 전 — 첫 선택과 이동이 진행 중이다.
        assertThat(h.shapes.mode.value).isEqualTo(ElementTransformMode.MOVING)
        assertThat(h.shapes.selectedElement.value?.transform).isEqualTo(ElementTransform(offsetX = Emu(1_016_000L)))

        touch { cancel() }

        assertThat(h.overlayCommits).isEmpty()
        assertThat(h.shapes.selectedElement.value?.transform).isEqualTo(ElementTransform.IDENTITY)
        assertThat(h.shapes.mode.value).isEqualTo(ElementTransformMode.SELECTED)
        assertThat(h.shapes.selectedId.value).isEqualTo(shape.id)
    }

    @Test
    fun `도형을 끌다 두 번째 손가락이 닿으면 확정하지 않고 끌기 전으로 돌린 뒤 viewport 로 잇는다`() {
        val h = elementHarness(overlays = listOf(shape))

        touch { down(0, Offset(150f, 150f)); moveTo(0, Offset(190f, 150f)); moveTo(0, Offset(230f, 150f)) }
        assertThat(h.shapes.mode.value).isEqualTo(ElementTransformMode.MOVING)
        assertThat(h.shapes.selectedElement.value?.transform).isEqualTo(ElementTransform(offsetX = Emu(1_016_000L)))
        assertThat(transforms).isEmpty()

        touch { down(1, Offset(350f, 300f)); moveTo(1, Offset(380f, 300f)) }
        // 손을 떼기 전 — 두 번째 손가락이 닿은 프레임에 되돌린다.
        assertThat(h.shapes.selectedElement.value?.transform).isEqualTo(ElementTransform.IDENTITY)
        assertThat(transforms).isNotEmpty()

        touch { up(1); up(0) }
        assertThat(h.overlayCommits).isEmpty()
        assertThat(h.shapes.selectedElement.value?.transform).isEqualTo(ElementTransform.IDENTITY)
        assertThat(h.shapes.mode.value).isEqualTo(ElementTransformMode.SELECTED)
    }

    @Test
    fun `대조 - 미선택 도형을 바로 끌어 떼면 이동을 한 번 확정한다`() {
        val h = elementHarness(overlays = listOf(shape))

        touch { down(Offset(150f, 150f)); moveTo(Offset(190f, 150f)); moveTo(Offset(230f, 150f)); up() }

        assertThat(h.overlayCommits).hasSize(1)
        val committed = h.overlayCommits.single() as EditorCommand.ReplaceOverlay
        assertThat((committed.element as ShapeElement).transform).isEqualTo(ElementTransform(offsetX = Emu(1_016_000L)))
    }

    // ========================================================================
    // 2. crop 핸들 끌기
    // ========================================================================

    @Test
    fun `crop 핸들을 끌다 시스템 취소 - crop rect 는 끌기 전으로, crop 세션은 유지된다`() {
        val h = elementHarness(overlays = listOf(image))
        h.images.select(image.id)
        h.images.enterCropMode()
        val beforeDrag = h.images.selectedElement.value

        // 오른쪽 아래 crop 핸들(px 300, 450)을 안쪽으로 끈다.
        touch { down(Offset(300f, 450f)); moveTo(Offset(280f, 430f)); moveTo(Offset(260f, 410f)) }
        // 취소 전 — crop rect 가 끈 만큼(-40 px = -508,000 EMU, 두 축) 줄어 있다.
        assertThat(h.images.selectedElement.value).isNotEqualTo(beforeDrag)
        assertThat(h.images.selectedElement.value?.bounds).isEqualTo(cropDraggedBounds)

        touch { cancel() }

        assertThat(h.images.selectedElement.value).isEqualTo(beforeDrag)
        assertThat(h.images.selectedElement.value?.bounds).isEqualTo(RectEMU(Emu(1_270_000L), Emu(3_810_000L), Emu(3_810_000L), Emu(5_715_000L)))
        assertThat(h.images.selectedElement.value?.style?.crop).isNull()
        assertThat(h.images.mode.value).isEqualTo(ElementTransformMode.CROPPING)
        assertThat(h.overlayCommits).isEmpty()
    }

    @Test
    fun `대조 - crop 핸들을 끌어 떼면 끈 crop rect 가 남고 세션은 유지된다`() {
        val h = elementHarness(overlays = listOf(image))
        h.images.select(image.id)
        h.images.enterCropMode()
        val beforeDrag = h.images.selectedElement.value

        touch { down(Offset(300f, 450f)); moveTo(Offset(280f, 430f)); moveTo(Offset(260f, 410f)); up() }

        assertThat(h.images.selectedElement.value).isNotEqualTo(beforeDrag)
        assertThat(h.images.selectedElement.value?.bounds).isEqualTo(cropDraggedBounds)
        assertThat(h.images.mode.value).isEqualTo(ElementTransformMode.CROPPING)
    }

    // ========================================================================
    // 3. tap 대기
    // ========================================================================

    @Test
    fun `텍스트 위를 누르다 시스템 취소 - 커서를 옮기지 않는다`() {
        val h = elementHarness(overlays = emptyList())

        touch { down(Offset(300f, 300f)) }
        touch { cancel() }

        assertThat(h.cursorMoves).isEqualTo(0)
        assertThat(h.tapDispatched).isEqualTo(0)
    }

    @Test
    fun `대조 - 텍스트 위를 눌러 떼면 커서를 한 번 옮긴다`() {
        val h = elementHarness(overlays = emptyList())

        touch { down(Offset(300f, 300f)); up() }

        assertThat(h.cursorMoves).isEqualTo(1)
    }

    @Test
    fun `미선택 도형 위를 누르다 시스템 취소 - 선택하지 않는다`() {
        val h = elementHarness(overlays = listOf(shape))

        touch { down(Offset(150f, 150f)) }
        touch { cancel() }

        assertThat(h.shapes.selectedId.value).isNull()
    }

    @Test
    fun `대조 - 미선택 도형 위를 눌러 떼면 선택한다`() {
        val h = elementHarness(overlays = listOf(shape))

        touch { down(Offset(150f, 150f)); up() }

        assertThat(h.shapes.selectedId.value).isEqualTo(shape.id)
    }

    @Test
    fun `도형 선택 중 텍스트 위를 누르다 시스템 취소 - 선택을 해제하지 않는다`() {
        val h = elementHarness(overlays = listOf(shape))
        h.shapes.select(shape.id)

        touch { down(Offset(300f, 300f)) }
        touch { cancel() }

        assertThat(h.shapes.selectedId.value).isEqualTo(shape.id)
    }

    @Test
    fun `대조 - 도형 선택 중 텍스트 위를 눌러 떼면 선택을 해제한다`() {
        val h = elementHarness(overlays = listOf(shape))
        h.shapes.select(shape.id)

        touch { down(Offset(300f, 300f)); up() }

        assertThat(h.shapes.selectedId.value).isNull()
    }

    // ========================================================================
    // 4. 손글씨
    // ========================================================================

    @Test
    fun `손글씨를 그리다 시스템 취소 - 획을 버리고 이어진 tap 은 새 획으로 시작한다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        hostDrawing(penConfig = PenConfig(penType = PenType.PEN), handwritingViewModel = hw)

        touch { down(Offset(300f, 300f)); moveTo(Offset(300f, 350f)); moveTo(Offset(300f, 400f)) }
        // 취소 전 — 획이 시작됐다.
        verify(exactly = 1) { hw.startLiveStroke(any(), any()) }

        touch { cancel() }

        verify(exactly = 1) { hw.cancelLiveStroke() }
        verify(exactly = 0) { hw.endLiveStroke(any(), any(), any()) }

        // 이어진 tap 은 남은 획에 이어 붙지 않고 새 gesture 로 시작한다.
        touch { down(Offset(100f, 500f)); up() }

        verify(exactly = 2) { hw.startLiveStroke(any(), any()) }
    }

    @Test
    fun `대조 - 손글씨를 그려 떼면 획을 한 번 확정한다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        hostDrawing(penConfig = PenConfig(penType = PenType.PEN), handwritingViewModel = hw)

        touch { down(Offset(300f, 300f)); moveTo(Offset(300f, 350f)); moveTo(Offset(300f, 400f)); up() }

        verify(exactly = 1) { hw.endLiveStroke(any(), any(), any()) }
        verify(exactly = 0) { hw.cancelLiveStroke() }
    }

    // ========================================================================
    // 5. 도형 그리기
    // ========================================================================

    @Test
    fun `도형을 그리다 시스템 취소 - 도형을 버리고 이어진 tap 은 새 도형으로 시작한다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        hostDrawing(inputMode = InputMode.ShapeDrawing, shapeViewModel = sv)

        touch { down(Offset(100f, 100f)); moveTo(Offset(150f, 150f)); moveTo(Offset(200f, 200f)) }
        // 취소 전 — 그리기가 시작됐다.
        verify(exactly = 1) { sv.startDrawing(any(), any()) }

        touch { cancel() }

        verify(exactly = 1) { sv.cancelDrawing() }
        verify(exactly = 0) { sv.commitShape() }

        touch { down(Offset(300f, 400f)); up() }

        verify(exactly = 2) { sv.startDrawing(any(), any()) }
    }

    @Test
    fun `대조 - 도형을 그려 떼면 한 번 확정한다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        hostDrawing(inputMode = InputMode.ShapeDrawing, shapeViewModel = sv)

        touch { down(Offset(100f, 100f)); moveTo(Offset(150f, 150f)); moveTo(Offset(200f, 200f)); up() }

        verify(exactly = 1) { sv.commitShape() }
        verify(exactly = 0) { sv.cancelDrawing() }
    }

    // ========================================================================
    // 6. 지우개
    // ========================================================================

    @Test
    fun `지우개로 문지르다 시스템 취소 - 커서를 거두고 라이브 상태를 정리한다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        hostDrawing(penConfig = PenConfig(penType = PenType.ERASER), handwritingViewModel = hw)

        touch { down(Offset(300f, 300f)); moveTo(Offset(300f, 350f)); moveTo(Offset(300f, 400f)) }
        // 취소 전 — 지우기가 진행 중이다(첫 이동이 slop 을 넘어 판정이 잉크로 나며 첫 down 점 재생 + 이동 두 번).
        verify(exactly = 3) { hw.eraseStrokeElementsAt(pageId, any(), any(), any()) }
        verify(exactly = 0) { hw.clearEraserCursor() }
        verify(exactly = 0) { hw.endErasing() }

        touch { cancel() }

        verify(exactly = 1) { hw.clearEraserCursor() }
        verify(exactly = 1) { hw.cancelLiveStroke() }
        // 이미 지운 획은 되살리지 않는다 — 취소 뒤 지우기 호출이 늘지도 않는다.
        verify(exactly = 3) { hw.eraseStrokeElementsAt(pageId, any(), any(), any()) }
        // 취소로 끝나도 문지르기 끝을 한 번 알려 지운 세 번을 한 단위로 확정한다.
        verify(exactly = 1) { hw.endErasing() }
    }

    @Test
    fun `지우개로 시작 창 안에서 문지르다 시스템 취소 - 미룬 지우기를 버려 아무것도 지우지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        hostDrawing(penConfig = PenConfig(penType = PenType.ERASER), handwritingViewModel = hw)

        touch { down(Offset(300f, 300f)); moveTo(Offset(300f, 302f)) }
        // 지우개 경로에 닿았고(커서), 판정 전(slop 이내)이라 아직 지우지 않았다.
        verify(atLeast = 1) { hw.updateEraserCursor(any(), any(), any()) }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }

        touch { cancel() }

        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 1) { hw.clearEraserCursor() }
        verify(exactly = 1) { hw.cancelLiveStroke() }
    }

    @Test
    fun `지우개로 시작 창 안에서 멈춘 채 창 시간이 지난 뒤 시스템 취소 - 재생하지 않고 버린다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        hostDrawing(penConfig = PenConfig(penType = PenType.ERASER), handwritingViewModel = hw)

        // 2 px 이동 뒤 이동 이벤트 없이 150 ms 가 지나고 취소가 온다. 창 시간은 지났지만 손가락 판정은 대기 중이고(slop 이내 ·
        //   손을 떼지 않음), 시작 창이 닫히는 것만으로는 재생하지 않으므로 미룬 지우기는 버려진다. 취소 판정이 재생보다 먼저인
        //   순서는 이 주입 경로로는 관측되지 않는다 — 합성 취소는 직전 프레임(경과 16 ms · 2 px)의 위치 · 시각을 그대로 실어
        //   판정을 잉크로 내지 않는다.
        touch { down(Offset(300f, 300f)); moveTo(Offset(300f, 302f)); advanceEventTime(150L); cancel() }

        verify(atLeast = 1) { hw.updateEraserCursor(any(), any(), any()) }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 1) { hw.clearEraserCursor() }
        verify(exactly = 1) { hw.cancelLiveStroke() }
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private class ElementHarness(
        val shapes: ElementTransformController<ShapeElement>,
        val images: ElementTransformController<ImageElement>,
        val overlayCommits: List<EditorCommand>,
        private val moveCursorCount: () -> Int,
        private val tapDispatchedCount: () -> Int
    ) {
        val cursorMoves: Int get() = moveCursorCount()
        val tapDispatched: Int get() = tapDispatchedCount()
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeTestRule.onNodeWithTag(tag).performTouchInput(block)
        composeTestRule.waitForIdle()
    }

    private fun a5Page(overlays: List<PageElement>): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    private fun elementHarness(overlays: List<PageElement>): ElementHarness {
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(a5Page(overlays)), metadata = null)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorViewModel.selection } returns MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))
        val overlayCommits = mutableListOf<EditorCommand>()
        var moveCursorCount = 0
        every { editorViewModel.dispatch(any()) } answers {
            when (val command = firstArg<EditorCommand>()) {
                is EditorCommand.ReplaceOverlay, is EditorCommand.RelocateOverlay -> overlayCommits += command
                is EditorCommand.MoveCursor -> moveCursorCount++
                else -> Unit
            }
        }
        var tapDispatchedCount = 0

        val shapes = ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope)
        val images = ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope)
        val elementControllers = ElementControllerSet(
            shapes,
            images,
            hitTestOverlay = { _, point, isCandidate ->
                overlays.lastOrNull { element ->
                    isCandidate(element) &&
                        point.x.value in element.bounds.left.value..element.bounds.right.value &&
                        point.y.value in element.bounds.top.value..element.bounds.bottom.value
                }
            }
        )

        host(
            document = document,
            editorViewModel = editorViewModel,
            elementControllers = elementControllers,
            onTapDispatched = { tapDispatchedCount++ }
        )
        return ElementHarness(shapes, images, overlayCommits, { moveCursorCount }, { tapDispatchedCount })
    }

    private fun hostDrawing(
        inputMode: InputMode = InputMode.TextInput,
        penConfig: PenConfig = PenConfig(),
        handwritingViewModel: HandwritingViewModel = mockk(relaxed = true),
        shapeViewModel: ShapeViewModel? = null
    ) {
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(a5Page(emptyList())), metadata = null)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        // 잉크 경로가 선택을 읽으므로 relaxed mock 이 만들지 못하는 StateFlow<Selection> 을 스텁한다.
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorViewModel.selection } returns MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))
        host(
            document = document,
            editorViewModel = editorViewModel,
            inputMode = inputMode,
            fingerAsPenEnabled = inputMode is InputMode.TextInput,
            penConfig = penConfig,
            handwritingViewModel = handwritingViewModel,
            shapeViewModel = shapeViewModel
        )
    }

    private fun host(
        document: Document,
        editorViewModel: EditorViewModel,
        inputMode: InputMode = InputMode.TextInput,
        fingerAsPenEnabled: Boolean = false,
        penConfig: PenConfig = PenConfig(),
        handwritingViewModel: HandwritingViewModel = mockk(relaxed = true),
        shapeViewModel: ShapeViewModel? = null,
        elementControllers: ElementControllerSet? = null,
        onTapDispatched: () -> Unit = {}
    ) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = inputMode,
                    fingerAsPenEnabled = fingerAsPenEnabled,
                    penConfig = penConfig,
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onTapDispatched = onTapDispatched,
                    onViewportTransform = { transforms += it },
                    viewportCalculator = viewportManager,
                    viewportSizeProvider = { IntSize(nodeWidthPx.toInt(), nodeHeightPx.toInt()) },
                    shapeViewModel = shapeViewModel,
                    elementControllers = elementControllers,
                    modifier = Modifier.testTag(tag)
                )
            }
        }
    }
}
