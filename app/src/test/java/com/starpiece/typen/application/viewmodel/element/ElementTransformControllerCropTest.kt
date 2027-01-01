package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.LineStyle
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [ElementTransformController] crop 편집 API 단위 테스트 ([ImageElement] 인스턴스로 검증 —
 * crop 은 이미지 전용 기능이라 referenceKey / mimeType 등 이미지 고유 필드 보존을 함께 검증).
 *
 * # 검증 영역
 *
 * - **enterCropMode / commitCrop / cancelCrop / cancelTransform(CROPPING)**: mode 전이 + dispatch.
 * - **single-commit-on-exit (AC3)**: 세션 내 여러 핸들 drag+release 반복 → 총 ReplaceOverlay 1.
 * - **finishTransform CROPPING defer**: crop 핸들 release → dispatch 0 단독 (mode CROPPING 유지).
 * - **dirty-guard (R1)**: 무변경 세션(핸들 미조정) 및 값-동등 다른 인스턴스 세션(crop→전체 frame
 *   fold) 모두 dispatch 0. 후자는 base 와 값 동등하나 참조 상이한 ephemeral 로 필드 비교를 판별
 *   (plain-class element 전체 `==` 오사용 시 spurious dispatch 회귀 포착).
 * - **cancelCrop 오호출 방어**: 비-CROPPING / IDLE stray 호출 → no-op (mode 전복 없음).
 * - **owner-null no-op**: commitCrop 시 owner 미식별 → dispatch 0.
 * - **필드 보존 (R1)**: crop 결과가 id / zOrder / referenceKey / mimeType / transform 보존.
 * - **findHandleAt mode 분기 (R2)**: CROPPING → CROP_\* + 회전, SELECTED → resize.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementTransformControllerCropTest : BaseTest() {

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
            rebuilder = ImageElementRebuilder(),
            elementType = ImageElement::class,
            scope = scope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

    // ========================================
    // enterCropMode
    // ========================================

    @Test
    fun `enterCropMode — mode CROPPING 전이 (dispatch 0)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)

        controller.enterCropMode()

        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        // ephemeral 은 committed-form 유지 (진입 시점 그대로).
        assertEquals(image.id, controller.selectedElement.value?.id)
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
    }

    @Test
    fun `enterCropMode — 선택 없음 시 no-op`() = runTest {
        val controller = newController(backgroundScope)

        controller.enterCropMode()

        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
    }

    /**
     * 자르기 중 다시 들어가기(메뉴 "자르기" 등)는 무동작이다 — 진입 시점이 재진입 시점으로 덮이면 재진입 뒤 더 바꾸지 않고
     * 끝낸 세션이 커밋되지 않는다(화면과 문서가 갈라짐).
     */
    @Test
    fun `enterCropMode — 자르기 중 재진입은 무동작이라 바꾼 crop 이 세션 커밋된다`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))
        controller.finishTransform()
        val adjusted = controller.selectedElement.value!!

        controller.enterCropMode()
        controller.commitCrop()

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.ReplaceOverlay(pageId, adjusted)) }
    }

    @Test
    fun `enterCropMode — 자르기 중 재진입 뒤 세션 취소는 처음 진입 시점으로 원복한다`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))
        controller.finishTransform()

        controller.enterCropMode()
        controller.cancelCrop()

        assertSame(image, controller.selectedElement.value)
    }

    /** 대조 leg — 재진입 없이 같은 조작을 끝내면 커밋 1회다. */
    @Test
    fun `enterCropMode — 재진입 없이 같은 조작을 끝내면 커밋 1회`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))
        controller.finishTransform()

        controller.commitCrop()

        verify(exactly = 1) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
    }

    // ========================================
    // 기운 crop 이미지의 핸들 판정 — 변 중점 없음
    //
    // 리터럴: bounds (0,0)-(4_000_000,3_000_000), hit 반경 137_160, 회전 오프셋 228_600. TOP_CENTER 자리 (2_000_000, 0) 는
    // 꼭짓점과 2_000_000, 회전 핸들 (2_000_000, −228_600) 과 228_600 떨어져 어느 핸들 반경에도 들지 않는다(변 중점이 없으면).
    // ========================================

    private fun selectedImageWithCrop(crop: ImageCrop?, scope: kotlinx.coroutines.CoroutineScope): ElementTransformController<ImageElement> {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(4_000_000L), Emu(3_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-handle-set.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(crop = crop)
        )
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(scope)
        controller.select(image.id)
        return controller
    }

    @Test
    fun `findHandleAt — 기운 crop 이미지는 변 중점 자리에서 핸들을 잡지 않고 꼭짓점은 잡는다`() = runTest {
        val controller = selectedImageWithCrop(
            ImageCrop(0.2f, 0.1f, 0.7f, 0.8f, topRightDy = 0.15f, bottomLeftDx = -0.1f), backgroundScope
        )

        assertNull(controller.findHandleAt(PointEMU(Emu(2_000_000L), Emu(0L)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L)))
        assertEquals(
            HandlePosition.TOP_LEFT,
            controller.findHandleAt(PointEMU(Emu(0L), Emu(0L)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L))
        )
    }

    /** 대조 leg — 축 정렬 crop · crop 없음 이미지는 변 중점 자리에서 TOP_CENTER 를 잡는다. */
    @Test
    fun `findHandleAt — 축 정렬 crop 이나 crop 없는 이미지는 변 중점을 잡는다`() = runTest {
        for (crop in listOf(ImageCrop(0.25f, 0.25f, 0.75f, 0.75f), null)) {
            val controller = selectedImageWithCrop(crop, backgroundScope)

            assertEquals(
                HandlePosition.TOP_CENTER,
                controller.findHandleAt(PointEMU(Emu(2_000_000L), Emu(0L)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L))
            )
        }
    }

    // ========================================
    // single-commit-on-exit (AC3) + finishTransform defer
    // ========================================

    @Test
    fun `crop 세션 (여러 핸들 각각 drag+release) — 총 ReplaceOverlay dispatch 1 (same-page, AC3)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()

        // drag 1 — BOTTOM_RIGHT 핸들로 우/하 경계 안쪽 이동.
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))
        controller.finishTransform()  // CROPPING defer — dispatch 0.
        // drag 2 — TOP_LEFT 핸들로 좌/상 경계 안쪽 이동.
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_TOP_LEFT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(100_000L), Emu(100_000L)))
        controller.finishTransform()  // CROPPING defer — dispatch 0.

        // 세션 종료 커밋 — 다중 release 에도 단일 ReplaceOverlay.
        controller.commitCrop()

        verify(exactly = 1) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.ReplaceOverlay(pageId, controller.selectedElement.value!!)
            )
        }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `finishTransform (CROPPING 중) — dispatch 0 단독 + mode CROPPING 유지 (defer 회귀 방어)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))

        controller.finishTransform()

        // crop 핸들 release 는 커밋하지 않음 — 커밋은 commitCrop 이 전담.
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        // mode 는 CROPPING 유지 (세션 지속).
        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
    }

    // ========================================
    // dirty-guard (R1)
    // ========================================

    @Test
    fun `무변경 세션 (enter→commit, 핸들 미조정) — dispatch 0`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)

        controller.enterCropMode()
        // crop 핸들 조정 없이 바로 커밋. 이 경로는 ephemeral 이 base 와 '동일 인스턴스'(참조 동등)라
        // 필드 비교/참조 비교 어느 구현에서도 dispatch 0 이 되므로, R1 참조-== 회귀는 아래 판별 테스트가
        // 별도로 봉인한다(본 테스트는 무변경 세션의 기본 no-op 만 확인).
        controller.commitCrop()

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `값-동등 다른 인스턴스 세션 (crop→전체 frame fold) — dispatch 0 (필드 비교 판별, R1)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()

        // 이미 source 전체인 crop 을 BOTTOM_RIGHT 로 바깥으로 drag → source 끝에서 멈춰 newRect=전체,
        // cropFor 가 항등을 null 로 접어 → rebuildCropped 가 bounds==base·crop==null 인
        // '새 인스턴스'(값 동일, 참조 상이) 를 산출한다.
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(100_000L), Emu(100_000L)))

        val ephemeral = controller.selectedElement.value!!
        // 판별 전제: ephemeral 은 base 와 값-동등하나 다른 인스턴스여야 판별력이 있다.
        assertEquals(image.bounds, ephemeral.bounds)
        assertNull(ephemeral.style.crop)
        assertNotSame(image, ephemeral)

        // 필드 비교 dirty-guard → 무변경 → dispatch 0. element 전체 참조 `==` 오사용이면 distinct
        // 인스턴스라 changed=true → spurious dispatch 1 → RED (이 테스트가 참조-== 회귀를 실제로 포착).
        controller.commitCrop()

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
    }

    @Test
    fun `commitCrop — CROPPING 아니면 no-op`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)  // mode = SELECTED (CROPPING 아님).

        controller.commitCrop()

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `commitCrop — owner page 식별 실패 시 dispatch 0`() = runTest(UnconfinedTestDispatcher()) {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))

        // document 에서 element 제거 — owner 미식별 (CROPPING 중이라 재정합 관찰자는 skip).
        documentFlow.value = documentWithOverlays(emptyList())
        advanceUntilIdle()
        controller.commitCrop()

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    // ========================================
    // cancel — 세션-전체 vs mid-drag
    // ========================================

    @Test
    fun `cancelCrop — 세션-전체 원복 (진입 시점 element) + mode SELECTED`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))

        controller.cancelCrop()

        // 진입 시점(crop=null, full bounds) 으로 원복.
        val reverted = controller.selectedElement.value
        assertEquals(RectEMU(Emu(0L), Emu(0L), Emu(1_000_000L), Emu(1_000_000L)), reverted?.bounds)
        assertNull(reverted?.style?.crop)
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
    }

    @Test
    fun `cancelTransform (CROPPING 중) — 현재 핸들 drag 만 원복 + mode CROPPING 유지 (세션 보존)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()  // grabSnapshot = 진입 시점(full).
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))

        controller.cancelTransform()

        // grabSnapshot(진입 시점) 으로 ephemeral 원복.
        assertEquals(RectEMU(Emu(0L), Emu(0L), Emu(1_000_000L), Emu(1_000_000L)), controller.selectedElement.value?.bounds)
        // mode 는 CROPPING 유지 — mid-drag 취소는 세션을 이탈시키지 않음.
        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
    }

    @Test
    fun `cancelCrop — CROPPING 아니면 no-op (SELECTED 유지)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)  // SELECTED (CROPPING 아님).

        controller.cancelCrop()

        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
    }

    @Test
    fun `cancelCrop — IDLE stray 호출은 SELECTED 로 전복하지 않음 (오호출 방어)`() = runTest {
        val controller = newController(backgroundScope)
        // 선택 없음 = IDLE. 세션 밖 stray/중복 cancelCrop 은 no-op 이어야 한다.
        controller.cancelCrop()

        // 가드 없으면 mode 가 SELECTED 로 전복되어 selectedElement=null 인데 SELECTED 인 불일치 발생.
        assertEquals(ElementTransformMode.IDLE, controller.mode.value)
        assertNull(controller.selectedElement.value)
    }

    // ========================================
    // 필드 보존 (R1) — plain class silent reset 방어
    // ========================================

    @Test
    fun `crop 결과 — id∕zOrder∕referenceKey∕mimeType∕transform∕border 보존 (R1)`() = runTest {
        val transform = ElementTransform(offsetX = Emu(12_000L), offsetY = Emu(-3_000L), rotation = 30f)
        // 비-null border — crop 편집이 border 를 떨구는 회귀(예: ImageStyle(crop=..) 오사용)를 포착.
        val border = LineStyle().copy(color = 0xFF2266EE.toInt(), width = Pt(3.5f))
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1_000_000L), Emu(1_000_000L)),
            zOrder = 7,
            media = testMedia("media/img-abc.png"),
            mimeType = "image/png",
            transform = transform,
            style = ImageStyle(border = border)
        )
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()

        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(-100_000L), Emu(-100_000L)))

        val ephemeral = controller.selectedElement.value!!
        assertEquals(image.id, ephemeral.id)
        assertEquals(7, ephemeral.zOrder)
        assertEquals("media/img-abc.png", ephemeral.body.raw)
        assertSame(image.body, ephemeral.body)
        assertEquals("image/png", ephemeral.mimeType)
        // transform 선형부(rotation·scale) 보존 — δ baking 은 pivot(crop rect 중심=bounds.center)
        // 이동분을 offset 에만 흡수하므로 선형부는 불변이어야 한다. 본 R1 가드는 crop 이 transform 선형부를
        // 떨구지 않음을 봉인한다(δ 값 정확성 자체는 세 제약 crop 가드가 담당). offset 은 δ baking 으로
        // base 와 달라진다(비-항등 M·crop rect 중심 이동 → δ≠0).
        assertEquals(
            transform.copy(offsetX = Emu(0L), offsetY = Emu(0L)),
            ephemeral.transform.copy(offsetX = Emu(0L), offsetY = Emu(0L))
        )
        assertNotEquals(
            PointEMU(transform.offsetX, transform.offsetY),
            PointEMU(ephemeral.transform.offsetX, ephemeral.transform.offsetY)
        )
        // crop 은 실제로 반영되어야 함 (bounds 축소 + crop 분율 설정).
        assertNotEquals(image.bounds, ephemeral.bounds)
        // border 는 crop 편집에 무영향 — withCrop=copy 로 정확 보존 (null 아닌 실 값 검증).
        assertEquals(border, ephemeral.style.border)
    }

    // ========================================
    // findHandleAt mode 분기 (R2)
    // ========================================

    @Test
    fun `findHandleAt — CROPPING 은 CROP_ 핸들과 회전 핸들을 반환 (resize 핸들 미노출, R2)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()

        // 우하단 좌표 — CROPPING 에서는 CROP_BOTTOM_RIGHT 반환.
        assertEquals(
            HandlePosition.CROP_BOTTOM_RIGHT,
            controller.findHandleAt(PointEMU(Emu(1_000_000L), Emu(1_000_000L)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L))
        )
        // 회전 핸들 좌표(crop rect 상단 중앙 위 오프셋, 손계산 리터럴) — 자르기 모드에서도 회전 핸들이 잡힌다.
        // (판정 집합에서 회전 핸들을 빼면 이 좌표는 null 이 된다.)
        val rotationY = -228_600L
        assertEquals(
            HandlePosition.ROTATION,
            controller.findHandleAt(PointEMU(Emu(500_000L), Emu(rotationY)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L))
        )
    }

    @Test
    fun `findHandleAt — SELECTED 는 resize 핸들 반환 (mode 분기 대조)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)  // SELECTED (CROPPING 아님).

        // 동일 좌표가 SELECTED 에서는 resize BOTTOM_RIGHT 반환.
        assertEquals(
            HandlePosition.BOTTOM_RIGHT,
            controller.findHandleAt(PointEMU(Emu(1_000_000L), Emu(1_000_000L)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L))
        )
    }

    // ========================================
    // findHandleAt pivot 강결합 — CROPPING·SELECTED 모두 bounds 중심 (crop rect 중심, uniform)
    // ========================================

    @Test
    fun `findHandleAt — CROPPING crop 핸들 hit 은 bounds 중심 pivot 으로 판정 (마커==hit 정합)`() = runTest {
        // 비-항등(scale 2배) + off-center crop 이미지 [croppedScaledImage].
        // bounds (0,0)-(200000,200000) = crop rect, crop (0,0,0.2,0.2) → F=(0,0,1000000,1000000).
        // bounds 중심 (100000,100000) ≠ F 중심 (500000,500000) — 두 pivot 이 상이해야 분기 판별 가능.
        // CROP_BOTTOM_RIGHT local corner = (200000,200000). bounds 중심·scale2 역변환이 corner 에 정확히
        // 사상하는 화면점: (point-100000)/2 + 100000 = 200000 → point = 300000.
        // → 화면점 (300000,300000) 이 bounds 중심 pivot 으로 crop 코너에 정합 → CROP_BOTTOM_RIGHT hit.
        // (구 F 중심 pivot 이면 (300000-500000)/2+500000 = 400000 = 코너 밖 → 회귀.)
        val image = croppedScaledImage()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()

        // 반경 1 EMU 는 의도한 선택이다 — 이 leg 의 검증 축은 **pivot** 이고, 반경을 production 값
        //   (24dp = 137,160 @ dpi 160)으로 키우면 pivot 이 137,160 EMU 어긋나도 통과하는 느슨한
        //   오라클이 된다. 겹침(최근접) 축은 바로 아래 leg 과 HandlePositionNearestHitTest 가 소유한다.
        assertEquals(
            HandlePosition.CROP_BOTTOM_RIGHT,
            controller.findHandleAt(PointEMU(Emu(300_000L), Emu(300_000L)), hitRadiusEmu = Emu(1L), rotationHandleOffsetEmu = Emu(228_600L))
        )
    }

    @Test
    fun `findHandleAt — CROPPING 겹침은 최근접 판정 — 24 dp 반경 주입 시 첫 매치가 아닌 최근접 반환`() = runTest {
        // croppedScaledImage: crop rect(bounds)=(0,0)-(200000,200000), bounds 중심 pivot·scale2 역변환.
        // 화면점 (300000,300000) → local (200000,200000) = crop 코너(BOTTOM_RIGHT local) 정합.
        // radius=137,160(24dp @ dpi 160, production 반경)으로 확대하면 반경 내 후보가 3개로 늘어난다:
        //   CROP_BOTTOM_RIGHT 거리 0 / CROP_MIDDLE_RIGHT 거리 100,000 / CROP_BOTTOM_CENTER 거리 100,000
        //   (그 밖 TOP_RIGHT·BOTTOM_LEFT 200,000, TOP_CENTER·MIDDLE_LEFT 223,607, TOP_LEFT 282,843 는 밖).
        // 순회 순서(TOP_LEFT..MIDDLE_RIGHT..BOTTOM_RIGHT)상 첫 매치는 5번째인 CROP_MIDDLE_RIGHT 이지만,
        // 최근접은 거리 0 인 CROP_BOTTOM_RIGHT 다 — 겹침 최근접 판정의 영구 오라클.
        val image = croppedScaledImage()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()

        assertEquals(
            HandlePosition.CROP_BOTTOM_RIGHT,
            controller.findHandleAt(PointEMU(Emu(300_000L), Emu(300_000L)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L))
        )
    }

    @Test
    fun `findHandleAt — SELECTED resize 핸들 hit 은 committed bounds 중심 pivot 으로 판정 (uniform)`() = runTest {
        // 동일 fixture(cropped+scale2), SELECTED(CROPPING 아님) → resize 핸들 + committed 본체 렌더와
        // 동일한 bounds 중심(crop rect 중심) pivot(uniform). committed 렌더가 bounds 중심 pivot 을
        // 쓰므로 hit 도 bounds 중심이어야 마커·본체·hit 가 정합한다(가시 중심 cascade — crop 이미지 SELECTED
        // 도 bounds 중심).
        // BOTTOM_RIGHT bounds corner (200000,200000). bounds 중심 (100000,100000)·scale2 역변환이 corner 에
        // 사상하는 화면점: (point-100000)/2 + 100000 = 200000 → point = 300000.
        val image = croppedScaledImage()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)  // SELECTED (CROPPING 아님).

        // 반경 1 EMU 는 의도한 선택이다 — pivot 정밀 오라클(사유는 CROPPING leg 주석과 동일).
        assertEquals(
            HandlePosition.BOTTOM_RIGHT,
            controller.findHandleAt(PointEMU(Emu(300_000L), Emu(300_000L)), hitRadiusEmu = Emu(1L), rotationHandleOffsetEmu = Emu(228_600L))
        )
        // 구 F 중심 pivot 화면점(-100000)은 uniform bounds 중심 전이 후 BOTTOM_RIGHT 에 더 이상 hit
        // 하지 않는다(bounds 중심 역변환 시 local (0,0) → TOP_LEFT — 변화 입증).
        assertNotEquals(
            HandlePosition.BOTTOM_RIGHT,
            controller.findHandleAt(PointEMU(Emu(-100_000L), Emu(-100_000L)), hitRadiusEmu = Emu(137_160L), rotationHandleOffsetEmu = Emu(228_600L))
        )
    }

    // ========================================
    // containsBody pivot 강결합 — CROPPING·SELECTED 모두 bounds 중심 (crop rect 중심, uniform)
    // ========================================

    @Test
    fun `containsBody — CROPPING 은 bounds 중심 pivot 으로 body 판정 (uniform)`() = runTest {
        // croppedScaledImage: bounds (0,0)-(200000,200000), crop (0,0,0.2,0.2), scale2 → F=(0,0,1000000,1000000).
        // bounds 중심 (100000,100000)·scale2 역변환: local = (screen-100000)/2 + 100000 = screen/2 + 50000.
        //  - 화면점 (250000,250000) → local (175000,175000) ∈ bounds → true (bounds 중심).
        //    (구 F 중심(500000) pivot 이면 local (375000,375000) ∉ bounds → false — 판별.)
        //  - 화면점 (-300000,-300000) → local (-100000,-100000) ∉ bounds → false (bounds 중심).
        //    (구 F 중심 pivot 이면 local (100000,100000) ∈ bounds → true — 반대 방향 판별.)
        val image = croppedScaledImage()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()

        assertTrue(controller.containsBody(PointEMU(Emu(250_000L), Emu(250_000L))))
        assertFalse(controller.containsBody(PointEMU(Emu(-300_000L), Emu(-300_000L))))
    }

    @Test
    fun `containsBody — SELECTED 도 bounds 중심 pivot (uniform, findHandleAt 와 동일 규약)`() = runTest {
        // 동일 fixture — containsBody 는 mode 무관 bounds 중심(crop rect 중심, uniform). SELECTED
        // 에서도 CROPPING 과 동일 판별점으로 bounds 중심 판정임을 봉인(향후 containsBody 가 mode 로 분기
        // 하거나 F 중심으로 회귀하면 한 단언이 RED).
        val image = croppedScaledImage()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)  // SELECTED (CROPPING 아님).

        assertTrue(controller.containsBody(PointEMU(Emu(250_000L), Emu(250_000L))))
        assertFalse(controller.containsBody(PointEMU(Emu(-300_000L), Emu(-300_000L))))
    }

    // ========================================
    // crop rect — owner 페이지 변에서 멈춤
    // ========================================

    /**
     * A4 세로 오른쪽 변(7,560,000)에 붙은 crop 이미지 — 창 (6,560,000, 1,000,000)-(7,560,000, 2,000,000),
     * crop (0, 0, 0.5, 1) → 원본 frame (6,560,000..8,560,000). CROP_MIDDLE_RIGHT 를 +500,000 밖으로 끌면
     * 무clamp 면 창 right 8,060,000 (page 밖), 경계에서 멈추면 7,560,000.
     */
    @Test
    fun `crop — 창을 page 밖으로 넓히는 핸들은 page 변에서 멈춘다`() = runTest {
        val image = rightEdgeCroppedImage()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()

        controller.crop(
            HandlePosition.CROP_MIDDLE_RIGHT,
            PointEMU(Emu(7_560_000L), Emu(1_500_000L)),
            PointEMU(Emu(8_060_000L), Emu(1_500_000L))
        )

        assertEquals(Emu(7_560_000L), controller.selectedElement.value!!.bounds.right)
    }

    @Test
    fun `crop — 창을 좁히는 방향은 그대로 따른다`() = runTest {
        val image = rightEdgeCroppedImage()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()

        controller.crop(
            HandlePosition.CROP_MIDDLE_RIGHT,
            PointEMU(Emu(7_560_000L), Emu(1_500_000L)),
            PointEMU(Emu(7_360_000L), Emu(1_500_000L))
        )

        assertEquals(Emu(7_360_000L), controller.selectedElement.value!!.bounds.right)
    }

    /**
     * 페이지보다 넓은 이미지 (−1,000,000, 1,000,000)-(8,560,000, 2,000,000) — 양쪽으로 1,000,000 씩 넘친다.
     * CROP_MIDDLE_RIGHT 를 x = −500,000 까지 끌어 창을 (−1,000,000..−500,000) 으로 줄이면(초과량이 늘지
     * 않아 허용) 창 전체가 page 왼쪽 밖이다. commitCrop 은 그 창을 page 안으로 평행 이동해 커밋한다 —
     * 가시 left 0 · right 500,000. 평행 이동이 없으면 완전 이탈한 창이 커밋된다(보이지 않는 이미지).
     */
    @Test
    fun `commitCrop — 줄인 창이 page 밖에 남으면 page 안으로 평행 이동해 커밋한다`() = runTest {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(-1_000_000L), Emu(1_000_000L), Emu(8_560_000L), Emu(2_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-wide.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle.DEFAULT
        )
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        controller.crop(
            HandlePosition.CROP_MIDDLE_RIGHT,
            PointEMU(Emu(8_560_000L), Emu(1_500_000L)),
            PointEMU(Emu(-500_000L), Emu(1_500_000L))
        )
        controller.finishTransform()
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        controller.commitCrop()

        assertEquals(
            RectEMU(Emu(0L), Emu(1_000_000L), Emu(500_000L), Emu(2_000_000L)),
            captured.captured.element.displayBoundsEmu()
        )
    }

    /**
     * 위 커밋 가드의 대조 leg — 창 (6,060,000, 1,000,000)-(7,060,000, 2,000,000), crop (0, 0, 0.5, 1)
     * → 원본 frame (6,060,000..8,060,000). CROP_MIDDLE_RIGHT +1,000,000 은 page 변 7,560,000 에서 멈추고,
     * 그 창은 page 안이라 커밋 평행 이동량 0 — 조작 중 인스턴스를 그대로 커밋한다.
     */
    @Test
    fun `commitCrop — page 변에서 멈춘 창은 옮기지 않고 조작 중 인스턴스 그대로 커밋한다`() = runTest {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(6_060_000L), Emu(1_000_000L), Emu(7_060_000L), Emu(2_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-near-right-edge.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(crop = ImageCrop(0f, 0f, 0.5f, 1f))
        )
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        controller.crop(
            HandlePosition.CROP_MIDDLE_RIGHT,
            PointEMU(Emu(7_060_000L), Emu(1_500_000L)),
            PointEMU(Emu(8_060_000L), Emu(1_500_000L))
        )
        controller.finishTransform()
        val ephemeral = controller.selectedElement.value
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        controller.commitCrop()

        assertSame(ephemeral, captured.captured.element)
        assertEquals(
            RectEMU(Emu(6_060_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(2_000_000L)),
            captured.captured.element.displayBoundsEmu()
        )
    }

    // ========================================
    // Fixture helpers
    // ========================================

    private fun rightEdgeCroppedImage(): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(6_560_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(2_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-right-edge.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(crop = ImageCrop(0f, 0f, 0.5f, 1f))
        )

    private fun imageElement(): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1_000_000L), Emu(1_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-fixture.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle.DEFAULT
        )

    /**
     * 비-항등(scale 2배) + off-center crop 이미지 — CROPPING·SELECTED 모두 bounds 중심(crop rect
     * 중심) pivot(uniform)임을 F 중심과 대조해 판별하는 fixture. crop rect(bounds)=(0,0)-(200000,200000),
     * crop=(0,0,0.2,0.2) → source rect F=(0,0,1000000,1000000). bounds 중심 (100000,100000) ≠
     * F 중심 (500000,500000) 이라 bounds 중심 적용 여부를 화면점으로 판별할 수 있다.
     */
    private fun croppedScaledImage(): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(200_000L), Emu(200_000L)),
            zOrder = 0,
            media = testMedia("media/img-crop-scaled.png"),
            mimeType = "image/png",
            transform = ElementTransform(scaleX = 2f, scaleY = 2f),
            style = ImageStyle(crop = ImageCrop(0f, 0f, 0.2f, 0.2f))
        )

    private fun documentWithOverlays(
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
