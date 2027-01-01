package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.OverlayReorder
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.Emu

/**
 * [ElementTransformController.enabledReorders] / [ElementTransformController.reorder] 단위 테스트.
 *
 * 겹침 층 순서 연산 자체([OverlayReorder]·[com.starpiece.typen.document.model.Document.enabledReorders])
 * 는 도메인 레벨에서 이미 리터럴 오라클로 검증되어 있다 — 본 클래스는 controller 가 그 위에
 * 얹는 **wiring** (선택 축 결합 · 조작-중 가드 · dispatch 환류 · document 재정합 시 재산출)만
 * 검증한다.
 *
 * # 검증 패턴 ([ElementTransformControllerTest.kt] `:77-86` 와 동형)
 *
 * - [EditorViewModel] 은 mockk(relaxed) — dispatch 호출만 verify.
 * - `editorViewModel.document` StateFlow 는 [MutableStateFlow] backed 로 stub — controller init 의
 *   `enabledReorders` `stateIn` eager subscription 정합.
 * - controller `scope` = [runTest] 의 `backgroundScope` (Eagerly stateIn 구동).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementTransformControllerReorderTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>

    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWithMixedOverlays(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newShapeController(scope: CoroutineScope) =
        ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ShapeElementRebuilder(),
            elementType = ShapeElement::class,
            scope = scope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

    private fun newImageController(scope: CoroutineScope) =
        ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ImageElementRebuilder(),
            elementType = ImageElement::class,
            scope = scope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

    // ========================================
    // T-S5-1 — 무선택 null
    // ========================================

    @Test
    fun `enabledReorders — 무선택 null`() = runTest(UnconfinedTestDispatcher()) {
        val controller = newShapeController(backgroundScope)

        assertNull(controller.enabledReorders.value)
    }

    // ========================================
    // T-S5-2 — 선택 축 결합(Document·selectedId 결합 산출)
    // ========================================

    @Test
    fun `enabledReorders — 3원소 겹침 층에서 첫 원소 선택은 앞으로 방향 둘만`() = runTest(UnconfinedTestDispatcher()) {
        val s1 = shapeElementAt(0, 0, 1000, 1000)
        val k1 = strokeElementAt(0, 0, 1000, 1000)
        val i1 = imageElementAt(0, 0, 1000, 1000)
        val s2 = shapeElementAt(0, 0, 1000, 1000)
        val k2 = strokeElementAt(0, 0, 1000, 1000)
        // Planning 원장 리스트 L = [S1, K1, I1, S2, K2] (합성 [S1, I1, S2, K1, K2]) — 손글씨는 이웃이 아니다.
        documentFlow.value = documentWithMixedOverlays(listOf(s1, k1, i1, s2, k2))
        val controller = newShapeController(backgroundScope)

        controller.select(s1.id)
        advanceUntilIdle()

        assertEquals(setOf(OverlayReorder.TO_FRONT, OverlayReorder.FORWARD), controller.enabledReorders.value)
    }

    @Test
    fun `enabledReorders — 3원소 겹침 층에서 가운데 원소 선택은 4방향 전부`() = runTest(UnconfinedTestDispatcher()) {
        val s1 = shapeElementAt(0, 0, 1000, 1000)
        val k1 = strokeElementAt(0, 0, 1000, 1000)
        val i1 = imageElementAt(0, 0, 1000, 1000)
        val s2 = shapeElementAt(0, 0, 1000, 1000)
        val k2 = strokeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithMixedOverlays(listOf(s1, k1, i1, s2, k2))
        val controller = newImageController(backgroundScope)

        controller.select(i1.id)
        advanceUntilIdle()

        assertEquals(
            setOf(OverlayReorder.TO_FRONT, OverlayReorder.FORWARD, OverlayReorder.BACKWARD, OverlayReorder.TO_BACK),
            controller.enabledReorders.value
        )
    }

    // ========================================
    // T-S5-3 — 조작-중 가드(beginTransform 중 · crop 세션 중)
    // ========================================

    @Test
    fun `enabledReorders — drag 중(MOVING)에는 빈 집합`() = runTest(UnconfinedTestDispatcher()) {
        val s1 = shapeElementAt(0, 0, 1000, 1000)
        val i1 = imageElementAt(0, 0, 1000, 1000)
        val s2 = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithMixedOverlays(listOf(s1, i1, s2))
        val controller = newShapeController(backgroundScope)
        controller.select(s1.id)

        controller.beginTransform()
        controller.move(Emu(100L), Emu(100L))
        advanceUntilIdle()

        assertEquals(emptySet<OverlayReorder>(), controller.enabledReorders.value)
    }

    @Test
    fun `enabledReorders — crop 세션 중(CROPPING)에는 빈 집합`() = runTest(UnconfinedTestDispatcher()) {
        val i1 = imageElementAt(0, 0, 1000, 1000)
        val i2 = imageElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithMixedOverlays(listOf(i1, i2))
        val controller = newImageController(backgroundScope)
        controller.select(i1.id)

        controller.enterCropMode()
        advanceUntilIdle()

        assertEquals(emptySet<OverlayReorder>(), controller.enabledReorders.value)
    }

    // ========================================
    // T-S5-4 — reorder() → 단일 dispatch
    // ========================================

    @Test
    fun `reorder — 선택 element 를 ReorderOverlay 로 정확히 1회 dispatch`() = runTest(UnconfinedTestDispatcher()) {
        val s1 = shapeElementAt(0, 0, 1000, 1000)
        val i1 = imageElementAt(0, 0, 1000, 1000)
        val s2 = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithMixedOverlays(listOf(s1, i1, s2))
        val controller = newShapeController(backgroundScope)
        controller.select(s1.id)

        controller.reorder(OverlayReorder.FORWARD)

        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.ReorderOverlay(pageId, s1.id, OverlayReorder.FORWARD))
        }
        verify(exactly = 1) { editorViewModel.dispatch(any<EditorCommand>()) }
    }

    // ========================================
    // T-S5-5 — 무선택·조작-중 dispatch 0
    // ========================================

    @Test
    fun `reorder — 무선택은 dispatch 0`() = runTest(UnconfinedTestDispatcher()) {
        val controller = newShapeController(backgroundScope)

        controller.reorder(OverlayReorder.FORWARD)

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand>()) }
    }

    @Test
    fun `reorder — 조작 중(MOVING)은 dispatch 0`() = runTest(UnconfinedTestDispatcher()) {
        val s1 = shapeElementAt(0, 0, 1000, 1000)
        val i1 = imageElementAt(0, 0, 1000, 1000)
        val s2 = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithMixedOverlays(listOf(s1, i1, s2))
        val controller = newShapeController(backgroundScope)
        controller.select(s1.id)
        controller.beginTransform()
        controller.move(Emu(100L), Emu(100L))

        controller.reorder(OverlayReorder.FORWARD)

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand>()) }
    }

    // ========================================
    // T-S5-6 — document 재정합 후 선택 유지 + 활성 집합 갱신
    // ========================================

    @Test
    fun `document 재배열 emit 후 selectedId 유지·selectedElement 같은 인스턴스·enabledReorders 갱신`() = runTest(UnconfinedTestDispatcher()) {
        val s1 = shapeElementAt(0, 0, 1000, 1000)
        val i1 = imageElementAt(0, 0, 1000, 1000)
        val s2 = shapeElementAt(0, 0, 1000, 1000)
        documentFlow.value = documentWithMixedOverlays(listOf(s1, i1, s2))
        val controller = newShapeController(backgroundScope)
        controller.select(s1.id)
        advanceUntilIdle()
        assertEquals(setOf(OverlayReorder.TO_FRONT, OverlayReorder.FORWARD), controller.enabledReorders.value)

        // FORWARD 가 실제로 적용된 뒤의 문서(같은 element 인스턴스, 이웃과 자리만 교환)를 emit —
        // s1 은 이제 겹침 층 가운데 원소가 되어 4방향 전부가 활성화된다.
        documentFlow.value = documentWithMixedOverlays(listOf(i1, s1, s2))
        advanceUntilIdle()

        assertEquals(s1.id, controller.selectedId.value)
        assertSame(s1, controller.selectedElement.value)
        assertEquals(
            setOf(OverlayReorder.TO_FRONT, OverlayReorder.FORWARD, OverlayReorder.BACKWARD, OverlayReorder.TO_BACK),
            controller.enabledReorders.value
        )
    }

    // ========================================
    // fixtures
    // ========================================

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

    private fun strokeElementAt(left: Int, top: Int, right: Int, bottom: Int): StrokeElement {
        require(right > left)
        require(bottom > top)
        return testStroke(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = 1,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f,
            points = listOf(
                StrokePoint(x = Emu(left.toLong()), y = Emu(top.toLong()), pressure = 0.5f, timestamp = 0L),
                StrokePoint(x = Emu(right.toLong()), y = Emu(bottom.toLong()), pressure = 0.5f, timestamp = 1L)
            )
        )
    }

    private fun documentWithMixedOverlays(
        overlays: List<PageElement>,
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
