package com.starpiece.docunote.application.viewmodel

import android.content.ContentResolver
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import io.mockk.every
import io.mockk.mockk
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
import org.junit.Before
import org.junit.Test

/**
 * [ImageViewModel.deleteSelectedImage] 단위 테스트 — DOCUNOTE-179 Phase 2 Stage 7.
 *
 * # 책임 영역 (R10 primary 2/3)
 *
 * Stage 4 (`50e8363`) 가 `editorViewModel.setDocument(...)` 직접 우회 path 를 폐기하고
 * 선택된 [ImageElement] 에 대해 단일 [EditorCommand.RemoveOverlay] dispatch (single
 * dispatch — owner pageId 식별 + RemoveOverlay) 로 정합시킨 변경을 검증합니다.
 *
 * # 검증 패턴 (Stage 5 동형 — HandwritingViewModelEraserTest)
 *
 * - [EditorViewModel] 은 mockk(relaxed = true) — `dispatch` 호출만 verify.
 * - [ContentResolver] / [ImageEngine] 도 mockk(relaxed = true) — `deleteSelectedImage`
 *   path 는 두 의존성을 호출하지 않음 (insert path 만 사용).
 * - `editorViewModel.document` StateFlow 는 [MutableStateFlow] backed 로 stub —
 *   [ImageViewModel] init 시점의 `stateIn` eager subscription 정합 (`allImageElements`).
 *
 * # 검증 시나리오 매트릭스 (4 testcase)
 *
 * 1. **single dispatch 정상 path** — 선택된 image → 단일 RemoveOverlay dispatch (R10 primary).
 * 2. **선택 영역 없음** — selectImage 호출 0 → deleteSelectedImage → dispatch 0 (early return).
 * 3. **owner page 식별 실패** — selectImage 후 document 안 해당 image 제거 → dispatch 0
 *    (findOwnerPageId null path).
 * 4. **multi-page 안 정상 dispatch** — 여러 page 중 정확한 owner page 식별 + 단일 dispatch.
 *
 * # 비검증 영역 (책임 분리)
 *
 * - **`executeRemoveOverlay` outcome** (EphemeralPage NoOp / Element not found NoOp 등) —
 *   `EditorEngineImpl` 의 책임 영역. 본 test 는 ViewModel dispatch 정확성만 검증.
 * - **`replaceImageElement` transform 영역** (R10-extended) — DOCUNOTE-161 Epic 2 자연 흡수,
 *   본 Stage 영역 외.
 * - **`insertImage` path** — SAF Content URI + BitmapFactory + media/ sink 등 별도 영역.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImageViewModelTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var imageEngine: ImageEngine
    private lateinit var contentResolver: ContentResolver
    private lateinit var imageViewModel: ImageViewModel

    /** 본 test fixture 의 단일 PermanentPage id. */
    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        // viewModelScope (Dispatchers.Main) → UnconfinedTestDispatcher 로 교체.
        Dispatchers.setMain(UnconfinedTestDispatcher())

        editorViewModel = mockk(relaxed = true)
        imageEngine = mockk(relaxed = true)
        contentResolver = mockk(relaxed = true)

        documentFlow = MutableStateFlow(emptyDocument())
        every { editorViewModel.document } returns documentFlow.asStateFlow()

        imageViewModel = ImageViewModel(
            imageEngine = imageEngine,
            editorViewModel = editorViewModel,
            contentResolver = contentResolver,
            dpi = 160f
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // Test 1: single dispatch 정상 path (R10 primary)
    // ========================================

    /**
     * **R10 primary 2/3 검증** — 선택된 image 의 deleteSelectedImage → 단일 RemoveOverlay dispatch.
     *
     * Stage 4 정정 (`50e8363`): `editorViewModel.setDocument(...)` 직접 우회 path 를 폐기하고
     * `editorViewModel.dispatch(EditorCommand.RemoveOverlay(ownerPageId, imageId))` 단일 dispatch
     * 로 통합 — Editor spec v0.6 §5.4 dispatch 정책 + §11.1 ESC-1 undo/redo 자연 통합.
     */
    @Test
    fun `deleteSelectedImage — 선택된 image 는 단일 RemoveOverlay dispatch`() = runTest {
        // Arrange — single page + single image overlay.
        val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
        documentFlow.value = documentWithOverlays(listOf(image))
        imageViewModel.selectImage(image.id)

        // Act
        imageViewModel.deleteSelectedImage()

        // Assert — owner pageId + image.id 로 단일 RemoveOverlay dispatch.
        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, image.id))
        }
        verify(exactly = 1) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 2: 선택 영역 없음 → dispatch 0
    // ========================================

    /**
     * `_selectedImageId.value == null` (selectImage 호출 0) → early return → dispatch 0.
     */
    @Test
    fun `deleteSelectedImage — 선택 영역 없음 시 dispatch 0`() = runTest {
        // Arrange — image 가 document 에 존재하지만 selectImage 호출 0.
        val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
        documentFlow.value = documentWithOverlays(listOf(image))
        // 의도적으로 selectImage 호출하지 않음.

        // Act
        imageViewModel.deleteSelectedImage()

        // Assert — RemoveOverlay dispatch 0.
        verify(exactly = 0) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 3: owner page 식별 실패 → dispatch 0
    // ========================================

    /**
     * selectImage 후 document 안 해당 image 가 더 이상 존재하지 않으면 (외부 RemoveOverlay
     * 적용 + 상태 동기화 누락 등 race 시나리오) `findOwnerPageId` null → early return → dispatch 0.
     *
     * 본 testcase 는 selectImage 시점의 selectedImageId 만 보존되고 document 가 별도 변경된
     * race 상황을 fixture 로 시뮬레이션.
     */
    @Test
    fun `deleteSelectedImage — owner page 식별 실패 시 dispatch 0`() = runTest {
        // Arrange — image 선택 후 document 에서 image 제거 (race 시나리오).
        val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
        documentFlow.value = documentWithOverlays(listOf(image))
        imageViewModel.selectImage(image.id)

        // document 에서 image 제거 — owner page 식별 불가.
        documentFlow.value = documentWithOverlays(emptyList())

        // Act
        imageViewModel.deleteSelectedImage()

        // Assert — findOwnerPageId null → dispatch 0.
        verify(exactly = 0) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 4: multi-page 안 정상 dispatch
    // ========================================

    /**
     * 여러 [PermanentPage] 중 정확한 owner page 식별 + 단일 RemoveOverlay dispatch.
     *
     * `findOwnerPageId` 의 page traversal 로 image 가 속한 정확한 PageId 가 dispatch 인자로
     * 전달됨을 검증.
     */
    @Test
    fun `deleteSelectedImage — multi-page 중 정확한 owner page 식별 + 단일 dispatch`() = runTest {
        // Arrange — 2 개 page, image 가 두 번째 page 에 위치.
        val firstPageId = PageId.generate()
        val secondPageId = PageId.generate()
        val targetImage = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
        val otherImage = imageElementAt(left = 2000, top = 2000, right = 3000, bottom = 3000)

        documentFlow.value = multiPageDocument(
            firstPageId = firstPageId,
            firstPageOverlays = listOf(otherImage),
            secondPageId = secondPageId,
            secondPageOverlays = listOf(targetImage)
        )
        imageViewModel.selectImage(targetImage.id)

        // Act
        imageViewModel.deleteSelectedImage()

        // Assert — secondPageId + targetImage.id 로 정확한 dispatch.
        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(secondPageId, targetImage.id))
        }
        // 다른 페이지 / 다른 image 와의 우발 dispatch 0.
        verify(exactly = 0) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(firstPageId, targetImage.id))
        }
        verify(exactly = 0) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(secondPageId, otherImage.id))
        }
        verify(exactly = 1) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Fixture helpers
    // ========================================

    /**
     * 명시 bounds (Page-local EMU) 의 단일 [ImageElement] fixture.
     *
     * I-PE1 invariant (bounds.width > 0 && bounds.height > 0) 만족을 위해 right > left,
     * bottom > top 을 호출자가 보장해야 합니다.
     */
    private fun imageElementAt(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): ImageElement {
        require(right > left) { "right > left 필요 — I-PE1 정합" }
        require(bottom > top) { "bottom > top 필요 — I-PE1 정합" }

        // NOTE: left/top/right/bottom(Int) → RectEMU(Long) cascade로 .toLong() 변환.
        return ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = left.toLong(), top = top.toLong(), right = right.toLong(), bottom = bottom.toLong()),
            zOrder = 0,
            referenceKey = "media/img-test.png",
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )
    }

    /**
     * 단일 [PermanentPage] 만 보유하는 Document fixture.
     *
     * @param overlays page.overlays 에 등록할 [ImageElement] 리스트.
     * @param actualPageId 생성된 PermanentPage 의 id. 기본값 = [pageId] (test field).
     */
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
        return Document(
            id = base.id,
            pages = listOf<Page>(customPage),
            metadata = null
        )
    }

    /**
     * 2 개의 [PermanentPage] 를 보유하는 Document fixture — multi-page traversal 검증용.
     *
     * 두 번째 page 는 자체 [com.starpiece.docunote.domain.document.model.TextFlow] owner 로
     * 독립 — I-D2 (pages[0] = PermanentPage) + I-D6 (PageId 유일) + I-TF1 (TextFlow owner 단일)
     * 자연 만족.
     */
    private fun multiPageDocument(
        firstPageId: PageId,
        firstPageOverlays: List<ImageElement>,
        secondPageId: PageId,
        secondPageOverlays: List<ImageElement>
    ): Document {
        // 첫 page = createEmpty 의 page 시그니처 보존 (flow / ephemeralPageIds).
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val firstPage = PermanentPage(
            id = firstPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = firstPageOverlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )

        // 두 번째 page = 별도 createEmpty 의 flow (독립 TextFlow owner).
        val base2 = Document.createEmpty()
        val basePage2 = base2.pages.first() as PermanentPage
        val secondPage = PermanentPage(
            id = secondPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = secondPageOverlays,
            flow = basePage2.flow,
            ephemeralPageIds = emptyList()
        )

        return Document(
            id = base.id,
            pages = listOf<Page>(firstPage, secondPage),
            metadata = null
        )
    }

    /** 기본 empty Document — setUp 의 documentFlow 초기 값. */
    private fun emptyDocument(): Document = documentWithOverlays(emptyList())
}
