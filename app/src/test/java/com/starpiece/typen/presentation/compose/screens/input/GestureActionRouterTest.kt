package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.SelectionEdge
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.gesture.GestureAction
import com.starpiece.typen.presentation.gesture.GestureContext
import com.starpiece.typen.presentation.gesture.GrabBase
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [GestureActionRouter] 의 소비 규칙(gesture Spec §7.1 의 소비 열)과 `Deselect` 의 순서 — 실 처리기를 붙이고, 액션마다 프레임의 추적
 * 포인터가 소비됐는지 본다. 기대값은 Spec 의 표에서 옮긴 리터럴이다.
 *
 * 처리기가 하는 일은 각 처리기와 실 입력 레이어의 테스트가 잰다.
 */
class GestureActionRouterTest : BaseTest() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val document = Document.createEmpty()
    private val pageId = document.pages.first().id
    private val resolver = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val handwriting = mockk<HandwritingViewModel>(relaxed = true)
    private val mapping = testMapping({ document }, resolver, dpi = 72f)
    private val pos = PointPx(Px(200f), Px(200f))
    private val base = GrabBase(pageId, PointEMU(Emu(2_540_000L), Emu(2_540_000L)))
    private val elementHit = HitTarget.Element(ElementId.generate(), null, base)
    private val events = mutableListOf<String>()

    private val editor = recordingEditor(ExecutionOutcome.Success).also { editor ->
        every { editor.document } returns MutableStateFlow(document)
        every { editor.dispatch(any()) } answers { if (firstArg<EditorCommand>() is EditorCommand.MoveCursor) events += "커서" }
    }

    @After
    fun cancelScope() = scope.cancel()

    @Test
    fun `입력을 확정하는 액션은 추적 포인터를 소비한다`() {
        listOf(
            GestureAction.TextTap(pos),
            GestureAction.TextMultiTap(pos, count = 2),
            GestureAction.TextLongPress(pos),
            GestureAction.SelectionHandleGrab(HitTarget.SelectionHandle(SelectionEdge.End)),
            GestureAction.SelectionDragTo(pos),
            GestureAction.ElementGrab(elementHit),
            GestureAction.BundleGrab(HitTarget.Bundle(base)),
            GestureAction.ElementDragTo(pos),
            GestureAction.ElementRelease,
            GestureAction.Deselect,
            GestureAction.PlacementStart(pos),
            GestureAction.PlacementMove(pos),
            GestureAction.PlacementEnd
        ).forEach { assertWithMessage("$it").that(consumedBy(it)).isTrue() }
    }

    @Test
    fun `취소 · 선택 신호 · 메뉴 액션은 소비하지 않는다`() {
        listOf(
            GestureAction.SelectionDragEnd,
            GestureAction.ElementCancel,
            GestureAction.ElementTap(elementHit),
            GestureAction.ElementContextMenu(elementHit),
            GestureAction.ElementDeselect,
            GestureAction.BundleContextMenu,
            GestureAction.PlacementCancel,
            GestureAction.StrokeCancel,
            GestureAction.ShapeDrawCancel,
            GestureAction.LassoCancel,
            GestureAction.None
        ).forEach { assertWithMessage("$it").that(consumedBy(it)).isFalse() }
    }

    @Test
    fun `처리기가 배선되지 않은 잡기는 소비하지 않는다`() {
        val router = router(element = null, lasso = null)
        assertThat(consumedBy(GestureAction.ElementGrab(elementHit), router)).isFalse()
        assertThat(consumedBy(GestureAction.BundleGrab(HitTarget.Bundle(base)), router)).isFalse()
    }

    @Test
    fun `화면 이동은 적용했을 때만 소비하고 두 손가락 프레임이면 모든 포인터를 소비한다`() {
        val pan = GestureAction.ViewportTransform(centroid = pos, factor = 1f, panDelta = PointPx(Px(0f), Px(-10f)))
        assertWithMessage("viewport 미측정").that(consumedBy(pan, router(viewportSize = IntSize.Zero))).isFalse()
        assertWithMessage("한 손가락").that(consumedBy(pan)).isTrue()

        val first = finger(1L)
        val second = finger(2L)
        execute(pan, router(), ActionFrame(first, PointerEvent(listOf(first, second)), first.id))
        assertThat(first.isConsumed).isTrue()
        assertThat(second.isConsumed).isTrue()
    }

    @Test
    fun `해제 tap 은 편집형 칸을 확정한 뒤 element 를 풀고 커서를 놓는다`() {
        consumedBy(GestureAction.Deselect)
        assertThat(events).containsExactly("칸 확정", "element 해제", "커서").inOrder()
    }

    private fun consumedBy(action: GestureAction, router: GestureActionRouter = router()): Boolean {
        val change = finger(1L)
        execute(action, router, ActionFrame(change, event = null, trackedId = change.id))
        return change.isConsumed
    }

    private fun execute(action: GestureAction, router: GestureActionRouter, frame: ActionFrame) {
        val session = GestureSession(
            tap = TapSession(),
            selectionDrag = SelectionDragSession(pos, viewportSizeProvider = { IntSize.Zero }, edgeBandPx = Px(0f)),
            placement = PlacementGestureSession()
        )
        val ctx = GestureContext(
            inputMode = InputMode.TextInput,
            fingerAsPenEnabled = false,
            shapeAvailable = false,
            hitTarget = HitTarget.Empty,
            touchSlop = Px(18f)
        )
        router.execute(listOf(action), frame, ctx, session)
    }

    private fun router(
        element: ElementInputHandler? = ElementInputHandler(mapping, controllers(), onSelectionChanging = {}),
        lasso: LassoInputHandler? =
            testLassoHandler(mapping, mockk(relaxed = true)),
        viewportSize: IntSize = IntSize(600, 1200)
    ): GestureActionRouter = GestureActionRouter(
        text = testTextInputHandler(
            mapping,
            editor,
            testTextInputCallbacks(onSelectionChanging = { events += "칸 확정" })
        ),
        element = element,
        lasso = lasso,
        placement = testPlacementHandler(mapping),
        pen = PenInputHandler(mapping, handwriting, PenConfig()),
        eraser = EraserInputHandler(mapping, handwriting),
        shape = ShapeInputHandler(mapping, mockk(relaxed = true)),
        viewport = InputViewportWriter(
            mapping = mapping,
            transformStateProvider = { TransformState.IDENTITY },
            viewportCalculator = resolver,
            viewportSizeProvider = { viewportSize },
            onViewportTransform = {}
        ),
        rotationSnapEnabled = { true },
        tickClock = { 0L }
    )

    private fun controllers(): ElementControllerSet = ElementControllerSet(
        shapeController = ElementTransformController(editor, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope),
        imageController = ElementTransformController(editor, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope),
        onDeselectShape = { events += "element 해제" },
        onDeselectImage = {}
    )

    /** 눌린 채 움직인 손가락 — 아직 소비되지 않았다. */
    private fun finger(id: Long) = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 16L,
        position = Offset(pos.x.value, pos.y.value),
        pressed = true,
        previousUptimeMillis = 0L,
        previousPosition = Offset(pos.x.value, pos.y.value + 10f),
        previousPressed = true,
        isInitiallyConsumed = false,
        type = PointerType.Touch
    )
}
