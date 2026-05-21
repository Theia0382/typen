package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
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
 * [ShapeViewModel.deleteSelectedShape] 단위 테스트 — DOCUNOTE-179 Phase 2 Stage 8.
 *
 * # 책임 영역 (R10 primary 3/3, Phase 2 완료)
 *
 * Stage 4 (`50e8363`) 가 `editorViewModel.setDocument(...)` 직접 우회 path 를 폐기하고
 * 선택된 [ShapeElement] 에 대해 단일 [EditorCommand.RemoveOverlay] dispatch (single
 * dispatch — owner pageId 식별 + RemoveOverlay) 로 정합시킨 변경을 검증합니다.
 *
 * # 검증 패턴 (Stage 7 동형 — ImageViewModelTest)
 *
 * - [EditorViewModel] 은 mockk(relaxed = true) — `dispatch` 호출만 verify.
 * - [ShapeEngine] 도 mockk(relaxed = true) — `deleteSelectedShape` path 는 ShapeEngine
 *   호출 없음 (builder 는 `commitShape` 의 영역).
 * - `editorViewModel.document` StateFlow 는 [MutableStateFlow] backed 로 stub —
 *   [ShapeViewModel] init 시점의 `stateIn` eager subscription 정합 (`allShapeElements`).
 * - `editorViewModel.cursor` / `editorViewModel.selection` 은 deleteSelectedShape 의
 *   `deselectShape()` 후속 흐름 안 접근되지 않으므로 relaxed mock 의 기본 stub 으로 충분.
 *
 * # 검증 시나리오 매트릭스 (4 testcase)
 *
 * 1. **single dispatch 정상 path** — 선택된 shape → 단일 RemoveOverlay dispatch (R10 primary).
 * 2. **선택 영역 없음** — selectShape 호출 0 → deleteSelectedShape → dispatch 0 (early return).
 * 3. **owner page 식별 실패** — selectShape 후 document 안 해당 shape 제거 → dispatch 0
 *    (findOwnerPageId null path).
 * 4. **multi-page 안 정상 dispatch** — 여러 page 중 정확한 owner page 식별 + 단일 dispatch.
 *
 * # 비검증 영역 (책임 분리)
 *
 * - **`executeRemoveOverlay` outcome** (EphemeralPage NoOp / Element not found NoOp 등) —
 *   `EditorEngineImpl` 의 책임 영역. 본 test 는 ViewModel dispatch 정확성만 검증.
 * - **`replaceShapeElement` transform 영역** (R10-extended — moveSelectedShape /
 *   resizeSelectedShape / rotateSelectedShape / updateSelectedStyle) — DOCUNOTE-161 Epic 2
 *   자연 흡수, 본 Stage 영역 외.
 * - **`commitShape` AddOverlay path** — ShapeEngine builder + AddOverlay dispatch 별도 영역.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShapeViewModelTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var shapeEngine: ShapeEngine
    private lateinit var shapeViewModel: ShapeViewModel

    /** 본 test fixture 의 단일 PermanentPage id. */
    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        // viewModelScope (Dispatchers.Main) → UnconfinedTestDispatcher 로 교체.
        Dispatchers.setMain(UnconfinedTestDispatcher())

        editorViewModel = mockk(relaxed = true)
        shapeEngine = mockk(relaxed = true)

        documentFlow = MutableStateFlow(emptyDocument())
        every { editorViewModel.document } returns documentFlow.asStateFlow()

        shapeViewModel = ShapeViewModel(
            shapeEngine = shapeEngine,
            editorViewModel = editorViewModel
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
     * **R10 primary 3/3 검증** — 선택된 shape 의 deleteSelectedShape → 단일 RemoveOverlay dispatch.
     *
     * Stage 4 정정 (`50e8363`): `editorViewModel.setDocument(...)` 직접 우회 path 를 폐기하고
     * `editorViewModel.dispatch(EditorCommand.RemoveOverlay(ownerPageId, shapeId))` 단일 dispatch
     * 로 통합 — Editor spec v0.6 §5.4 dispatch 정책 + §11.1 ESC-1 undo/redo 자연 통합.
     */
    @Test
    fun `deleteSelectedShape — 선택된 shape 는 단일 RemoveOverlay dispatch`() = runTest {
        // Arrange — single page + single shape overlay.
        val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        shapeViewModel.selectShape(shape.id)

        // Act
        shapeViewModel.deleteSelectedShape()

        // Assert — owner pageId + shape.id 로 단일 RemoveOverlay dispatch.
        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, shape.id))
        }
        verify(exactly = 1) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 2: 선택 영역 없음 → dispatch 0
    // ========================================

    /**
     * `_selectedShapeId.value == null` (selectShape 호출 0) → early return → dispatch 0.
     */
    @Test
    fun `deleteSelectedShape — 선택 영역 없음 시 dispatch 0`() = runTest {
        // Arrange — shape 가 document 에 존재하지만 selectShape 호출 0.
        val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        // 의도적으로 selectShape 호출하지 않음.

        // Act
        shapeViewModel.deleteSelectedShape()

        // Assert — RemoveOverlay dispatch 0.
        verify(exactly = 0) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 3: owner page 식별 실패 → dispatch 0
    // ========================================

    /**
     * selectShape 후 document 안 해당 shape 가 더 이상 존재하지 않으면 (외부 RemoveOverlay
     * 적용 + 상태 동기화 누락 등 race 시나리오) `findOwnerPageId` null → early return → dispatch 0.
     *
     * 본 testcase 는 selectShape 시점의 selectedShapeId 만 보존되고 document 가 별도 변경된
     * race 상황을 fixture 로 시뮬레이션.
     *
     * **주의**: `selectShape` 는 내부 `findShapeElement` 로 element 조회 후 selectedShapeId 를
     * 설정하므로 fixture 안 shape 가 document 에 존재해야 selectShape 가 동작. selectShape
     * 호출 후 document 를 갱신하여 race 시나리오를 시뮬레이션합니다.
     */
    @Test
    fun `deleteSelectedShape — owner page 식별 실패 시 dispatch 0`() = runTest {
        // Arrange — shape 선택 후 document 에서 shape 제거 (race 시나리오).
        val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
        documentFlow.value = documentWithOverlays(listOf(shape))
        shapeViewModel.selectShape(shape.id)

        // document 에서 shape 제거 — owner page 식별 불가.
        documentFlow.value = documentWithOverlays(emptyList())

        // Act
        shapeViewModel.deleteSelectedShape()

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
     * `findOwnerPageId` 의 page traversal 로 shape 가 속한 정확한 PageId 가 dispatch 인자로
     * 전달됨을 검증.
     */
    @Test
    fun `deleteSelectedShape — multi-page 중 정확한 owner page 식별 + 단일 dispatch`() = runTest {
        // Arrange — 2 개 page, shape 가 두 번째 page 에 위치.
        val firstPageId = PageId.generate()
        val secondPageId = PageId.generate()
        val targetShape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
        val otherShape = shapeElementAt(left = 2000, top = 2000, right = 3000, bottom = 3000)

        documentFlow.value = multiPageDocument(
            firstPageId = firstPageId,
            firstPageOverlays = listOf(otherShape),
            secondPageId = secondPageId,
            secondPageOverlays = listOf(targetShape)
        )
        shapeViewModel.selectShape(targetShape.id)

        // Act
        shapeViewModel.deleteSelectedShape()

        // Assert — secondPageId + targetShape.id 로 정확한 dispatch.
        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(secondPageId, targetShape.id))
        }
        // 다른 페이지 / 다른 shape 와의 우발 dispatch 0.
        verify(exactly = 0) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(firstPageId, targetShape.id))
        }
        verify(exactly = 0) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(secondPageId, otherShape.id))
        }
        verify(exactly = 1) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Fixture helpers
    // ========================================

    /**
     * 명시 bounds (Page-local EMU) 의 단일 [ShapeElement] fixture (RECTANGLE).
     *
     * I-PE1 invariant (bounds.width > 0 && bounds.height > 0) 만족을 위해 right > left,
     * bottom > top 을 호출자가 보장해야 합니다. geometry 는 RECTANGLE 기본 형태 (좌상단 /
     * 우하단 두 꼭짓점).
     */
    private fun shapeElementAt(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): ShapeElement {
        require(right > left) { "right > left 필요 — I-PE1 정합" }
        require(bottom > top) { "bottom > top 필요 — I-PE1 정합" }

        // NOTE: left/top/right/bottom(Int) → PointEMU/RectEMU(Long) cascade로 .toLong() 변환.
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(left.toLong(), top.toLong()),
                PointEMU(right.toLong(), bottom.toLong())
            )
        )

        return ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = left.toLong(), top = top.toLong(), right = right.toLong(), bottom = bottom.toLong()),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = geometry,
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
    }

    /**
     * 단일 [PermanentPage] 만 보유하는 Document fixture.
     *
     * @param overlays page.overlays 에 등록할 [ShapeElement] 리스트.
     * @param actualPageId 생성된 PermanentPage 의 id. 기본값 = [pageId] (test field).
     */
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
        firstPageOverlays: List<ShapeElement>,
        secondPageId: PageId,
        secondPageOverlays: List<ShapeElement>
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
