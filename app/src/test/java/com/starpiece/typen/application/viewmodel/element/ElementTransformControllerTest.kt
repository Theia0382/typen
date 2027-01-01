package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import app.cash.turbine.test
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [ElementTransformController] 라이프사이클 단위 테스트 (주로 Shape 인스턴스로 검증).
 *
 * # type-무관 vs type-특정
 *
 * select / deselect / dispatch 라이프사이클 / owner-null no-op 등 **제네릭 lifecycle** 은
 * [rebuilder] 종류와 무관하므로 Shape 인스턴스로 대표 검증한다. 그러나 **resize anchor 산식** 은
 * type-특정이다 — Image 는 [ImageElementRebuilder] 가 bounds 를 모서리 기반으로 재산출하고
 * transform.scale 을 identity 로 유지(크기 SSoT)하는 반면, Shape 는 [ShapeElementRebuilder] 가
 * geometry 정점을 재배치한다. 따라서 Shape resize 골든이 Image resize 정확성을 대신 커버하지
 * 않는다. Image resize anchor 정밀 골든은 [ElementRebuilderTest] (rebuilder-level) 와 본 클래스의
 * `resize (Image, drag-중)` 케이스(controller-level bounds 재산출·scale identity)가 담당한다.
 *
 * # 검증 영역
 *
 * - **select / deselect**: selectedId / selectedElement / mode StateFlow 전이.
 * - **drag-중 dispatch 0**: move / resize / rotate 는 ephemeral 만 갱신, dispatch 0.
 * - **drag-중 document 미조회**: drag 중 ephemeral base 만 사용 (document 변경이 ephemeral 에
 *   영향 없음).
 * - **finishTransform**: ephemeral element 로 단일 ReplaceOverlay dispatch + mode = SELECTED.
 * - **cancelTransform**: grab 스냅샷 원복 + dispatch 0.
 * - **delete**: 단일 RemoveOverlay dispatch + deselect.
 * - **findOwnerPageId null**: finishTransform / delete no-op (dispatch 0).
 *
 * # 검증 패턴 (ShapeViewModelTest 정합)
 *
 * - [EditorViewModel] mockk(relaxed) — dispatch verify.
 * - `editorViewModel.document` StateFlow 는 [MutableStateFlow] backed stub (controller init 의
 *   `stateIn` eager subscription 정합).
 * - controller `scope` = [runTest] 의 `backgroundScope` (Eagerly stateIn 구동).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementTransformControllerTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>

    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWithOverlays(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ShapeElementRebuilder(),
            elementType = ShapeElement::class,
            scope = scope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

    // ========================================
    // select / deselect
    // ========================================

    @Test
    fun `select — selectedId∕selectedElement∕mode 전이`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)

        controller.select(shape.id)

        assertEquals(shape.id, controller.selectedId.value)
        assertEquals(shape.id, controller.selectedElement.value?.id)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `select — document 에 없는 id 는 no-op`() = runTest {
        val controller = newController(backgroundScope)

        controller.select(ElementId.generate())

        assertNull(controller.selectedId.value)
        assertNull(controller.selectedElement.value)
        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
    }

    @Test
    fun `deselect — 상태 초기화`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        controller.deselect()

        assertNull(controller.selectedId.value)
        assertNull(controller.selectedElement.value)
        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
    }

    // ========================================
    // ephemeralOwnerPageId 라이프사이클 (D5-B / R2 stale-owner)
    // ========================================

    @Test
    fun `select — ephemeralOwnerPageId 를 committed owner 로 seed`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)

        controller.select(shape.id)

        assertEquals(pageId, controller.ephemeralOwnerPageId.value)
    }

    @Test
    fun `deselect — ephemeralOwnerPageId null 초기화`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        controller.deselect()

        assertNull(controller.ephemeralOwnerPageId.value)
    }

    @Test
    fun `beginTransform — ephemeralOwnerPageId 를 committed owner 로 (재)고정`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        controller.beginTransform()

        assertEquals(pageId, controller.ephemeralOwnerPageId.value)
    }

    @Test
    fun `rebaseOwner — owner 갱신 + geometry X·Y rebase`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        val newOwner = PageId.generate()

        controller.rebaseOwner(newOwner, Emu(3_000L), Emu(5_000L))

        // owner 가 새 band 로 갱신.
        assertEquals(newOwner, controller.ephemeralOwnerPageId.value)
        // geometry 는 X·Y rebase — offsetX +3000, offsetY +5000.
        val ephemeral = controller.selectedElement.value
        assertNotNull(ephemeral)
        assertEquals(3000L, ephemeral!!.transform.offsetX.value)
        assertEquals(5000L, ephemeral.transform.offsetY.value)
    }

    @Test
    fun `cancelTransform — 앞서간 rebaseOwner 를 committed owner 로 원복`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        // 재귀속이 앞서 owner 를 다른 band 로 옮긴 상태.
        controller.rebaseOwner(PageId.generate(), Emu(0L), Emu(5000L))

        controller.cancelTransform()

        // committed owner(document 진실)로 원복.
        assertEquals(pageId, controller.ephemeralOwnerPageId.value)
    }

    @Test
    fun `document 재emit (SELECTED-idle) — 앞서간 ephemeral owner 를 committed 로 재동기화 (R2)`() =
        runTest(UnconfinedTestDispatcher()) {
            val shape = shapeElementAt(0, 0, 1000, 1000)
            documentFlow.value = documentWithOverlays(listOf(shape))
            val controller = newController(backgroundScope)
            controller.select(shape.id)
            // stale owner 시뮬레이션 — 재귀속이 owner 를 document 에 없는 band 로 옮겨둔 상태.
            controller.rebaseOwner(PageId.generate(), Emu(0L), Emu(0L))

            // SELECTED-idle 에서 document 재emit → 재정합 관찰자가 committed owner 로 재동기화.
            documentFlow.value = documentWithOverlays(listOf(shape))
            advanceUntilIdle()

            assertEquals(pageId, controller.ephemeralOwnerPageId.value)
        }

    // ========================================
    // rotationCenter (rotation handle drag 각도 산출 base)
    // ========================================

    @Test
    fun `rotationCenter — 선택 element 의 bounds 중심`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        val center = controller.rotationCenter()

        assertEquals(PointEMU(Emu(500), Emu(500)), center)
    }

    @Test
    fun `rotationCenter — 미선택 시 null`() = runTest {
        val controller = newController(backgroundScope)

        assertNull(controller.rotationCenter())
    }

    @Test
    fun `rotationCenter — 이동된(offset!=0) element 는 가시 중심(bounds 중심 + offset)`() = runTest {
        // ElementTransform.apply 순서가 Scale -> Rotate(pivot=bounds 중심) -> Translate(offset) 이므로,
        // 한 번이라도 이동된 element 의 가시(applied) 중심은 bounds 중심 + offset 이다. rotationCenter
        // 가 offset 을 누락하면 move 후 회전 시 잘못된 pivot 으로 각도가 산출되어 회전이 어긋난다.
        // bounds 중심 (500, 500) + offset (300, -200) = 가시 중심 (800, 300) 을 검증.
        val moved = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1000L), Emu(1000L)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(1000L), Emu(1000L)))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform(offsetX = Emu(300L), offsetY = Emu(-200L))
        )
        documentFlow.value = documentWithOverlays(listOf(moved))
        val controller = newController(backgroundScope)
        controller.select(moved.id)

        val center = controller.rotationCenter()

        assertEquals(PointEMU(Emu(800), Emu(300)), center)
    }

    // ========================================
    // drag-중 dispatch 0 (D2=B)
    // ========================================

    @Test
    fun `move (drag-중) — dispatch 0 + ephemeral 누적`() = runTest {
        // 잉크(기본 2pt 돌출 12,700)가 왼쪽·위쪽 벽에 닿는 위치 — 누적 검증이 왼쪽 벽 clamp 에 가리지 않게.
        val shape = shapeElementAt(12_700, 12_700, 13_700, 13_700)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.move(Emu(300L), Emu(-200L))
        controller.move(Emu(100L), Emu(50L))

        // dispatch 0 (drag-중).
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        // ephemeral 누적 = additive (offset 합산). clamp 전 위치 (400, −150) 의 잉크 top 이 −150 으로 위쪽 벽 밖이라
        // offsetY 0 으로 clamp 되고, 잉크 left 400 은 페이지 안이라 offsetX 는 누적 그대로다 (닿은 축만 멈춤 · 잉크 경계 판정).
        val ephemeral = controller.selectedElement.value
        assertNotNull(ephemeral)
        assertEquals(ElementTransform(offsetX = Emu(400), offsetY = Emu(0)), ephemeral!!.transform)
        assertEquals(ElementTransformMode.MOVING, controller.mode.value)
    }

    @Test
    fun `rotate (drag-중) — dispatch 0 + grab 시점 회전에 sweep`() = runTest {
        val shape = shapeElementAt(1_000_000, 1_000_000, 2_000_000, 2_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.rotate(15.0, true)

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        assertEquals(ElementTransform(rotation = 15f), controller.selectedElement.value!!.transform)
        assertEquals(ElementTransformMode.ROTATING, controller.mode.value)
    }

    // ========================================
    // rotate — grab 기준 재계산 · 스냅 · 정규화
    // ========================================

    /** 회전 37° 로 놓인 사각형을 grab 한 controller. */
    private fun grabbedAt37(scope: kotlinx.coroutines.CoroutineScope): ElementTransformController<ShapeElement> {
        val shape = shapeElementAt(1_000_000, 1_000_000, 2_000_000, 2_000_000)
            .let { ShapeElementRebuilder().rebuildRotated(it, 37f) }
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(scope)
        controller.select(shape.id)
        controller.beginTransform()
        return controller
    }

    @Test
    fun `rotate — 목표 근처는 목표에 붙고 허용각 경계는 붙는 쪽이다`() = runTest {
        val controller = grabbedAt37(backgroundScope)

        // 37 + 50 = 87 → 90 · 37 + 57.9 = 94.9 → 90 · 37 + 58 = 95(경계) → 90
        assertEquals(90f, controller.rotate(50.0, true))
        assertEquals(90f, controller.selectedElement.value!!.transform.rotation)
        assertEquals(90f, controller.rotate(57.9, true))
        assertEquals(90f, controller.rotate(58.0, true))
    }

    @Test
    fun `rotate — 허용각 밖은 포인터를 그대로 따른다`() = runTest {
        val controller = grabbedAt37(backgroundScope)

        // 37 + 58.1 = 95.1 · 37 + 62 = 99
        assertEquals(95.1f, controller.rotate(58.1, true)!!, 1e-4f)
        assertEquals(99f, controller.rotate(62.0, true))
        assertEquals(99f, controller.selectedElement.value!!.transform.rotation)
    }

    /**
     * 한 drag 의 프레임 순서 50 → 54 → 63 → 54 → 50 이 90 → 90 → 100 → 90 → 90 — 붙은 결과가 다음 프레임 입력이 되지 않아
     * 포인터가 허용각 밖으로 나가면 곧바로 떨어지고 돌아오면 다시 붙는다. 직전 미리보기에 누적하면 둘째 프레임이 144 가 된다.
     */
    @Test
    fun `rotate — 붙은 각도가 다음 프레임 입력이 되지 않는다`() = runTest {
        val controller = grabbedAt37(backgroundScope)

        val results = listOf(50.0, 54.0, 63.0, 54.0, 50.0).map { controller.rotate(it, true) }

        assertEquals(listOf(90f, 90f, 100f, 90f, 90f), results)
    }

    /**
     * 목표 근처 각도(88°)로 놓여 있던 element 는 잡아 돌리기 시작하는 첫 회전 프레임(sweep 0)부터 목표에 붙는다 — 잡는 순간을
     * 따로 면제하지 않는다. 대조: 스냅을 끈 첫 프레임은 88 그대로다.
     */
    @Test
    fun `rotate — 목표 근처 각도의 element 는 첫 회전 프레임부터 붙는다`() = runTest {
        val shape = shapeElementAt(1_000_000, 1_000_000, 2_000_000, 2_000_000)
            .let { ShapeElementRebuilder().rebuildRotated(it, 88f) }
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        assertEquals(88f, controller.rotate(0.0, false))
        assertEquals(90f, controller.rotate(0.0, true))
    }

    /**
     * 한 drag 안에서 스냅 여부가 프레임마다 바뀌어도(Shift 를 누르고 뗌) 그 프레임 값으로만 정한다 — 같은 sweep 50 에서 켬 90 ·
     * 끔 87 · 다시 켬 90 이고, 바뀌는 순간의 이동은 허용각 이하(3°)다.
     */
    @Test
    fun `rotate — 같은 drag 에서 스냅 여부가 바뀌면 그 프레임 값으로만 정한다`() = runTest {
        val controller = grabbedAt37(backgroundScope)

        val results = listOf(true, false, true).map { controller.rotate(50.0, it) }

        assertEquals(listOf(90f, 87f, 90f), results)
    }

    @Test
    fun `rotate — 스냅을 끄면 목표 근처도 포인터를 그대로 따르고 결과는 0 이상 360 미만으로 접힌다`() = runTest {
        val controller = grabbedAt37(backgroundScope)

        assertEquals(87f, controller.rotate(50.0, false))
        assertEquals(0f, controller.rotate(-37.0, false))
        assertEquals(357f, controller.rotate(-40.0, false))
        assertEquals(357f, controller.selectedElement.value!!.transform.rotation)
    }

    @Test
    fun `rotate (Image) — 0 근처는 0 이고 grab 인스턴스를 그대로 두며 270 근처는 270 이다`() = runTest {
        val image = imageElementAt(1_000_000, 1_000_000, 2_000_000, 2_000_000)
        documentFlow.value = documentWithImageOverlays(listOf(image))
        val controller = newImageController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()
        val grabbed = controller.selectedElement.value

        assertEquals(0f, controller.rotate(-3.0, true))
        assertSame(grabbed, controller.selectedElement.value)
        assertEquals(270f, controller.rotate(272.0, true))
        assertEquals(270f, controller.selectedElement.value!!.transform.rotation)
    }

    @Test
    fun `finishTransform — 스냅으로 grab 시점 각도에 돌아온 회전은 커밋하지 않는다`() = runTest {
        val shape = shapeElementAt(1_000_000, 1_000_000, 2_000_000, 2_000_000)
            .let { ShapeElementRebuilder().rebuildRotated(it, 90f) }
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.rotate(3.0, true)
        controller.finishTransform()

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    /** 대조 leg — 허용각 밖으로 돌려 놓으면 그 각도로 한 번 커밋한다. */
    @Test
    fun `finishTransform — grab 시점과 다른 각도로 놓은 회전은 한 번 커밋한다`() = runTest {
        val shape = shapeElementAt(1_000_000, 1_000_000, 2_000_000, 2_000_000)
            .let { ShapeElementRebuilder().rebuildRotated(it, 90f) }
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        controller.rotate(10.0, true)
        controller.finishTransform()

        verify(exactly = 1) { editorViewModel.dispatch(any()) }
        assertEquals(100f, (captured.captured.element as ShapeElement).transform.rotation)
    }

    /** 450 으로 저장된(접히지 않은) element 를 화면상 같은 90° 에 놓으면 커밋하지 않는다. */
    @Test
    fun `finishTransform — 접히지 않은 회전의 element 를 화면상 같은 각도로 놓으면 커밋하지 않는다`() = runTest {
        val shape = shapeElementAt(1_000_000, 1_000_000, 2_000_000, 2_000_000)
            .let { ShapeElementRebuilder().rebuildRotated(it, 450f) }
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.rotate(2.0, true)
        controller.finishTransform()

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    /**
     * 30° 로 그린 선을 화면상 0° 로 붙여 커밋한 뒤 다시 잡아 움직이지 않고 놓으면 커밋하지 않는다. 저장 회전 리터럴(330)을 직접 넣지
     * 않는다 — 고유 축의 반올림이 Float 한 칸 차이를 낼 수 있어, 스냅 경로가 만든 값으로 다시 잡는다.
     */
    @Test
    fun `finishTransform — 스냅으로 커밋한 선을 다시 잡아 같은 각도로 놓으면 커밋하지 않는다`() = runTest {
        val geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(1_000_000L), Emu(1_000_000L)), PointEMU(Emu(1_866_025L), Emu(1_500_000L))))
        val line = ShapeElement(
            id = ElementId.generate(),
            bounds = geometry.calculateBounds(),
            zOrder = 0,
            shapeType = ShapeType.LINE,
            geometry = geometry,
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
        documentFlow.value = documentWithOverlays(listOf(line))
        val controller = newController(backgroundScope)
        controller.select(line.id)
        controller.beginTransform()
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit
        controller.rotate(-28.0, true)
        controller.finishTransform()
        val committed = captured.captured.element as ShapeElement
        // 화면상 선 방향(고유 축 + 회전)이 0° 로 붙었다 — 360 주기로 0 에서의 거리.
        assertEquals(0.0, Math.IEEEremainder(committed.baseAxisDegrees() + committed.transform.rotation, 360.0), 1e-3)

        documentFlow.value = documentWithOverlays(listOf(committed))
        controller.select(committed.id)
        controller.beginTransform()
        controller.rotate(0.0, true)
        controller.finishTransform()

        verify(exactly = 1) { editorViewModel.dispatch(any()) }
    }

    // ========================================
    // move — owner 페이지 사각형 축별 clamp
    // ========================================

    @Test
    fun `move — 오른쪽 변에 닿은 축만 멈추고 다른 축은 따른다`() = runTest {
        // A4 세로 (0,0)-(7,560,000, 10,692,000). 도형 (6,000,000, 1,000,000)-(7,000,000, 2,000,000).
        // 판정은 잉크 경계 — 기본 2pt 선 돌출 12,700 이 벽에 닿아 표시 right 7,547,300 에서 멈춘다.
        val shape = shapeElementAt(6_000_000, 1_000_000, 7_000_000, 2_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.move(Emu(2_000_000L), Emu(500_000L))

        val visible = controller.selectedElement.value!!.displayBoundsEmu()
        assertEquals(RectEMU(Emu(6_547_300), Emu(1_500_000), Emu(7_547_300), Emu(2_500_000)), visible)
    }

    @Test
    fun `move — 벽에 붙은 뒤 되돌리면 잡은 지점까지 돌아와야 벽에서 떨어진다`() = runTest {
        val shape = shapeElementAt(6_000_000, 1_000_000, 7_000_000, 2_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        controller.move(Emu(2_000_000L), Emu(500_000L))

        // clamp 전 위치 left 8,000,000 → 7,000,000 : 아직 벽 밖 → 가시 left 6,547,300 유지(잉크 벽).
        controller.move(Emu(-1_000_000L), Emu(0L))
        assertEquals(Emu(6_547_300L), controller.selectedElement.value!!.displayBoundsEmu().left)

        // clamp 전 위치 left 6,000,000 : 페이지 안 → 잡은 지점 복귀.
        controller.move(Emu(-1_000_000L), Emu(0L))
        assertEquals(Emu(6_000_000L), controller.selectedElement.value!!.displayBoundsEmu().left)
    }

    @Test
    fun `move — 페이지 안 이동은 항등이다`() = runTest {
        val shape = shapeElementAt(1_000_000, 1_000_000, 2_000_000, 2_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.move(Emu(100_000L), Emu(0L))

        assertEquals(
            RectEMU(Emu(1_100_000), Emu(1_000_000), Emu(2_100_000), Emu(2_000_000)),
            controller.selectedElement.value!!.displayBoundsEmu()
        )
    }

    // ========================================
    // resize — 핸들 변위를 owner 페이지 변에서 멈춤
    // ========================================

    @Test
    fun `resize — 오른쪽 변에 닿은 축만 멈추고 다른 축은 따른다`() = runTest {
        // A4 세로. 도형 (6,000,000, 1,000,000)-(7,000,000, 2,000,000) BOTTOM_RIGHT (+2,000,000, +500,000).
        // 잉크 벽(기본 2pt 돌출 12,700) → 표시 right 7,547,300.
        val shape = shapeElementAt(6_000_000, 1_000_000, 7_000_000, 2_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(2_000_000L), Emu(500_000L))

        assertEquals(
            RectEMU(Emu(6_000_000), Emu(1_000_000), Emu(7_547_300), Emu(2_500_000)),
            controller.selectedElement.value!!.displayBoundsEmu()
        )
    }

    @Test
    fun `resize — 페이지 안 리사이즈는 항등이다`() = runTest {
        val shape = shapeElementAt(6_000_000, 1_000_000, 7_000_000, 2_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(100_000L), Emu(100_000L))

        assertEquals(
            RectEMU(Emu(6_000_000), Emu(1_000_000), Emu(7_100_000), Emu(2_100_000)),
            controller.selectedElement.value!!.displayBoundsEmu()
        )
    }

    @Test
    fun `resize (LINE) — 끝점 핸들은 오른쪽 변에서 멈춘다`() = runTest {
        val line = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(6_000_000), Emu(1_000_000), Emu(7_000_000), Emu(2_000_000)),
            zOrder = 0,
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(Emu(6_000_000), Emu(1_000_000)), PointEMU(Emu(7_000_000), Emu(2_000_000)))
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
        documentFlow.value = documentWithOverlays(listOf(line))
        val controller = newController(backgroundScope)
        controller.select(line.id)
        controller.beginTransform()

        controller.resize(HandlePosition.LINE_END, Emu(2_000_000L), Emu(0L))

        // 잉크 벽 — 기본 2pt ROUND cap 돌출 12,700.
        assertEquals(
            PointEMU(Emu(7_547_300), Emu(2_000_000)),
            controller.selectedElement.value!!.geometry.vertices[1]
        )
    }

    @Test
    fun `resize (Image) — 꼭짓점 핸들은 종횡비를 지킨 채 벽 쪽 성분만 멈춰 오른쪽 변에 닿는다`() = runTest {
        // 2:1 이미지 (5,060,000, 1,000,000)-(7,060,000, 2,000,000) BOTTOM_RIGHT (+2,000,000, 0).
        // 꼭짓점 배율 s = 1 + (2dx + dy)/5,000,000 — 무clamp 면 s = 1.8 → right 8,660,000 · bottom 2,800,000.
        // 오른쪽 변은 x 에 2배 민감해 x 를 멈추고 y = 0 을 따른다: 2dx ≤ 1,250,000 → dx = 625,000 에서 s = 1.25.
        val image = imageElementAt(5_060_000, 1_000_000, 7_060_000, 2_000_000)
        documentFlow.value = documentWithImageOverlays(listOf(image))
        val controller = newImageController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()

        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(2_000_000L), Emu(0L))

        assertEquals(
            RectEMU(Emu(5_060_000), Emu(1_000_000), Emu(7_560_000), Emu(2_250_000)),
            controller.selectedElement.value!!.displayBoundsEmu()
        )
    }

    // ========================================
    // finishTransform — 놓는 순간 page 안으로 평행 이동
    // ========================================

    @Test
    fun `finishTransform — 회전으로 page 밖에 나간 모서리는 놓는 순간 page 안으로 들어온다`() = runTest {
        // 오른쪽 변에 붙은 1,000,000 정사각형 45° → 가시 폭 1,414,213 · right 7,767,106 (page 밖).
        // 놓는 순간 잉크(기본 2pt 돌출 12,700)가 벽에 닿도록 → 표시 right 7,547,300.
        val shape = shapeElementAt(6_560_000, 1_000_000, 7_560_000, 2_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        controller.rotate(45.0, true)
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        controller.finishTransform()

        val committed = captured.captured.element.displayBoundsEmu()
        assertEquals(Emu(7_547_300L), committed.right)
        assertEquals(Emu(1_414_213L), committed.width)
        // ephemeral 도 커밋한 인스턴스로 갱신된다.
        assertSame(captured.captured.element, controller.selectedElement.value)
    }

    @Test
    fun `finishTransform — 벽에서 멈춘 리사이즈는 놓는 순간 옮기지 않고 조작 중 인스턴스 그대로 커밋한다`() = runTest {
        // 회전 가드의 대조 leg — 잉크 right 가 page 변(7,560,000 — 표시 right 7,547,300)과 같아 평행
        // 이동량 0, 재생성 없음.
        val shape = shapeElementAt(6_000_000, 1_000_000, 7_000_000, 2_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(2_000_000L), Emu(500_000L))
        val ephemeral = controller.selectedElement.value
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        controller.finishTransform()

        assertSame(ephemeral, captured.captured.element)
        assertEquals(
            RectEMU(Emu(6_000_000), Emu(1_000_000), Emu(7_547_300), Emu(2_500_000)),
            captured.captured.element.displayBoundsEmu()
        )
    }

    @Test
    fun `move (Image) — 페이지보다 넓은 이미지는 페이지를 덮는 범위에서만 움직인다`() = runTest {
        // 폭 9,000,000 > 7,560,000 — 허용 left ∈ [−1,440,000, 0].
        val image = imageElementAt(0, 1_000_000, 9_000_000, 2_000_000)
        documentFlow.value = documentWithImageOverlays(listOf(image))
        val controller = newImageController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()

        controller.move(Emu(500_000L), Emu(0L))
        assertEquals(Emu(0L), controller.selectedElement.value!!.displayBoundsEmu().left)

        controller.move(Emu(-2_500_000L), Emu(0L))
        assertEquals(Emu(-1_440_000L), controller.selectedElement.value!!.displayBoundsEmu().left)
    }

    @Test
    fun `resize (drag-중) — dispatch 0 + grab-base total-delta ephemeral`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        // grab-base total: 두 프레임 누적 total = (100, 100) (증분 아님 — 매 프레임 total 재적용).
        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(60L), Emu(60L))
        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        // grab-base: 최종 ephemeral = grabSnapshot 에 total (100,100) 적용 = bounds (0,0,1100,1100).
        val ephemeral = controller.selectedElement.value
        assertNotNull(ephemeral)
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1100), Emu(1100)), ephemeral!!.bounds)
        assertEquals(ElementTransformMode.RESIZING, controller.mode.value)
    }

    @Test
    fun `resize (Image, drag-중) — bounds 모서리 재산출 + scale identity (type-특정 anchor)`() = runTest {
        // Shape resize 골든이 Image resize 를 대신 커버하지 않음(type-특정 anchor) — Image 는
        // [ImageElementRebuilder] 가 잡은 꼭짓점만 이동하고 반대편을 고정해 bounds 를 재산출하며,
        // transform.scale 은 identity 로 유지(bounds 가 크기 SSoT)한다.
        val image = imageElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithImageOverlays(listOf(image))
        val controller = newImageController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()

        // BOTTOM_RIGHT total (100,100): topLeft (0,0) 고정, bottomRight (1000,1000)→(1100,1100).
        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        val ephemeral = controller.selectedElement.value
        assertNotNull(ephemeral)
        // bounds 모서리 재산출(반대편 topLeft 고정) — scale 배율이 아니라 bounds 크기 변화.
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1100), Emu(1100)), ephemeral!!.bounds)
        // scale identity 유지(크기 SSoT = bounds).
        assertEquals(1f, ephemeral.transform.scaleX, 1e-4f)
        assertEquals(1f, ephemeral.transform.scaleY, 1e-4f)
        assertEquals(ElementTransformMode.RESIZING, controller.mode.value)
    }

    @Test
    fun `drag-중 document 변경 — ephemeral 미영향 (R5)`() = runTest {
        // 벽과 무관한 누적 검증 — 잉크(선 두께 절반 12,700)가 페이지 안에 들도록 모서리에서 띄운 fixture.
        val shape = shapeElementAt(100_000, 100_000, 101_000, 101_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        controller.move(Emu(300L), Emu(0L))

        // drag-중 document 가 외부에서 변경되어도 ephemeral 은 직전 ephemeral base 로 누적.
        documentFlow.value = documentWithOverlays(emptyList())
        controller.move(Emu(100L), Emu(0L))

        val ephemeral = controller.selectedElement.value
        assertNotNull(ephemeral)
        // document 미조회 — 직전 ephemeral(offset 300) 위 100 누적 = 400.
        assertEquals(400L, ephemeral!!.transform.offsetX.value)
    }

    // ========================================
    // finishTransform / cancelTransform
    // ========================================

    @Test
    fun `finishTransform — 단일 ReplaceOverlay dispatch + mode SELECTED`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        controller.move(Emu(300L), Emu(-200L))

        controller.finishTransform()

        // 단일 ReplaceOverlay dispatch (ephemeral element 인자).
        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.ReplaceOverlay(pageId, controller.selectedElement.value!!)
            )
        }
        verify(exactly = 1) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `cancelTransform — grab 스냅샷 원복 + dispatch 0`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        controller.move(Emu(300L), Emu(-200L))

        controller.cancelTransform()

        // 원복 — grab 스냅샷(IDENTITY transform) 으로 복귀.
        assertEquals(ElementTransform.IDENTITY, controller.selectedElement.value?.transform)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
    }

    @Test
    fun `조작 1회(grab→drag→drag→release) — 총 ReplaceOverlay dispatch 1 (Undo 무오염, TC-F1c)`() = runTest {
        // 조작 1회 전체 시퀀스(grab → 여러 프레임 drag → release)에서 도메인 반영(Undo entry)을
        // 쌓는 ReplaceOverlay dispatch 가 정확히 1 번만 발생함을 검증한다. drag 중 dispatch 0 +
        // finishTransform 단일 dispatch 가 합쳐져 "조작 1회 = Undo entry 1" 을 보장(F1 ephemeral-body
        // 가 dispatch 추가 없이 미리보기를 제공하므로 Undo 가 오염되지 않음).
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        controller.beginTransform()
        controller.move(Emu(100L), Emu(50L))   // drag 프레임 1
        controller.move(Emu(80L), Emu(20L))    // drag 프레임 2
        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(40L), Emu(40L))  // drag 프레임 3
        controller.finishTransform()  // release — 단일 커밋

        // 조작 1회 전체에서 ReplaceOverlay 는 정확히 1 회 (drag 0 + release 1).
        verify(exactly = 1) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `finishTransform — owner page 식별 실패 시 dispatch 0 + ephemeral grab 원복`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        controller.move(Emu(300L), Emu(0L))

        // owner page 식별 실패 (document 에서 element 제거 — engine NoOp 등가).
        documentFlow.value = documentWithOverlays(emptyList())
        controller.finishTransform()

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        // document 무변동이므로 미커밋 미리보기(offset 300)를 grab 시점(IDENTITY)으로 원복.
        assertEquals(ElementTransform.IDENTITY, controller.selectedElement.value?.transform)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `finishTransform — 변환 0 (tap-select) 시 dispatch 0 + mode SELECTED`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        // move / resize / rotate 미호출 (down → up, 이동 0) — mode 는 SELECTED 유지.
        controller.finishTransform()

        // dirty-guard — 변환 없음 = ReplaceOverlay dispatch 0 (Undo 폭증 차단).
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
        // 선택은 보존 — ephemeral 은 select 시점 element 그대로.
        assertEquals(shape.id, controller.selectedElement.value?.id)
        assertEquals(ElementTransform.IDENTITY, controller.selectedElement.value?.transform)
    }

    /**
     * 선택 없이 grab → 조작 → release 해도 어떤 명령도 나가지 않고 mode 가 IDLE 로 남는다 — 조작 대상이
     * 없으면 move / resize / rotate 가 조작 상태로 들어가지 않는다.
     */
    @Test
    fun `transform — 선택 없음 시 begin∕move∕resize∕rotate∕finish 가 dispatch 0 + mode IDLE 유지`() = runTest {
        documentFlow.value = documentWithOverlays(listOf(shapeElementAt(0, 0, 1000, 1000)))
        val controller = newController(backgroundScope)

        controller.beginTransform()
        controller.move(Emu(100L), Emu(100L))
        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))
        assertNull(controller.rotate(45.0, true))
        controller.finishTransform()

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
        assertNull(controller.selectedElement.value)
    }

    /** 이미지 controller 도 같다 — 선택 없는 grab → 조작 → release 는 명령 0 · mode IDLE. */
    @Test
    fun `transform (Image) — 선택 없음 시 begin∕move∕resize∕rotate∕finish 가 dispatch 0 + mode IDLE 유지`() = runTest {
        documentFlow.value = documentWithImageOverlays(listOf(imageElementAt(0, 0, 1000, 1000)))
        val controller = newImageController(backgroundScope)

        controller.beginTransform()
        controller.move(Emu(100L), Emu(100L))
        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))
        assertNull(controller.rotate(45.0, true))
        controller.finishTransform()

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
        assertNull(controller.selectedElement.value)
    }

    // ========================================
    // delete
    // ========================================

    @Test
    fun `delete — 단일 RemoveOverlay dispatch + deselect`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        controller.delete()

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, shape.id)) }
        assertNull(controller.selectedId.value)
        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
    }

    @Test
    fun `delete — 선택 없음 시 dispatch 0`() = runTest {
        val controller = newController(backgroundScope)

        controller.delete()

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>()) }
    }

    @Test
    fun `delete — owner page 식별 실패 시 dispatch 0 + deselect`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)
        documentFlow.value = documentWithOverlays(emptyList())

        controller.delete()

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>()) }
        assertNull(controller.selectedId.value)
    }

    // ========================================
    // findHandleAt
    // ========================================

    @Test
    fun `findHandleAt — corner handle grab (rotation 0)`() = runTest {
        // 핸들 간 간격이 hit 반경(24dp = 137,160 EMU @ dpi 160)보다 충분히 큰 대형 shape —
        // 인접 핸들 오hit 방지 (간격 500000 EMU >> 2*137,160).
        val shape = shapeElementAt(0, 0, 1_000_000, 1_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        // BOTTOM_RIGHT handle 좌표 (1000000, 1000000) 정확 — 거리 0 이라 반경 값과 무관하게 hit.
        val handle = controller.findHandleAt(PointEMU(Emu(1_000_000), Emu(1_000_000)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L))

        assertEquals(HandlePosition.BOTTOM_RIGHT, handle)
    }

    @Test
    fun `findHandleAt — 선택 없음 시 null`() = runTest {
        val controller = newController(backgroundScope)

        assertNull(controller.findHandleAt(PointEMU(Emu(1000), Emu(1000)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L)))
    }

    @Test
    fun `findHandleAt — 주입 반경 밖·안 점의 hit-miss (zoom 보정 전달)`() = runTest {
        val shape = shapeElementAt(0, 0, 1_000_000, 1_000_000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        // BOTTOM_RIGHT handle 좌표 (1000000, 1000000) 으로부터 거리 120,000 인 점.
        val point = PointEMU(Emu((1_000_000 - 120_000).toLong()), Emu(1_000_000))

        // 반경 100,000(거리 120,000 밖) 으로는 miss.
        assertNull(controller.findHandleAt(point, hitRadiusEmu = Emu(100_000L), rotationHandleOffsetEmu = Emu(228_600L)))
        // 반경 150,000(거리 120,000 안) 으로는 hit — controller 가 반경을 그대로 findHandleAt 에 전달.
        assertEquals(
            HandlePosition.BOTTOM_RIGHT,
            controller.findHandleAt(point, hitRadiusEmu = Emu(150_000L), rotationHandleOffsetEmu = Emu(228_600L))
        )
    }

    // ========================================
    // containsBody (body grab 판정 — findHandleAt 1:1 대칭, page-agnostic)
    // ========================================

    @Test
    fun `containsBody — identity element bounds 내부 점은 true`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        // identity 변환 — inverseTransformPoint 가 point 그대로 반환, bounds.contains 직접 판정.
        assertEquals(true, controller.containsBody(PointEMU(Emu(500), Emu(500))))
        // 좌상단 경계는 포함(반열림 left/top 포함).
        assertEquals(true, controller.containsBody(PointEMU(Emu(0), Emu(0))))
    }

    @Test
    fun `containsBody — identity element bounds 외부 점은 false`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)
        controller.select(shape.id)

        // bounds 밖.
        assertEquals(false, controller.containsBody(PointEMU(Emu(1500), Emu(500))))
        // 우/하단 경계는 제외(반열림 right/bottom 제외) — RectEMU.contains 정합.
        assertEquals(false, controller.containsBody(PointEMU(Emu(1000), Emu(500))))
        assertEquals(false, controller.containsBody(PointEMU(Emu(500), Emu(1000))))
    }

    @Test
    fun `containsBody — 이동된(offset!=0) element 는 역변환 후 bounds 판정`() = runTest {
        // offset (300, -200) 인 element. inverseApplyWithBounds 가 point 에서 offset 을 역으로 빼므로
        // (applied 가시 좌표 - offset) 이 원본 bounds 안인지로 판정한다. 가시 중심 (800, 300) 은
        // 역변환 시 (800-300, 300-(-200)) = (500, 500) 으로 bounds (0,0,1000,1000) 내부 → true.
        val moved = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1000L), Emu(1000L)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(1000L), Emu(1000L)))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform(offsetX = Emu(300L), offsetY = Emu(-200L))
        )
        documentFlow.value = documentWithOverlays(listOf(moved))
        val controller = newController(backgroundScope)
        controller.select(moved.id)

        // 가시 중심 (800, 300) → 역변환 (500, 500) → 내부 true.
        assertEquals(true, controller.containsBody(PointEMU(Emu(800), Emu(300))))
        // 원래 bounds 중심 (500, 500) 은 이동 후 가시 영역 밖 → 역변환 (200, 700) 도 내부지만
        // 가시 좌표계로는 element 가 (300,-200)~(1300,800) 로 이동했으므로 (500,500) 은 내부.
        // 명확한 외부: 가시 좌표 (1500, 300) → 역변환 (1200, 500) → x=1200 >= right(1000) → false.
        assertEquals(false, controller.containsBody(PointEMU(Emu(1500), Emu(300))))
    }

    @Test
    fun `containsBody — 회전된 element pivot(가시 중심)은 회전 불변 내부`() = runTest {
        // 90도 회전 정사각형. pivot = bounds 중심 (500, 500), 회전 역변환은 중심을 불변으로 두므로
        // 가시 중심 (500, 500) 은 역변환 후에도 (500, 500) → bounds 내부 → true (회전 불변 점).
        val rotated = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1000L), Emu(1000L)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(1000L), Emu(1000L)))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform(rotation = 90f)
        )
        documentFlow.value = documentWithOverlays(listOf(rotated))
        val controller = newController(backgroundScope)
        controller.select(rotated.id)

        assertEquals(true, controller.containsBody(PointEMU(Emu(500), Emu(500))))
    }

    @Test
    fun `containsBody — 90도 회전 직사각형은 회전 의존 점에서 identity 와 다른 판정`() = runTest {
        // 가로로 넓고 낮은 직사각형(0,0,1000,400)을 90도 회전. pivot = geometry bounds 중심 (500,200).
        // 정사각형과 달리 회전 시 가시 영역이 세로로 길어지므로, 한 점의 containsBody 결과가
        // rotation 을 실제로 통과하는지(=inverseTransformPoint 가 회전을 반영하는지)를 독립 입증한다.
        //
        // 가시 점 (500, 600): rotation==0(identity) 이면 역변환 = (500,600) → bounds(0,0,1000,400) 의
        //   y=600 >= bottom(400) → 외부(false). 즉 회전을 무시하는 구현이라면 false 가 나온다.
        // rotation==90 이면 inverseApply(rad=-90°: cos=0, sin=-1) 로
        //   invX = (point.y - cy) + cx = (600-200) + 500 = 900,
        //   invY = -(point.x - cx) + cy = -(500-500) + 200 = 200 → 역변환 (900,200)
        //   → bounds(0,0,1000,400) 내부(x=900<1000, y=200<400) → true.
        // identity(false) ≠ rotation(true) 이므로 이 단정은 회전 무시 구현에서 실패한다(준-항진 아님).
        val rotatedRect = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1000L), Emu(400L)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(1000L), Emu(400L)))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform(rotation = 90f)
        )
        documentFlow.value = documentWithOverlays(listOf(rotatedRect))
        val controller = newController(backgroundScope)
        controller.select(rotatedRect.id)

        // 회전 반영 시 내부(true) — 회전 무시 구현이라면 false 가 나오는 점.
        assertEquals(true, controller.containsBody(PointEMU(Emu(500), Emu(600))))

        // 대칭 음성 가드: 같은 회전에서 가시 영역 밖 점(가로로 멀리, 세로 narrow 영역 밖)은 false.
        // 가시 점 (900, 200): invX = (200-200)+500 = 500, invY = -(900-500)+200 = -200
        //   → 역변환 (500,-200) → y=-200 < top(0) → 외부(false).
        assertEquals(false, controller.containsBody(PointEMU(Emu(900), Emu(200))))
    }

    @Test
    fun `containsBody — 선택 없음 시 false`() = runTest {
        val controller = newController(backgroundScope)

        assertEquals(false, controller.containsBody(PointEMU(Emu(500), Emu(500))))
    }

    // ========================================
    // contextMenuRequest
    // ========================================

    @Test
    fun `requestContextMenu — contextMenuRequest emit + dismiss`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)

        controller.requestContextMenu(shape.id)
        assertEquals(ContextMenuRequest(shape.id), controller.contextMenuRequest.value)

        controller.dismissContextMenu()
        assertNull(controller.contextMenuRequest.value)
    }

    @Test
    fun `deselect — 선택 해제 시 contextMenuRequest 도 함께 소거`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)

        controller.select(shape.id)
        controller.requestContextMenu(shape.id)
        assertEquals(ContextMenuRequest(shape.id), controller.contextMenuRequest.value)

        controller.deselect()

        assertNull(controller.contextMenuRequest.value)
    }

    @Test
    fun `재-emit 핸드셰이크 — dismiss(null) 선행 시 동일 id 재요청이 재-emit`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)

        controller.contextMenuRequest.test {
            // 초기값 (StateFlow 는 현재값 즉시 방출).
            assertNull(awaitItem())

            // 1차 요청 → emit.
            controller.requestContextMenu(shape.id)
            assertEquals(ContextMenuRequest(shape.id), awaitItem())

            // dismiss → null 전이.
            controller.dismissContextMenu()
            assertNull(awaitItem())

            // 동일 id 재요청 → dismiss(null) 가 선행했으므로 null -> value 전이가 발생,
            // StateFlow equality-distinct 를 통과해 재-emit 이 보장된다 (핸드셰이크 성립).
            controller.requestContextMenu(shape.id)
            assertEquals(ContextMenuRequest(shape.id), awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `재-emit 핸드셰이크 (대조) — dismiss 누락 시 동일 id 재요청은 재-emit 없음`() = runTest {
        val shape = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        val controller = newController(backgroundScope)

        controller.contextMenuRequest.test {
            assertNull(awaitItem())

            // 1차 요청 → emit.
            controller.requestContextMenu(shape.id)
            assertEquals(ContextMenuRequest(shape.id), awaitItem())

            // dismiss 없이 동일 id 재요청 → data class 동치라 StateFlow equality-distinct 에 의해
            // 동일 값으로 판정, 재-emit 이 발화하지 않는다 (대조군).
            controller.requestContextMenu(shape.id)
            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    // ========================================
    // document 재정합 (Undo 핸들 재동기 — D6/R2)
    // ========================================

    @Test
    fun `document reverted emit (Undo 모사) — SELECTED 에서 핸들 reverted 재정합 (D6, pre-fix RED)`() = runTest(UnconfinedTestDispatcher()) {
        // backgroundScope 가 Unconfined 라 document emit 시 재정합 관찰자가 동기 처리된다.
        // 관찰자 미배선 시 finishTransform 후 ephemeral(MOVED) 이 잔류해 IDENTITY 단정이 RED 가 된다.
        // reverted document emit 이 실제로 관찰자를 발화시켜 핸들을 IDENTITY 로 snap 해야만 GREEN.
        val id = ElementId.generate()
        documentFlow.value = documentWithOverlays(listOf(shapeWithTransform(id, ElementTransform.IDENTITY)))
        val controller = newController(backgroundScope)
        controller.select(id)
        controller.beginTransform()
        controller.move(Emu(300L), Emu(-200L))   // ephemeral MOVED (offset 300,-200).
        controller.finishTransform() // mode=SELECTED, ReplaceOverlay dispatch(mockk no-op), ephemeral=MOVED.

        // 실 engine 의 ReplaceOverlay 커밋 모사 — document 가 MOVED 로 갱신.
        documentFlow.value = documentWithOverlays(listOf(shapeWithTransform(id, ElementTransform(offsetX = Emu(300), offsetY = Emu(-200)))))
        advanceUntilIdle()
        // committed geometry 와 ephemeral 동일 — 무변화 정합 sanity.
        assertEquals(300L, controller.selectedElement.value?.transform?.offsetX?.value)

        // Undo 모사 — document 가 조작 직전(IDENTITY)으로 되돌아감.
        documentFlow.value = documentWithOverlays(listOf(shapeWithTransform(id, ElementTransform.IDENTITY)))
        advanceUntilIdle()

        // 핸들이 reverted(IDENTITY)로 snap — AC1 end-to-end 핵심. (pre-fix: MOVED offset 300 잔류 RED)
        assertEquals(ElementTransform.IDENTITY, controller.selectedElement.value?.transform)
        assertEquals(id, controller.selectedElement.value?.id)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `MOVING 중 document emit — ephemeral 우선 재정합 skip (R2)`() = runTest(UnconfinedTestDispatcher()) {
        // mode-게이트 검증 — 관찰자에 mode 가드가 없으면 외부 document(-999)로 재정합되어 RED.
        // 벽과 무관한 검증 — 이동 (300, −200) 이 벽에 닿지 않도록(잉크 12,700 포함) 모서리에서 띄운 fixture.
        val id = ElementId.generate()
        documentFlow.value = documentWithOverlays(listOf(shapeWithTransform(id, ElementTransform.IDENTITY, origin = 1_000_000L)))
        val controller = newController(backgroundScope)
        controller.select(id)
        controller.beginTransform()
        controller.move(Emu(300L), Emu(-200L))   // mode=MOVING, ephemeral offset 300.

        // 변환 활성 중 document 가 외부 변경되어도 관찰자는 skip (live preview 무간섭).
        documentFlow.value = documentWithOverlays(listOf(shapeWithTransform(id, ElementTransform(offsetX = Emu(-999), offsetY = Emu(0)), origin = 1_000_000L)))
        advanceUntilIdle()

        // mode=MOVING → 관찰자 skip → ephemeral(offset 300) 유지.
        assertEquals(300L, controller.selectedElement.value?.transform?.offsetX?.value)
        assertEquals(ElementTransformMode.MOVING, controller.mode.value)
    }

    @Test
    fun `선택 중 element document 소멸 — 관찰자 deselect (undo-of-insert∕redo-of-delete, pre-fix RED)`() = runTest(UnconfinedTestDispatcher()) {
        // 선택(selectedId≠null) 중 element 가 document 에서 사라지는 경로 — 관찰자 미배선 시 선택이
        // 잔류해 assertNull 이 RED. (UDQ-5 의 undo-of-DELETE 경로는 아래 별도 테스트가 잠근다.)
        val id = ElementId.generate()
        documentFlow.value = documentWithOverlays(listOf(shapeWithTransform(id, ElementTransform.IDENTITY)))
        val controller = newController(backgroundScope)
        controller.select(id)

        // element 가 document 에서 사라짐(예: Undo of insert / Redo of delete) → 핸들 해제.
        documentFlow.value = documentWithOverlays(emptyList())
        advanceUntilIdle()

        assertNull(controller.selectedId.value)
        assertNull(controller.selectedElement.value)
        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
    }

    @Test
    fun `undo-of-delete — 복원돼도 미재선택 (UDQ-5=A, 핸들 복원 안 함)`() = runTest(UnconfinedTestDispatcher()) {
        // UDQ-5=A: delete 로 deselect 된 뒤 그 delete 를 Undo 하여 element 가 document 로 복원돼도
        // 관찰자는 selectedId==null 이라 재선택을 skip 한다(선택 복원 안 함).
        val id = ElementId.generate()
        documentFlow.value = documentWithOverlays(listOf(shapeWithTransform(id, ElementTransform.IDENTITY)))
        val controller = newController(backgroundScope)
        controller.select(id)

        // delete → deselect(selectedId=null, RemoveOverlay dispatch=mockk no-op). document 제거 모사.
        controller.delete()
        documentFlow.value = documentWithOverlays(emptyList())
        advanceUntilIdle()
        assertNull(controller.selectedId.value)

        // undo-of-delete 모사 — document 에 element 복원. 관찰자는 selectedId==null → 재선택 skip.
        documentFlow.value = documentWithOverlays(listOf(shapeWithTransform(id, ElementTransform.IDENTITY)))
        advanceUntilIdle()

        assertNull("복원돼도 selectedId 미재선택 (UDQ-5=A)", controller.selectedId.value)
        assertNull("복원돼도 selectedElement 미재선택 (UDQ-5=A)", controller.selectedElement.value)
        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
    }

    // ========================================
    // Fixture helpers (ShapeViewModelTest 정합)
    // ========================================

    private fun shapeWithTransform(id: ElementId, transform: ElementTransform, origin: Long = 0L): ShapeElement =
        ShapeElement(
            id = id,
            bounds = RectEMU(Emu(origin), Emu(origin), Emu(origin + 1000L), Emu(origin + 1000L)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(origin), Emu(origin)), PointEMU(Emu(origin + 1000L), Emu(origin + 1000L)))),
            style = ShapeStyle.DEFAULT,
            transform = transform
        )

    private fun shapeElementAt(left: Int, top: Int, right: Int, bottom: Int): ShapeElement {
        require(right > left)
        require(bottom > top)
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(Emu(left.toLong()), Emu(top.toLong())),
                PointEMU(Emu(right.toLong()), Emu(bottom.toLong()))
            )
        )
        return ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = geometry,
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
    }

    private fun documentWithOverlays(
        overlays: List<ShapeElement>,
        actualPageId: PageId = pageId
    ): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val customPage = PermanentPage(
            id = actualPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Image type-특정 resize anchor 검증용 helper (ImageElementRebuilder + ImageElement::class)
    // ─────────────────────────────────────────────────────────────────────────

    private fun newImageController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ImageElementRebuilder(),
            elementType = ImageElement::class,
            scope = scope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

    private fun imageElementAt(left: Int, top: Int, right: Int, bottom: Int): ImageElement {
        require(right > left)
        require(bottom > top)
        return testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = 0,
            media = testMedia("media/img-fixture.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle.DEFAULT
        )
    }

    private fun documentWithImageOverlays(
        overlays: List<ImageElement>,
        actualPageId: PageId = pageId
    ): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val customPage = PermanentPage(
            id = actualPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }
}
