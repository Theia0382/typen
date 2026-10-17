package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.testImage
import com.starpiece.docunote.testMedia
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

/**
 * [ElementTransformController] 자르기 모드의 source 회전 · crop rect 이동 단위 테스트.
 *
 * # 검증 영역
 *
 * - **source 회전**: 자르기 모드에서 [ElementTransformController.rotate] 는 element 를 돌리지 않고 source rect 를 crop rect
 *   아래에서 돌리며, crop rect 를 grab 크기 상한으로 맞춘다. mode 는 CROPPING 그대로.
 * - **grab 기준 재계산 · grab 마다 상한**: 같은 끌기에서 원래 각도로 오면 grab 인스턴스, 끌기를 나누면 줄어든 크기가 다음
 *   끌기의 상한.
 * - **스냅 기준**: source 의 화면상 각도(element 회전 + source 각도).
 * - **세션 · Undo · 취소**: release 는 커밋하지 않고, 세션 커밋 1회(ReplaceOverlay 1), 원래 상태로 돌아오면 dispatch 0,
 *   mid-drag 취소는 그 끌기만, 세션 취소는 진입 시점.
 * - **crop rect 이동**: [ElementTransformController.translateCrop] 이 crop rect 를 크기 그대로 source 안 · 페이지 안의 가장
 *   가까운 자리로 옮긴다.
 *
 * 리터럴 근거 — 4:3 fixture: crop 없는 이미지 bounds (1_000_000, 1_000_000)-(5_000_000, 4_000_000), 중심 (3_000_000,
 * 2_500_000). 90° 돌리면 3:4 로 선 source(가로 3_000_000) 안에 4:3 crop rect 가 드는 배율 0.75 → 변마다 안쪽 여백
 * 4_000_000 × 0.25 / 2 = 500_000 · 3_000_000 × 0.25 / 2 = 375_000 → (1_500_000, 1_375_000)-(4_500_000, 3_625_000). 돈
 * source 배치는 origin (4_500_000, 500_000) · xAxis (0, 4_000_000) · yAxis (−3_000_000, 0) 이라 crop rect 꼭짓점의 source
 * 분율은 TL (0.21875, 1) · TR (0.21875, 0) · BL (0.78125, 1) → ImageCrop(0.21875, 1, 0.21875, 1, topRightDy −1,
 * bottomLeftDx 0.5625). 페이지는 A4 (7_560_000 × 10_692_000).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementTransformControllerCropRotationTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWith(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ImageElementRebuilder(),
            elementType = ImageElement::class,
            scope = scope
        )

    private val quarterTurned = RectEMU(1_500_000L, 1_375_000L, 4_500_000L, 3_625_000L)
    private val quarterTurnedCrop = ImageCrop(0.21875f, 1f, 0.21875f, 1f, topRightDy = -1f, bottomLeftDx = 0.5625f)

    // ========================================
    // source 회전
    // ========================================

    @Test
    fun `자르기 모드 회전은 mode CROPPING 을 유지하고 element 회전을 바꾸지 않는다`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()

        controller.rotate(90.0, snap = false)

        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        val e = controller.selectedElement.value!!
        assertEquals(0f, e.transform.rotation)
        assertEquals(quarterTurned, e.bounds)
        assertEquals(quarterTurnedCrop, e.style.crop)
    }

    @Test
    fun `같은 끌기에서 원래 각도로 돌아오면 grab 인스턴스 그대로`() = runTest {
        val image = fourByThree()
        val controller = croppingController(image)
        controller.beginTransform()

        controller.rotate(90.0, snap = false)
        controller.rotate(0.0, snap = false)

        assertSame(image, controller.selectedElement.value)
    }

    @Test
    fun `끌기를 나누면 줄어든 크기가 다음 끌기의 상한이다`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()
        controller.rotate(90.0, snap = false)
        controller.finishTransform()

        controller.beginTransform()
        controller.rotate(-90.0, snap = false)

        // source 는 원래 축으로 돌아왔지만 crop rect 는 grab 크기(3_000_000 × 2_250_000)를 넘지 않는다.
        val e = controller.selectedElement.value!!
        assertEquals(quarterTurned, e.bounds)
        assertEquals(ImageCrop(0.125f, 0.125f, 0.875f, 0.875f, 0f, 0f), e.style.crop)
    }

    @Test
    fun `스냅 켬이면 0도 근처 3도는 붙어 grab 인스턴스, 끔이면 돈다`() = runTest {
        val image = fourByThree()
        val snapping = croppingController(image)
        snapping.beginTransform()
        snapping.rotate(3.0, snap = true)
        assertSame(image, snapping.selectedElement.value)
        assertEquals(CropRotationDrag(grabHalfHeightEmu = 1_500_000L, deltaDegrees = 0.0), snapping.cropRotationDrag.value)

        val free = croppingController(image)
        free.beginTransform()
        free.rotate(3.0, snap = false)
        assertNotSame(image, free.selectedElement.value)
        assertEquals(3.0, free.cropRotationDrag.value!!.deltaDegrees, 1e-12)
    }

    @Test
    fun `스냅은 source 의 화면상 각도 기준 — element 30도 이미지는 source 가 화면에서 수평일 때 붙는다`() = runTest {
        val controller = croppingController(fourByThree(rotation = 30f))
        controller.beginTransform()

        // 화면상 각도 30 + (−27) = 3 → 0 에 붙음 → 적용 −30°.
        controller.rotate(-27.0, snap = true)

        val e = controller.selectedElement.value!!
        val source = ImageCropGeometry.sourcePlacement(e.bounds, e.style.crop)
        assertEquals(-30.0, ImageCropGeometry.sourceAngleDegrees(source), 1e-3)
        assertEquals(-30.0, controller.cropRotationDrag.value!!.deltaDegrees, 1e-9)
    }

    @Test
    fun `저장된 crop 을 다시 잡아 스냅이 같은 화면상 각도에 붙이면 grab 인스턴스 그대로`() = runTest {
        // 첫 끌기: element 30° 이미지의 source 를 화면상 0° 에 붙인다(적용 −30°). 둘째 끌기는 Float 로 저장된 crop 에서
        // source 각도를 다시 셈하므로 −30° 에 부동소수 잡음이 남는다 — 스냅이 다시 0° 에 붙이면 적용 각도는 잡음뿐이라
        // 회전 · 축소가 생기지 않아야 한다.
        val controller = croppingController(fourByThree(rotation = 30f))
        controller.beginTransform()
        controller.rotate(-27.0, snap = true)
        controller.finishTransform()
        val afterFirst = controller.selectedElement.value!!

        controller.beginTransform()
        controller.rotate(2.0, snap = true)

        assertSame(afterFirst, controller.selectedElement.value)
        assertEquals(0.0, controller.cropRotationDrag.value!!.deltaDegrees, 0.0)
    }

    @Test
    fun `source 회전은 crop rect 중심과 element 변환을 그대로 둔다 — element 가 돌아 있어도`() = runTest {
        // crop rect 중심 (3_000_000, 2_500_000) 둘레로 source 만 돈다 — 중심 기준으로 줄어 offset 보정이 없고, element 회전 ·
        // offset 은 grab 그대로라 crop rect 의 화면 자리(중심)가 튀지 않는다.
        val image = fourByThree(rotation = 30f)
        val controller = croppingController(image)
        controller.beginTransform()

        controller.rotate(40.0, snap = false)

        val e = controller.selectedElement.value!!
        assertEquals(3_000_000L, (e.bounds.left + e.bounds.right) / 2)
        assertEquals(2_500_000L, (e.bounds.top + e.bounds.bottom) / 2)
        assertEquals(image.transform, e.transform)
        val source = ImageCropGeometry.sourcePlacement(e.bounds, e.style.crop)
        assertEquals(40.0, ImageCropGeometry.sourceAngleDegrees(source), 1e-3)
    }

    // ========================================
    // 세션 · Undo · 취소
    // ========================================

    @Test
    fun `회전 release 는 커밋하지 않고 세션 커밋이 ReplaceOverlay 1회`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()
        controller.rotate(90.0, snap = false)
        controller.finishTransform()

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertNull(controller.cropRotationDrag.value)

        val command = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(command)) } returns Unit
        controller.commitCrop()

        verify(exactly = 1) { editorViewModel.dispatch(any()) }
        val replaced = command.captured.element as ImageElement
        assertEquals(quarterTurned, replaced.bounds)
        assertEquals(quarterTurnedCrop, replaced.style.crop)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `돌렸다가 원래 각도 · 크기로 돌아와 커밋하면 dispatch 0`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()
        controller.rotate(90.0, snap = false)
        controller.rotate(0.0, snap = false)
        controller.finishTransform()

        controller.commitCrop()

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `회전 끌기 도중 취소는 그 끌기만 원복하고 세션을 유지한다`() = runTest {
        val image = fourByThree()
        val controller = croppingController(image)
        controller.beginTransform()
        controller.rotate(90.0, snap = false)

        controller.cancelTransform()

        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        assertSame(image, controller.selectedElement.value)
        assertNull(controller.cropRotationDrag.value)
    }

    @Test
    fun `세션 취소는 회전까지 진입 시점으로 원복한다`() = runTest {
        val image = fourByThree()
        val controller = croppingController(image)
        controller.beginTransform()
        controller.rotate(90.0, snap = false)
        controller.finishTransform()

        controller.cancelCrop()

        assertSame(image, controller.selectedElement.value)
        assertNull(controller.selectedElement.value!!.style.crop)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `회전 끌기 동안 핸들 표시 입력은 grab 반높이와 적용 각도`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()

        controller.rotate(90.0, snap = false)

        assertEquals(CropRotationDrag(grabHalfHeightEmu = 1_500_000L, deltaDegrees = 90.0), controller.cropRotationDrag.value)
    }

    // ========================================
    // crop rect 이동
    // ========================================

    @Test
    fun `crop rect 이동은 source 끝에서 x 만 멈추고 y 는 따라간다`() = runTest {
        // bounds (1_000_000, 1_000_000)-(3_000_000, 2_000_000), crop (0.25, 0.25, 0.75, 0.75) → source (0, 500_000)-(4_000_000,
        // 2_500_000). 목표 (+5_000_000, +200_000) → 오른 끝 4_000_000 까지 +1_000_000, y +200_000.
        val controller = croppingController(croppedImage(RectEMU(1_000_000L, 1_000_000L, 3_000_000L, 2_000_000L)))
        controller.beginTransform()

        controller.translateCrop(PointEMU(2_000_000L, 1_500_000L), PointEMU(7_000_000L, 1_700_000L))

        val e = controller.selectedElement.value!!
        assertEquals(RectEMU(2_000_000L, 1_200_000L, 4_000_000L, 2_200_000L), e.bounds)
        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        // source 는 화면에 고정 — crop rect 가 옮긴 만큼 분율이 옮겨진다: TL ((2_000_000 − 0) / 4_000_000, (1_200_000 − 500_000) / 2_000_000).
        assertEquals(ImageCrop(0.5f, 0.35f, 1f, 0.85f, 0f, 0f), e.style.crop)
    }

    @Test
    fun `crop rect 이동은 페이지 오른 변에서도 멈춘다`() = runTest {
        // bounds (6_560_000, 1_000_000)-(7_560_000, 2_000_000) — 오른 변이 페이지(7_560_000)에 붙음. crop (0.25, 0.25, 0.75, 0.75)
        // → source x 6_060_000 ~ 8_060_000(페이지 밖까지). 목표 (+500_000, +300_000) → source 는 x 를 +500_000 까지 허용하지만
        // 페이지가 0 으로 막는다 → (0, +300_000).
        val controller = croppingController(croppedImage(RectEMU(6_560_000L, 1_000_000L, 7_560_000L, 2_000_000L)))
        controller.beginTransform()

        controller.translateCrop(PointEMU(7_000_000L, 1_500_000L), PointEMU(7_500_000L, 1_800_000L))

        assertEquals(RectEMU(6_560_000L, 1_300_000L, 7_560_000L, 2_300_000L), controller.selectedElement.value!!.bounds)
    }

    @Test
    fun `crop rect 이동 · 회전 · release 를 섞은 세션도 커밋은 1회`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()
        controller.rotate(90.0, snap = false)
        controller.finishTransform()
        controller.beginTransform()
        controller.translateCrop(PointEMU(3_000_000L, 2_500_000L), PointEMU(3_000_000L, 2_600_000L))
        controller.finishTransform()

        controller.commitCrop()

        verify(exactly = 1) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `자르기 모드가 아니면 translateCrop 은 아무것도 하지 않는다`() = runTest {
        val image = croppedImage(RectEMU(1_000_000L, 1_000_000L, 3_000_000L, 2_000_000L))
        documentFlow.value = documentWith(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()

        controller.translateCrop(PointEMU(2_000_000L, 1_500_000L), PointEMU(2_500_000L, 1_500_000L))

        assertSame(image, controller.selectedElement.value)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    // ========================================
    // Fixture helpers
    // ========================================

    private fun kotlinx.coroutines.test.TestScope.croppingController(image: ImageElement): ElementTransformController<ImageElement> {
        documentFlow.value = documentWith(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        return controller
    }

    private fun fourByThree(rotation: Float = 0f): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(1_000_000L, 1_000_000L, 5_000_000L, 4_000_000L),
            zOrder = 0,
            media = testMedia("media/img-four-by-three.png"),
            mimeType = "image/png",
            transform = ElementTransform(rotation = rotation),
            style = ImageStyle.DEFAULT
        )

    private fun croppedImage(bounds: RectEMU): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-cropped.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(crop = ImageCrop(0.25f, 0.25f, 0.75f, 0.75f))
        )

    private fun documentWith(overlays: List<ImageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }
}
