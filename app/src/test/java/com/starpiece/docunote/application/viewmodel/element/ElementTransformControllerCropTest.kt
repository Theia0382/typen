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
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import io.mockk.every
import io.mockk.mockk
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * [ElementTransformController] crop 편집 API 단위 테스트 ([ImageElement] 인스턴스로 검증 —
 * crop 은 이미지 전용 기능이라 referenceKey / mimeType 등 이미지 고유 필드 보존을 함께 검증).
 *
 * # 검증 영역
 *
 * - **enterCropMode / commitCrop / cancelCrop / cancelTransform(CROPPING)**: mode 전이 + dispatch.
 * - **single-commit-on-exit (AC3)**: 세션 내 여러 핸들 drag+release 반복 → 총 ReplaceOverlay 1.
 * - **finishTransform CROPPING defer**: crop 핸들 release → dispatch 0 단독 (mode CROPPING 유지).
 * - **dirty-guard (R1)**: 무변경 세션(핸들 미조정 enter→commit) → dispatch 0 (필드 비교 — plain-class
 *   element `==` 오사용 시 spurious dispatch 회귀 포착).
 * - **owner-null no-op**: commitCrop 시 owner 미식별 → dispatch 0.
 * - **필드 보존 (R1)**: crop 결과가 id / zOrder / referenceKey / mimeType / transform 보존.
 * - **findHandleAt mode 분기 (R2)**: CROPPING → CROP_\* only, SELECTED → resize.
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
            scope = scope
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
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, -100_000, -100_000)
        controller.finishTransform()  // CROPPING defer — dispatch 0.
        // drag 2 — TOP_LEFT 핸들로 좌/상 경계 안쪽 이동.
        controller.beginTransform()
        controller.crop(HandlePosition.CROP_TOP_LEFT, 100_000, 100_000)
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
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, -100_000, -100_000)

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
    fun `무변경 세션 (enter→commit, 핸들 미조정) — dispatch 0 (필드 비교 dirty-guard, R1)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)

        controller.enterCropMode()
        // crop 핸들 조정 없이 바로 커밋.
        controller.commitCrop()

        // bounds / crop 필드 무변경 → dispatch 0. (element 전체 `==` 오사용이면 reference 비동등으로
        // spurious dispatch 가 발생해 이 단정이 RED 가 된다.)
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
        assertEquals(ElementTransformMode.SELECTED, controller.mode.value)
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
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, -100_000, -100_000)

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
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, -100_000, -100_000)

        controller.cancelCrop()

        // 진입 시점(crop=null, full bounds) 으로 원복.
        val reverted = controller.selectedElement.value
        assertEquals(RectEMU(0L, 0L, 1_000_000L, 1_000_000L), reverted?.bounds)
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
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, -100_000, -100_000)

        controller.cancelTransform()

        // grabSnapshot(진입 시점) 으로 ephemeral 원복.
        assertEquals(RectEMU(0L, 0L, 1_000_000L, 1_000_000L), controller.selectedElement.value?.bounds)
        // mode 는 CROPPING 유지 — mid-drag 취소는 세션을 이탈시키지 않음.
        assertEquals(ElementTransformMode.CROPPING, controller.mode.value)
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>()) }
    }

    // ========================================
    // 필드 보존 (R1) — plain class silent reset 방어
    // ========================================

    @Test
    fun `crop 결과 — id∕zOrder∕referenceKey∕mimeType∕transform 보존 (R1)`() = runTest {
        val transform = ElementTransform(offsetX = 12_000L, offsetY = -3_000L, rotation = 30f)
        val image = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(0L, 0L, 1_000_000L, 1_000_000L),
            zOrder = 7,
            referenceKey = "media/img-abc.png",
            mimeType = "image/png",
            transform = transform,
            style = ImageStyle.DEFAULT
        )
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()

        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, -100_000, -100_000)

        val ephemeral = controller.selectedElement.value!!
        assertEquals(image.id, ephemeral.id)
        assertEquals(7, ephemeral.zOrder)
        assertEquals("media/img-abc.png", ephemeral.referenceKey)
        assertEquals("image/png", ephemeral.mimeType)
        assertEquals(transform, ephemeral.transform)
        // crop 은 실제로 반영되어야 함 (bounds 축소 + crop 분율 설정).
        assertNotEquals(image.bounds, ephemeral.bounds)
        assertNull("border 는 crop 편집에 무영향 (withCrop=copy 보존)", ephemeral.style.border)
    }

    // ========================================
    // findHandleAt mode 분기 (R2)
    // ========================================

    @Test
    fun `findHandleAt — CROPPING 은 CROP_ 핸들만 반환 (resize 핸들 미노출, R2)`() = runTest {
        val image = imageElement()
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()

        // 우하단 좌표 — CROPPING 에서는 CROP_BOTTOM_RIGHT 반환.
        assertEquals(
            HandlePosition.CROP_BOTTOM_RIGHT,
            controller.findHandleAt(PointEMU(1_000_000L, 1_000_000L))
        )
        // 회전 핸들 좌표(bounds 상단 위) — crop 맵에 rotation 없음 → null.
        val rotationY = 0L - HandlePosition.ROTATION_HANDLE_OFFSET
        assertNull(controller.findHandleAt(PointEMU(500_000L, rotationY)))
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
            controller.findHandleAt(PointEMU(1_000_000L, 1_000_000L))
        )
    }

    // ========================================
    // Fixture helpers
    // ========================================

    private fun imageElement(): ImageElement =
        ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(0L, 0L, 1_000_000L, 1_000_000L),
            zOrder = 0,
            referenceKey = "media/img-fixture.png",
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle.DEFAULT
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
