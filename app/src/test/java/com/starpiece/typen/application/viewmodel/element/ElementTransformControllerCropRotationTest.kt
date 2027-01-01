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
import com.starpiece.typen.document.CropRotationDrag
import com.starpiece.typen.document.ImageCropGeometry
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.Vec2
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [ElementTransformController] 자르기 모드의 crop rect 회전 · crop rect 이동 단위 테스트.
 *
 * # 검증 영역
 *
 * - **crop rect 회전**: 자르기 모드에서 [ElementTransformController.rotate] 는 crop rect 를 crop rect 중심 둘레로 돌리고
 *   (element 회전이 바뀐다) 이미지 내용(source rect)은 화면에 고정한다. crop rect 는 grab 크기 상한으로 맞춘다. mode 는
 *   CROPPING 그대로.
 * - **화면 고정**: source 네 꼭짓점의 화면 위치(element 변환 [ElementTransform.apply] — pivot = crop rect 중심)가 회전
 *   전후 같다 — element 가 이미 돌아 있어도, 구 문서의 비균일 scale 이어도, crop rect 가 최소 크기에 걸려 옮겨져도.
 * - **grab 기준 재계산 · grab 마다 상한**: 같은 끌기에서 원래 각도로 오면 grab 인스턴스, 끌기를 나누면 줄어든 크기가 다음
 *   끌기의 상한.
 * - **스냅 기준**: 이미지 축(이미지 가장자리 방향의 90° 배수)에만 붙는다 — 돌아 있는 이미지에서는 화면 축에 붙지 않는다.
 * - **놓는 순간**: 회전 핸들을 놓으면 돌린 crop rect 의 잉크 경계를 페이지 안으로 element 전체 평행 이동(dispatch 없음),
 *   crop 마크 release 는 하지 않는다.
 * - **세션 · Undo · 취소**: release 는 커밋하지 않고, 세션 커밋 1회(ReplaceOverlay 1), 원래 상태로 돌아오면 dispatch 0,
 *   옮겨진 뒤 원래 각도로 돌아오면 커밋(transform 비교), mid-drag 취소는 그 끌기만, 세션 취소는 진입 시점.
 * - **crop rect 이동**: [ElementTransformController.translateCrop] 이 crop rect 를 크기 그대로 source 안 · 페이지 안의 가장
 *   가까운 자리로 옮긴다.
 *
 * 리터럴 근거 — 4:3 fixture: crop 없는 이미지 bounds (1_000_000, 1_000_000)-(5_000_000, 4_000_000), 중심 c = (3_000_000,
 * 2_500_000). crop rect 를 90° 돌리면 element 회전 90, 이미지는 화면에 고정이라 element 로컬 source 는 c 둘레로 −90°
 * (`(x, y) ↦ (y, −x)`): origin (1_000_000, 1_000_000) − c = (−2_000_000, −1_500_000) → (−1_500_000, 2_000_000) →
 * origin (1_500_000, 4_500_000), xAxis (4_000_000, 0) → (0, −4_000_000), yAxis (0, 3_000_000) → (3_000_000, 0). 로컬 source
 * 는 가로 3_000_000 · 세로 4_000_000 이라 4:3 crop rect 가 드는 배율 0.75 → 변마다 안쪽 여백 500_000 · 375_000 →
 * (1_500_000, 1_375_000)-(4_500_000, 3_625_000). crop rect 꼭짓점의 source 분율: TL (1_500_000, 1_375_000) − origin =
 * (0, −3_125_000) = s · (0, −4_000_000) + t · (3_000_000, 0) → (s, t) = (0.78125, 0), TR (4_500_000, 1_375_000) → (0.78125, 1),
 * BL (1_500_000, 3_625_000) → (0.21875, 0) → ImageCrop(left 0.78125, top 0, right 0.78125, bottom 0, topRightDy 1,
 * bottomLeftDx −0.5625). 페이지는 A4 (7_560_000 × 10_692_000).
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
            scope = scope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

    private val quarterTurned = RectEMU(Emu(1_500_000L), Emu(1_375_000L), Emu(4_500_000L), Emu(3_625_000L))
    private val quarterTurnedCrop = ImageCrop(0.78125f, 0f, 0.78125f, 0f, topRightDy = 1f, bottomLeftDx = -0.5625f)

    // ========================================
    // crop rect 회전
    // ========================================

    @Test
    fun `자르기 모드 회전은 mode CROPPING 을 유지하고 crop rect 를 돌린다`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()

        val result = controller.rotate(90.0, snap = false)

        assertEquals(90f, result)
        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        val e = controller.selectedElement.value!!
        assertEquals(90f, e.transform.rotation)
        assertEquals(quarterTurned, e.bounds)
        assertEquals(quarterTurnedCrop, e.style.crop)
    }

    @Test
    fun `crop rect 를 돌려도 이미지는 화면에 고정된다`() = runTest {
        val image = fourByThree()
        val controller = croppingController(image)
        controller.beginTransform()

        controller.rotate(37.0, snap = false)

        assertSourceFixedOnScreen(image, controller.selectedElement.value!!)
    }

    @Test
    fun `이미 돌아 있는 이미지에서도 이미지는 화면에 고정되고 crop rect 중심은 그대로다`() = runTest {
        val image = fourByThree(rotation = 30f)
        val controller = croppingController(image)
        controller.beginTransform()

        controller.rotate(40.0, snap = false)

        val e = controller.selectedElement.value!!
        assertEquals(70f, e.transform.rotation)
        assertEquals(Emu(3_000_000L), (e.bounds.left + e.bounds.right) / 2)
        assertEquals(Emu(2_500_000L), (e.bounds.top + e.bounds.bottom) / 2)
        assertEquals(image.transform.offsetX, e.transform.offsetX)
        assertEquals(image.transform.offsetY, e.transform.offsetY)
        assertSourceFixedOnScreen(image, e)
    }

    @Test
    fun `비균일 scale 구 문서에서도 이미지는 화면에 고정된다`() = runTest {
        val image = fourByThree(rotation = 20f, scaleX = 1.5f, scaleY = 0.8f)
        val controller = croppingController(image)
        controller.beginTransform()

        controller.rotate(25.0, snap = false)

        assertSourceFixedOnScreen(image, controller.selectedElement.value!!)
    }

    @Test
    fun `crop rect 가 최소 크기에 걸려 옮겨져도 이미지는 화면에 고정된다`() = runTest {
        // source 왼쪽 끝에 붙은 가는 crop rect(폭 = 최소 분율 0.05) — 크게 돌리면 줄어든 크기가 최소 크기에 걸려 crop rect 가
        // source 안 가장 가까운 자리로 옮겨진다(중심이 움직인다).
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(1_200_000L), Emu(4_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-strip.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(crop = ImageCrop(0f, 0f, 0.05f, 1f))
        )
        val controller = croppingController(image)
        controller.beginTransform()

        controller.rotate(60.0, snap = false)

        val e = controller.selectedElement.value!!
        // 전제 — 최소 크기 갈래를 탔다(crop rect 중심이 움직였다).
        assertNotEquals(image.bounds.centerY, e.bounds.centerY)
        // 허용차 6 EMU — crop rect 가 source 폭의 5% 라 crop 분율 Float 의 ulp(≈ 6e-8)가 source 먼 꼭짓점에서
        // 6e-8 / 0.05 × 4_000_000 ≈ 5 EMU 까지 커진다(분율 → source 배치 역산의 증폭). 회전 보정 순서가 틀리면(옛 회전으로
        // offset 을 보정) 어긋남이 crop rect 중심 이동량 × 회전 차 규모(수십만 EMU)라 이 허용차로 가려지지 않는다.
        assertSourceFixedOnScreen(image, e, toleranceEmu = 6.0)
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

        // crop rect 는 원래 방향(회전 0)으로 돌아왔지만 grab 크기(3_000_000 × 2_250_000)를 넘지 않는다 — source 는 원래 배치
        // (1_000_000, 1_000_000)-(5_000_000, 4_000_000) 그대로라 분율은 (0.125, 0.125)-(0.875, 0.875).
        val e = controller.selectedElement.value!!
        assertEquals(0f, e.transform.rotation)
        assertEquals(quarterTurned, e.bounds)
        assertEquals(ImageCrop(0.125f, 0.125f, 0.875f, 0.875f, 0f, 0f), e.style.crop)
    }

    @Test
    fun `스냅 켬이면 0도 근처 3도는 붙어 grab 인스턴스, 끔이면 돈다`() = runTest {
        val image = fourByThree()
        val snapping = croppingController(image)
        snapping.beginTransform()
        assertEquals(0f, snapping.rotate(3.0, snap = true))
        assertSame(image, snapping.selectedElement.value)

        val free = croppingController(image)
        free.beginTransform()
        assertEquals(3f, free.rotate(3.0, snap = false))
        assertNotSame(image, free.selectedElement.value)
        assertEquals(3f, free.selectedElement.value!!.transform.rotation)
    }

    @Test
    fun `스냅은 이미지 축에만 붙는다 — element 30도 이미지는 30도에 붙고 화면 축 0도에는 붙지 않는다`() = runTest {
        val image = fourByThree(rotation = 30f)

        // 이미지 축 — 30 + 2 = 32 는 이미지 축 30 에서 2° → 붙어 grab 인스턴스.
        val nearImageAxis = croppingController(image)
        nearImageAxis.beginTransform()
        assertEquals(30f, nearImageAxis.rotate(2.0, snap = true))
        assertSame(image, nearImageAxis.selectedElement.value)

        // 화면 축 — 30 − 27 = 3 은 화면 축 0 에서 3° 지만 이미지 축(30 · 120 · …)에서는 27° → 붙지 않는다.
        val nearScreenAxis = croppingController(image)
        nearScreenAxis.beginTransform()
        assertEquals(3f, nearScreenAxis.rotate(-27.0, snap = true))
    }

    @Test
    fun `돌렸다가 이미지 축에 되붙이면 crop 이 정확히 축 정렬이고, 다시 잡아 같은 축에 붙이면 grab 인스턴스`() = runTest {
        // 첫 끌기: element 30° 이미지의 crop rect 를 40° 더 돌린다(회전 70, 로컬 source −40°). 둘째 끌기는 Float 로 저장된
        // crop 에서 source 각도를 다시 셈하므로 이미지 축(≈ 30)에 잡음이 남는다 — 붙은 결과는 접혀 정확히 축 정렬이어야 한다.
        val controller = croppingController(fourByThree(rotation = 30f))
        controller.beginTransform()
        controller.rotate(40.0, snap = false)
        controller.finishTransform()

        controller.beginTransform()
        val result = controller.rotate(-38.0, snap = true)
        controller.finishTransform()

        assertEquals(30.0, result!!.toDouble(), 1e-4)
        val aligned = controller.selectedElement.value!!
        assertEquals(0f, aligned.style.crop!!.topRightDy)
        assertEquals(0f, aligned.style.crop!!.bottomLeftDx)

        controller.beginTransform()
        controller.rotate(1.0, snap = true)

        assertSame(aligned, controller.selectedElement.value)
    }

    @Test
    fun `이미지 축 + 90도에 되붙이면 crop 이 90도 축 정렬 — left 와 right, top 과 bottom 이 같다`() = runTest {
        val controller = croppingController(fourByThree(rotation = 30f))
        controller.beginTransform()
        controller.rotate(40.0, snap = false)
        controller.finishTransform()

        controller.beginTransform()
        val result = controller.rotate(48.0, snap = true)

        assertEquals(120.0, result!!.toDouble(), 1e-4)
        val crop = controller.selectedElement.value!!.style.crop!!
        assertEquals(crop.left, crop.right)
        assertEquals(crop.top, crop.bottom)
    }

    @Test
    fun `스냅 끔이면 접지 않는다 — 이미지 축 근처 자유 회전의 crop 은 기운 그대로`() = runTest {
        // 이미지 축(30)에서 0.5° 떨어진 자유 회전 — 접기 비율(약 0.0006°)보다 훨씬 크다.
        val controller = croppingController(fourByThree(rotation = 30f))
        controller.beginTransform()

        controller.rotate(0.5, snap = false)

        val crop = controller.selectedElement.value!!.style.crop!!
        assertNotEquals(0f, crop.topRightDy)
        assertNotEquals(0f, crop.bottomLeftDx)
    }

    @Test
    fun `비균일 scale 구 문서에서도 스냅은 이미지 위 변의 화면 각도에 붙는다`() = runTest {
        // scaleX 1.5 · scaleY 0.8, 회전 20 — 이미지 위 변의 화면 각도는 20 이다. 첫 끌기로 crop rect 를 25° 돌리면(회전 45)
        // 로컬 source 는 S⁻¹ · R(−25°) · S 로 전단되어 로컬 x축 각도가 atan2(−(1.5 / 0.8) · sin 25°, cos 25°) ≈ −41.16° 가
        // 되지만, 이미지는 화면에 고정이라 위 변의 화면 각도는 여전히 20 이다. 다시 잡아 −24° 끌면(raw 21) 이미지 축 20 에서
        // 1° 라 20 에 붙고, source 가 진입 배치로 돌아와 crop 이 축 정렬이다. 로컬 각도를 화면 각도처럼 회전에 더하면 목표가
        // 45 − 41.16 ≈ 3.84(+90k)라 21 은 붙지 않는다.
        val controller = croppingController(fourByThree(rotation = 20f, scaleX = 1.5f, scaleY = 0.8f))
        controller.beginTransform()
        controller.rotate(25.0, snap = false)
        controller.finishTransform()

        controller.beginTransform()
        val result = controller.rotate(-24.0, snap = true)

        assertEquals(20.0, result!!.toDouble(), 1e-4)
        val crop = controller.selectedElement.value!!.style.crop!!
        assertEquals(0f, crop.topRightDy)
        assertEquals(0f, crop.bottomLeftDx)
    }

    /**
     * 스냅으로 90° 에 붙인 crop 은 이미지 축에 나란하고(left == right · top == bottom), 그 뒤 crop 마크 · crop rect 이동을
     * 거쳐도 나란함이 정확히 유지된다 — 자르기 모드 밖 핸들 집합(변 중점 포함 여부)이 이 술어로 정해진다.
     */
    @Test
    fun `스냅 90도 뒤 crop 마크 · crop rect 이동을 거쳐도 crop 은 이미지 축에 나란하다`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()
        assertEquals(90f, controller.rotate(88.0, snap = true))
        controller.finishTransform()
        assertTrue("전제 — 90° 에 붙은 crop 은 나란함", ImageCrop.isAlignedToImageAxes(controller.selectedElement.value!!.style.crop))

        controller.beginTransform()
        controller.crop(HandlePosition.CROP_TOP_LEFT, PointEMU(Emu(1_500_000L), Emu(1_375_000L)), PointEMU(Emu(1_700_000L), Emu(1_500_000L)))
        controller.finishTransform()
        controller.beginTransform()
        controller.translateCrop(PointEMU(Emu(3_000_000L), Emu(2_500_000L)), PointEMU(Emu(3_100_000L), Emu(2_450_000L)))
        controller.finishTransform()

        val crop = controller.selectedElement.value!!.style.crop
        assertNotEquals("전제 — crop 이 실제로 바뀌었다", quarterTurnedCrop, crop)
        assertTrue("crop 마크 · 이동 뒤에도 나란함 — $crop", ImageCrop.isAlignedToImageAxes(crop))
    }

    // ========================================
    // 놓는 순간 — 페이지 안
    // ========================================

    @Test
    fun `회전 핸들을 놓으면 돌린 crop rect 가 페이지 밖이면 element 전체를 페이지 안으로 옮긴다 — dispatch 없음`() = runTest {
        // 페이지 오른 변(7_560_000)에 붙은 1_000_000 정사각 crop rect(source 2_000_000 정사각 안 — 45° 에도 줄지 않는다)를
        // 45° 돌리면 잉크 경계 반폭이 707_107 이 되어 오른 변을 약 207_107 넘는다.
        val image = croppedImage(RectEMU(Emu(6_560_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(2_000_000L)))
        val controller = croppingController(image)
        controller.beginTransform()
        controller.rotate(45.0, snap = false)
        assertTrue("전제 — 놓기 전 잉크 경계가 페이지 밖", controller.selectedElement.value!!.inkBoundsEmu().right > Emu(7_560_000L))

        controller.finishTransform()

        val e = controller.selectedElement.value!!
        assertTrue("놓은 뒤 잉크 경계가 페이지 안 — right=${e.inkBoundsEmu().right}", e.inkBoundsEmu().right <= Emu(7_560_000L))
        assertTrue("element 전체가 왼쪽으로 옮겨졌다 — offsetX=${e.transform.offsetX}", e.transform.offsetX < Emu(0L))
        assertEquals(45f, e.transform.rotation)
        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `crop 마크 release 는 페이지 밖이어도 옮기지 않는다`() = runTest {
        // grab 시점에 이미 페이지 오른 변 밖(7_060_000 ~ 8_060_000)인 crop 이미지 — crop 마크를 놓아도 평행 이동은 세션 커밋 몫.
        val image = croppedImage(RectEMU(Emu(7_060_000L), Emu(1_000_000L), Emu(8_060_000L), Emu(2_000_000L)))
        val controller = croppingController(image)
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_TOP_LEFT, PointEMU(Emu(7_060_000L), Emu(1_000_000L)), PointEMU(Emu(7_160_000L), Emu(1_100_000L)))

        controller.finishTransform()

        assertEquals(0L, controller.selectedElement.value!!.transform.offsetX.value)
    }

    @Test
    fun `옮겨진 뒤 원래 각도로 돌아와 커밋하면 위치가 바뀌었으므로 커밋한다`() = runTest {
        // 세로 crop rect 1_000_000 × 2_000_000 이 페이지 오른 변(7_560_000)에 붙어 있다. crop (0.375, 0.25)-(0.625, 0.75) 라
        // source 는 crop rect 중심 (7_060_000, 2_000_000) 에 놓인 4_000_000 정사각 — 90° 돌려도 crop rect 가 들어 줄지 않는다.
        // 90° 면 화면에서 2_000_000 × 1_000_000 으로 누워 오른 변을 500_000 넘고, 놓는 순간 element 전체가 왼쪽으로 옮겨진다.
        // −90° 로 되돌리면 90° 배수라 sin · cos 가 정확값이어서 bounds · crop · 회전이 진입 값과 정확히 같고 offset 만 다르다 —
        // 변경 판정에서 transform 비교를 빼면 dispatch 0 이 되는 자리다.
        val image = croppedImage(
            RectEMU(Emu(6_560_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(3_000_000L)),
            ImageCrop(0.375f, 0.25f, 0.625f, 0.75f)
        )
        val controller = croppingController(image)
        controller.beginTransform()
        controller.rotate(90.0, snap = false)
        controller.finishTransform()
        controller.beginTransform()
        controller.rotate(-90.0, snap = false)
        controller.finishTransform()
        val e = controller.selectedElement.value!!
        // 전제 — 회전 · bounds · crop 은 진입 값과 정확히 같고 offset 만 다르다.
        assertEquals(0f, e.transform.rotation)
        assertEquals(image.bounds, e.bounds)
        assertEquals(image.style.crop, e.style.crop)
        assertEquals(-500_000L, e.transform.offsetX.value)
        assertEquals(0L, e.transform.offsetY.value)

        controller.commitCrop()

        verify(exactly = 1) { editorViewModel.dispatch(any()) }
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
        assertEquals(90f, replaced.transform.rotation)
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
    fun `세션 취소는 회전과 놓는 순간 평행 이동까지 진입 시점으로 원복한다`() = runTest {
        val image = croppedImage(RectEMU(Emu(6_560_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(2_000_000L)))
        val controller = croppingController(image)
        controller.beginTransform()
        controller.rotate(45.0, snap = false)
        controller.finishTransform()

        controller.cancelCrop()

        assertSame(image, controller.selectedElement.value)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `회전 끌기 동안 핸들 표시 입력은 grab 반높이`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()

        controller.rotate(90.0, snap = false)

        assertEquals(CropRotationDrag(grabHalfHeightEmu = Emu(1_500_000L)), controller.cropRotationDrag.value)
    }

    // ========================================
    // crop rect 이동
    // ========================================

    @Test
    fun `crop rect 이동은 source 끝에서 x 만 멈추고 y 는 따라간다`() = runTest {
        // bounds (1_000_000, 1_000_000)-(3_000_000, 2_000_000), crop (0.25, 0.25, 0.75, 0.75) → source (0, 500_000)-(4_000_000,
        // 2_500_000). 목표 (+5_000_000, +200_000) → 오른 끝 4_000_000 까지 +1_000_000, y +200_000.
        val controller = croppingController(croppedImage(RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(3_000_000L), Emu(2_000_000L))))
        controller.beginTransform()

        controller.translateCrop(PointEMU(Emu(2_000_000L), Emu(1_500_000L)), PointEMU(Emu(7_000_000L), Emu(1_700_000L)))

        val e = controller.selectedElement.value!!
        assertEquals(RectEMU(Emu(2_000_000L), Emu(1_200_000L), Emu(4_000_000L), Emu(2_200_000L)), e.bounds)
        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        // source 는 화면에 고정 — crop rect 가 옮긴 만큼 분율이 옮겨진다: TL ((2_000_000 − 0) / 4_000_000, (1_200_000 − 500_000) / 2_000_000).
        assertEquals(ImageCrop(0.5f, 0.35f, 1f, 0.85f, 0f, 0f), e.style.crop)
    }

    @Test
    fun `crop rect 이동은 페이지 오른 변에서도 멈춘다`() = runTest {
        // bounds (6_560_000, 1_000_000)-(7_560_000, 2_000_000) — 오른 변이 페이지(7_560_000)에 붙음. crop (0.25, 0.25, 0.75, 0.75)
        // → source x 6_060_000 ~ 8_060_000(페이지 밖까지). 목표 (+500_000, +300_000) → source 는 x 를 +500_000 까지 허용하지만
        // 페이지가 0 으로 막는다 → (0, +300_000).
        val controller = croppingController(croppedImage(RectEMU(Emu(6_560_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(2_000_000L))))
        controller.beginTransform()

        controller.translateCrop(PointEMU(Emu(7_000_000L), Emu(1_500_000L)), PointEMU(Emu(7_500_000L), Emu(1_800_000L)))

        assertEquals(RectEMU(Emu(6_560_000L), Emu(1_300_000L), Emu(7_560_000L), Emu(2_300_000L)), controller.selectedElement.value!!.bounds)
    }

    @Test
    fun `crop rect 이동 · 회전 · release 를 섞은 세션도 커밋은 1회`() = runTest {
        val controller = croppingController(fourByThree())
        controller.beginTransform()
        controller.rotate(90.0, snap = false)
        controller.finishTransform()
        controller.beginTransform()
        controller.translateCrop(PointEMU(Emu(3_000_000L), Emu(2_500_000L)), PointEMU(Emu(3_000_000L), Emu(2_600_000L)))
        controller.finishTransform()

        controller.commitCrop()

        verify(exactly = 1) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `자르기 모드가 아니면 translateCrop 은 아무것도 하지 않는다`() = runTest {
        val image = croppedImage(RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(3_000_000L), Emu(2_000_000L)))
        documentFlow.value = documentWith(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()

        controller.translateCrop(PointEMU(Emu(2_000_000L), Emu(1_500_000L)), PointEMU(Emu(2_500_000L), Emu(1_500_000L)))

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

    private fun fourByThree(rotation: Float = 0f, scaleX: Float = 1f, scaleY: Float = 1f): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(5_000_000L), Emu(4_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-four-by-three.png"),
            mimeType = "image/png",
            transform = ElementTransform(rotation = rotation, scaleX = scaleX, scaleY = scaleY),
            style = ImageStyle.DEFAULT
        )

    private fun croppedImage(bounds: RectEMU, crop: ImageCrop = ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-cropped.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(crop = crop)
        )

    /**
     * [before] 와 [after] 에서 source 네 꼭짓점의 화면 위치가 같은가(기본 ±2 EMU — crop rect · offset 의 EMU 반올림과 crop
     * 분율의 Float 저장 몫). 화면 위치는 `c + o + M · (p − c)`(c = crop rect 정확 중심, M = [ElementTransform.linear])를 Double 로
     * 셈한다 — [ElementTransform.apply] 는 단계마다 Long 으로 자르고 pivot 도 정수 중심이라 그 잘림이 판정을 흐린다.
     */
    private fun assertSourceFixedOnScreen(before: ImageElement, after: ImageElement, toleranceEmu: Double = 2.0) {
        val beforeCorners = screenCorners(before)
        val afterCorners = screenCorners(after)
        for (i in beforeCorners.indices) {
            assertEquals("꼭짓점 $i x", beforeCorners[i].x, afterCorners[i].x, toleranceEmu)
            assertEquals("꼭짓점 $i y", beforeCorners[i].y, afterCorners[i].y, toleranceEmu)
        }
    }

    private fun screenCorners(e: ImageElement): List<Vec2> {
        val center = Vec2((e.bounds.left + e.bounds.right).value / 2.0, (e.bounds.top + e.bounds.bottom).value / 2.0)
        val offset = Vec2(e.transform.offsetX.value.toDouble(), e.transform.offsetY.value.toDouble())
        val source = DefaultImageCropGeometry().sourcePlacement(e.bounds, e.style.crop)
        return listOf(source.map(0.0, 0.0), source.map(1.0, 0.0), source.map(1.0, 1.0), source.map(0.0, 1.0)).map { local ->
            center + offset + e.transform.linear(local - center)
        }
    }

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
