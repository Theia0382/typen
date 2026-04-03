package com.starpiece.docunote.application.viewmodel

import android.content.ContentResolver
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * ImageViewModel 단위 테스트 (DOCUNOTE-22)
 *
 * 테스트 범위:
 * - 상태 머신 전이: IDLE -> SELECTED -> MOVING/RESIZING/ROTATING -> SELECTED
 * - selectImage() / deselectImage(): StateFlow 값 검증
 * - moveSelectedImage(): 동기 호출, transform 변경
 * - resizeSelectedImage(): 핸들별 geometry 변경
 * - rotateSelectedImage(): transform.rotation 변경
 * - deleteSelectedImage(): 삭제 후 IDLE 상태
 * - finishTransform(): MOVING/RESIZING/ROTATING -> SELECTED
 * - hitTest(): ImageEngine 위임
 *
 * 테스트 전략:
 * - ImageEngine: MockK (CRUD 결과 제어)
 * - TextEditorEngine: MockK (getCursorPosition() 결과 제어)
 * - ContentResolver: MockK (URI 해석 시뮬레이션)
 * - StandardTestDispatcher로 viewModelScope 코루틴 제어
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImageViewModelTest : BaseTest() {

    private lateinit var imageEngine: ImageEngine
    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var contentResolver: ContentResolver
    private lateinit var viewModel: ImageViewModel

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var mockParagraph: Paragraph

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        imageEngine = mockk(relaxed = true)
        textEditorEngine = mockk(relaxed = true)
        contentResolver = mockk(relaxed = true)
        mockParagraph = Paragraph()

        // getCursorPosition() 기본 반환값 설정
        val cursorPosition = mockk<CursorPosition>(relaxed = true)
        every { cursorPosition.paragraph } returns mockParagraph
        every { textEditorEngine.getCursorPosition() } returns cursorPosition

        viewModel = ImageViewModel(imageEngine, textEditorEngine, contentResolver, 160f)
    }

    @After
    override fun baseTearDown() {
        Dispatchers.resetMain()
        super.baseTearDown()
    }

    // ========================================================================
    // 초기 상태 테스트
    // ========================================================================

    @Test
    fun `initial imageMode is IDLE`() {
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)
    }

    @Test
    fun `initial selectedImageId is null`() {
        assertThat(viewModel.selectedImageId.value).isNull()
    }

    @Test
    fun `initial selectedImageElement is null`() {
        assertThat(viewModel.selectedImageElement.value).isNull()
    }

    // ========================================================================
    // selectImage() 테스트
    // ========================================================================

    @Test
    fun `selectImage transitions to SELECTED`() {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage

        viewModel.selectImage(imageId)

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
        assertThat(viewModel.selectedImageId.value).isEqualTo(imageId)
        assertThat(viewModel.selectedImageElement.value).isEqualTo(mockImage)
    }

    @Test
    fun `selectImage with non-existent image does not change state`() {
        every { imageEngine.getImage("non-existent") } returns null

        viewModel.selectImage("non-existent")

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)
        assertThat(viewModel.selectedImageId.value).isNull()
    }

    @Test
    fun `selectImage updates selectedImageElement`() {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(
            id = imageId,
            bounds = RectEMU(0, 0, 500000, 300000)
        )
        every { imageEngine.getImage(imageId) } returns mockImage

        viewModel.selectImage(imageId)

        assertThat(viewModel.selectedImageElement.value).isNotNull()
        assertThat(viewModel.selectedImageElement.value!!.bounds).isEqualTo(RectEMU(0, 0, 500000, 300000))
    }

    // ========================================================================
    // deselectImage() 테스트
    // ========================================================================

    @Test
    fun `deselectImage transitions from SELECTED to IDLE`() {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage

        viewModel.selectImage(imageId)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)

        viewModel.deselectImage()

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)
        assertThat(viewModel.selectedImageId.value).isNull()
        assertThat(viewModel.selectedImageElement.value).isNull()
    }

    @Test
    fun `deselectImage from IDLE does not cause error`() {
        viewModel.deselectImage()

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)
    }

    // ========================================================================
    // deleteSelectedImage() 테스트
    // ========================================================================

    @Test
    fun `deleteSelectedImage removes image and transitions to IDLE`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.deleteImage(imageId) } returns true

        viewModel.selectImage(imageId)
        viewModel.deleteSelectedImage()

        advanceUntilIdle()

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)
        assertThat(viewModel.selectedImageId.value).isNull()
        verify { imageEngine.deleteImage(imageId) }
    }

    @Test
    fun `deleteSelectedImage without selection does nothing`() = runTest {
        viewModel.deleteSelectedImage()

        advanceUntilIdle()

        verify(exactly = 0) { imageEngine.deleteImage(any()) }
    }

    @Test
    fun `deleteSelectedImage when engine fails keeps current state`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.deleteImage(imageId) } returns false

        viewModel.selectImage(imageId)
        viewModel.deleteSelectedImage()

        advanceUntilIdle()

        // 삭제 실패 시 선택 상태 유지
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
        assertThat(viewModel.selectedImageId.value).isEqualTo(imageId)
    }

    // ========================================================================
    // moveSelectedImage() 테스트
    // ========================================================================

    @Test
    fun `moveSelectedImage applies move transform`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.moveSelectedImage(50000, 30000)

        advanceUntilIdle()

        verify {
            imageEngine.applyTransform(imageId, ElementTransform(offsetX = 50000, offsetY = 30000))
        }
    }

    @Test
    fun `moveSelectedImage transitions to MOVING`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.moveSelectedImage(50000, 30000)

        // moveSelectedImage는 동기 호출이므로 즉시 MOVING 상태
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.MOVING)
    }

    @Test
    fun `moveSelectedImage without selection does nothing`() = runTest {
        viewModel.moveSelectedImage(50000, 30000)

        advanceUntilIdle()

        verify(exactly = 0) { imageEngine.applyTransform(any(), any()) }
    }

    @Test
    fun `moveSelectedImage refreshes selectedImageElement`() = runTest {
        val imageId = "test-image-id"
        val originalImage = createMockImageElement(id = imageId)
        val movedImage = createMockImageElement(
            id = imageId,
            transform = ElementTransform(offsetX = 50000, offsetY = 30000)
        )

        every { imageEngine.getImage(imageId) } returnsMany listOf(originalImage, movedImage)
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.moveSelectedImage(50000, 30000)

        advanceUntilIdle()

        // refreshSelectedImage 호출로 업데이트된 이미지가 반영됨
        assertThat(viewModel.selectedImageElement.value).isEqualTo(movedImage)
    }

    // ========================================================================
    // resizeSelectedImage() 테스트
    // ========================================================================

    @Test
    fun `resizeSelectedImage transitions to RESIZING`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(
            id = imageId,
            bounds = RectEMU(0, 0, 400000, 300000)
        )
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.resizeSelectedImage(HandlePosition.BOTTOM_RIGHT, 50000, 50000)

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.RESIZING)
    }

    @Test
    fun `resizeSelectedImage calls applyTransform with scale`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(
            id = imageId,
            bounds = RectEMU(0, 0, 400000, 300000)
        )
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.resizeSelectedImage(HandlePosition.BOTTOM_RIGHT, 50000, 50000)

        verify {
            imageEngine.applyTransform(imageId, any())
        }
    }

    @Test
    fun `resizeSelectedImage without selection does nothing`() = runTest {
        viewModel.resizeSelectedImage(HandlePosition.BOTTOM_RIGHT, 50000, 50000)

        advanceUntilIdle()

        verify(exactly = 0) { imageEngine.applyTransform(any(), any()) }
    }

    @Test
    fun `resizeSelectedImage with zero bounds returns scale 1`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(
            id = imageId,
            bounds = RectEMU(0, 0, 0, 0) // zero-sized bounds
        )
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.resizeSelectedImage(HandlePosition.BOTTOM_RIGHT, 50000, 50000)

        // zero bounds 시 scale (1, 1) 반환 -> applyTransform 호출됨
        verify {
            imageEngine.applyTransform(imageId, ElementTransform(scaleX = 1f, scaleY = 1f))
        }
    }

    @Test
    fun `resizeSelectedImage with MIDDLE_RIGHT applies uniform scale`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(
            id = imageId,
            bounds = RectEMU(0, 0, 400000, 300000),
            originalWidth = 800,
            originalHeight = 600
        )
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.resizeSelectedImage(HandlePosition.MIDDLE_RIGHT, 100000, 0)

        // 중간 핸들도 종횡비 유지 (이미지 특성)
        verify {
            imageEngine.applyTransform(imageId, match { transform ->
                transform.scaleX == transform.scaleY // 종횡비 유지
            })
        }
    }

    // ========================================================================
    // rotateSelectedImage() 테스트
    // ========================================================================

    @Test
    fun `rotateSelectedImage applies rotation transform`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.rotateSelectedImage(45f)

        advanceUntilIdle()

        verify {
            imageEngine.applyTransform(imageId, ElementTransform(rotation = 45f))
        }
    }

    @Test
    fun `rotateSelectedImage transitions to ROTATING`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.rotateSelectedImage(90f)

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.ROTATING)
    }

    @Test
    fun `rotateSelectedImage without selection does nothing`() = runTest {
        viewModel.rotateSelectedImage(45f)

        advanceUntilIdle()

        verify(exactly = 0) { imageEngine.applyTransform(any(), any()) }
    }

    @Test
    fun `rotateSelectedImage with negative angle`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.rotateSelectedImage(-30f)

        advanceUntilIdle()

        verify {
            imageEngine.applyTransform(imageId, ElementTransform(rotation = -30f))
        }
    }

    // ========================================================================
    // finishTransform() 테스트
    // ========================================================================

    @Test
    fun `finishTransform transitions from MOVING to SELECTED`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.moveSelectedImage(50000, 30000)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.MOVING)

        viewModel.finishTransform()

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
    }

    @Test
    fun `finishTransform transitions from RESIZING to SELECTED`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(
            id = imageId,
            bounds = RectEMU(0, 0, 400000, 300000)
        )
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.resizeSelectedImage(HandlePosition.BOTTOM_RIGHT, 50000, 50000)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.RESIZING)

        viewModel.finishTransform()

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
    }

    @Test
    fun `finishTransform transitions from ROTATING to SELECTED`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        viewModel.rotateSelectedImage(45f)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.ROTATING)

        viewModel.finishTransform()

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
    }

    @Test
    fun `finishTransform without selection stays IDLE`() {
        viewModel.finishTransform()

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)
    }

    // ========================================================================
    // findImageAt() (hitTest) 테스트
    // ========================================================================

    @Test
    fun `findImageAt delegates to imageEngine`() {
        val mockImage = createMockImageElement()
        every { imageEngine.findImageAt(300000, 400000) } returns mockImage

        val result = viewModel.findImageAt(300000, 400000)

        assertThat(result).isEqualTo(mockImage)
        verify { imageEngine.findImageAt(300000, 400000) }
    }

    @Test
    fun `findImageAt returns null when no image found`() {
        every { imageEngine.findImageAt(any(), any()) } returns null

        val result = viewModel.findImageAt(999999, 999999)

        assertThat(result).isNull()
    }

    // ========================================================================
    // 상태 머신 전체 흐름 테스트
    // ========================================================================

    @Test
    fun `full selection flow IDLE to SELECTED to IDLE`() {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage

        // IDLE
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)

        // IDLE -> SELECTED
        viewModel.selectImage(imageId)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
        assertThat(viewModel.selectedImageId.value).isEqualTo(imageId)

        // SELECTED -> IDLE
        viewModel.deselectImage()
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)
        assertThat(viewModel.selectedImageId.value).isNull()
    }

    @Test
    fun `full move flow SELECTED to MOVING to SELECTED`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)

        viewModel.moveSelectedImage(50000, 30000)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.MOVING)

        viewModel.finishTransform()
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
    }

    @Test
    fun `full delete flow SELECTED to IDLE via delete`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.deleteImage(imageId) } returns true

        viewModel.selectImage(imageId)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)

        viewModel.deleteSelectedImage()
        advanceUntilIdle()

        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.IDLE)
        assertThat(viewModel.selectedImageId.value).isNull()
    }

    @Test
    fun `full resize flow SELECTED to RESIZING to SELECTED`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(
            id = imageId,
            bounds = RectEMU(0, 0, 400000, 300000)
        )
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)

        viewModel.resizeSelectedImage(HandlePosition.BOTTOM_RIGHT, 50000, 50000)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.RESIZING)

        viewModel.finishTransform()
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
    }

    @Test
    fun `full rotate flow SELECTED to ROTATING to SELECTED`() = runTest {
        val imageId = "test-image-id"
        val mockImage = createMockImageElement(id = imageId)
        every { imageEngine.getImage(imageId) } returns mockImage
        every { imageEngine.applyTransform(any(), any()) } returns true

        viewModel.selectImage(imageId)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)

        viewModel.rotateSelectedImage(45f)
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.ROTATING)

        viewModel.finishTransform()
        assertThat(viewModel.imageMode.value).isEqualTo(ImageMode.SELECTED)
    }

    // ========================================================================
    // 헬퍼 메서드
    // ========================================================================

    /**
     * 테스트용 ImageElement 생성
     */
    private fun createMockImageElement(
        id: String = "test-image-id",
        imageData: String = "dGVzdA==", // "test" in Base64
        mimeType: String = "image/png",
        originalWidth: Int = 800,
        originalHeight: Int = 600,
        transform: ElementTransform = ElementTransform.IDENTITY,
        bounds: RectEMU = RectEMU(0, 0, 400000, 300000)
    ): ImageElement {
        return ImageElement(
            id = id,
            imageData = imageData,
            mimeType = mimeType,
            originalWidth = originalWidth,
            originalHeight = originalHeight,
            transform = transform,
            bounds = bounds
        )
    }
}
