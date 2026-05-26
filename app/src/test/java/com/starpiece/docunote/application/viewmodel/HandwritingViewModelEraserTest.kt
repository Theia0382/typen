package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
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
 * [HandwritingViewModel.eraseStrokeElementsAt] 단위 테스트 — DOCUNOTE-179 Phase 2 Stage 5.
 *
 * # 책임 영역 (R10 primary 1/3)
 *
 * Stage 4 (`50e8363`) 가 `editorViewModel.setDocument(...)` 직접 우회 path 를 폐기하고
 * 교차 [StrokeElement] 별 [EditorCommand.RemoveOverlay] 개별 dispatch (UDQ-179-2 = multi
 * dispatch loop) 로 정합시킨 변경을 검증합니다.
 *
 * # 검증 패턴
 *
 * - [EditorViewModel] 은 mockk(relaxed = true) — `dispatch` 호출만 verify.
 * - `editorViewModel.document` StateFlow 는 [MutableStateFlow] backed 로 stub —
 *   [HandwritingViewModel] init 시점의 `stateIn` eager subscription 정합.
 * - eraser 좌표는 Page-local EMU. fixture stroke 는 명시 좌표로 교차 / 비교차 영역 분리.
 *
 * # 검증 시나리오 매트릭스 (5 testcase)
 *
 * 1. **multi dispatch loop** (UDQ-179-2) — 3 stroke 가 동시에 교차하는 단일 gesture →
 *    `dispatch(RemoveOverlay)` 정확히 3 회 호출, 각 호출의 `elementId` 가 교차 stroke 와 1:1.
 * 2. **단일 stroke 교차** — 1 stroke 교차 → 단일 dispatch.
 * 3. **영역 외 stroke 0 dispatch** — eraser 가 모든 stroke 와 비교차 → dispatch 0 회.
 * 4. **빈 overlays page** — overlays empty → dispatch 0 회 (early return).
 * 5. **Page not found** — `pageId` 가 Document 에 부재 → dispatch 0 회 (warning log only).
 *
 * # 비검증 영역 (책임 분리)
 *
 * - **`executeRemoveOverlay` outcome** (EphemeralPage NoOp / Element not found NoOp 등) —
 *   `EditorEngineImpl` 의 책임 영역. 본 test 는 ViewModel dispatch 정확성만 검증.
 * - **선분-원 교차 알고리즘 정밀도** — 별도 algorithm test 영역 (현 KDoc DOCUNOTE-51 보존).
 *   본 test 는 fixture 좌표로 교차/비교차를 명백히 분리하여 알고리즘 boundary 회피.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HandwritingViewModelEraserTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var handwritingViewModel: HandwritingViewModel

    /** 본 test fixture 의 단일 PermanentPage id. */
    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        // viewModelScope (Dispatchers.Main) → UnconfinedTestDispatcher 로 교체.
        Dispatchers.setMain(UnconfinedTestDispatcher())

        editorViewModel = mockk(relaxed = true)
        // documentFlow 는 mutable. 각 test 가 startingDocument(...) 헬퍼로 초기화.
        documentFlow = MutableStateFlow(emptyDocument())
        every { editorViewModel.document } returns documentFlow.asStateFlow()

        handwritingViewModel = HandwritingViewModel(editorViewModel)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // Test 1: multi dispatch loop (UDQ-179-2 primary)
    // ========================================

    /**
     * **UDQ-179-2 primary 검증** — 3 stroke 동시 교차 → 각 stroke 별 단일 RemoveOverlay dispatch.
     *
     * fine-grained undo 정합: 단일 사용자 gesture 가 여러 stroke 를 제거하더라도 각 stroke 가
     * 단일 Undo entry 로 등록 가능 (Editor spec v0.6 §5.4 dispatch 정책 정합).
     */
    @Test
    fun `eraseStrokeElementsAt — 다중 교차 stroke 는 각각 RemoveOverlay 개별 dispatch`() = runTest {
        // Arrange — 3 stroke 모두 (0, 0) 영역에서 교차.
        val stroke1 = strokeElementAt(startX = 0, startY = 0, endX = 100, endY = 100)
        val stroke2 = strokeElementAt(startX = 50, startY = 50, endX = 150, endY = 150)
        val stroke3 = strokeElementAt(startX = 20, startY = 20, endX = 80, endY = 80)
        documentFlow.value = documentWithOverlays(listOf(stroke1, stroke2, stroke3))

        // Act — eraser 가 모든 stroke 와 교차하는 충분히 큰 반경.
        handwritingViewModel.eraseStrokeElementsAt(
            pageId = pageId,
            eraserCenterX = 50,
            eraserCenterY = 50,
            eraserRadius = 200
        )

        // Assert — 각 stroke 별 단일 RemoveOverlay dispatch (multi dispatch loop).
        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke1.id))
        }
        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke2.id))
        }
        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke3.id))
        }
        // 총 dispatch 횟수 = 교차 stroke 수.
        verify(exactly = 3) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 2: 단일 stroke 정합
    // ========================================

    @Test
    fun `eraseStrokeElementsAt — 단일 교차 stroke 는 단일 RemoveOverlay dispatch`() = runTest {
        // Arrange — stroke 1 개만 교차 영역에 위치.
        val intersecting = strokeElementAt(startX = 0, startY = 0, endX = 100, endY = 100)
        val outside = strokeElementAt(startX = 10000, startY = 10000, endX = 10100, endY = 10100)
        documentFlow.value = documentWithOverlays(listOf(intersecting, outside))

        // Act
        handwritingViewModel.eraseStrokeElementsAt(
            pageId = pageId,
            eraserCenterX = 50,
            eraserCenterY = 50,
            eraserRadius = 100
        )

        // Assert — intersecting 만 dispatch, outside 는 영향 없음.
        verify(exactly = 1) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, intersecting.id))
        }
        verify(exactly = 0) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, outside.id))
        }
        verify(exactly = 1) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 3: 영역 외 stroke 0 dispatch
    // ========================================

    @Test
    fun `eraseStrokeElementsAt — 모든 stroke 비교차 시 dispatch 0`() = runTest {
        // Arrange — 모든 stroke 가 eraser 와 멀리 떨어진 위치.
        val far1 = strokeElementAt(startX = 10000, startY = 10000, endX = 10100, endY = 10100)
        val far2 = strokeElementAt(startX = 20000, startY = 20000, endX = 20100, endY = 20100)
        documentFlow.value = documentWithOverlays(listOf(far1, far2))

        // Act — eraser 좌표는 (50, 50), 반경 100.
        handwritingViewModel.eraseStrokeElementsAt(
            pageId = pageId,
            eraserCenterX = 50,
            eraserCenterY = 50,
            eraserRadius = 100
        )

        // Assert — RemoveOverlay dispatch 0.
        verify(exactly = 0) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 4: 빈 overlays page
    // ========================================

    @Test
    fun `eraseStrokeElementsAt — 빈 overlays page 는 dispatch 0`() = runTest {
        // Arrange — overlays empty.
        documentFlow.value = documentWithOverlays(emptyList())

        // Act
        handwritingViewModel.eraseStrokeElementsAt(
            pageId = pageId,
            eraserCenterX = 50,
            eraserCenterY = 50,
            eraserRadius = 100
        )

        // Assert — early return path, dispatch 0.
        verify(exactly = 0) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Test 5: Page not found
    // ========================================

    @Test
    fun `eraseStrokeElementsAt — Page not found 시 dispatch 0`() = runTest {
        // Arrange — Document 에 fixture pageId 가 부재 (다른 PageId 의 Page 만 보유).
        val otherPageId = PageId.generate()
        val stroke = strokeElementAt(startX = 0, startY = 0, endX = 100, endY = 100)
        documentFlow.value = documentWithOverlays(
            overlays = listOf(stroke),
            actualPageId = otherPageId
        )

        // Act — 부재 pageId 로 호출.
        handwritingViewModel.eraseStrokeElementsAt(
            pageId = pageId,
            eraserCenterX = 50,
            eraserCenterY = 50,
            eraserRadius = 100
        )

        // Assert — Page 미발견 early return, dispatch 0.
        verify(exactly = 0) {
            editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
        }
    }

    // ========================================
    // Fixture helpers
    // ========================================

    /**
     * 명시 좌표 범위 (Page-local EMU) 의 단일 [StrokeElement] fixture.
     *
     * I-PE1 invariant (bounds.width > 0 && bounds.height > 0) 만족을 위해 endX > startX,
     * endY > startY 를 호출자가 보장해야 합니다. points = (start, end) 2 개 — 선분 교차
     * 알고리즘의 최소 점 수 충족.
     */
    private fun strokeElementAt(
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int
    ): StrokeElement {
        require(endX > startX) { "endX > startX 필요 — I-PE1 정합" }
        require(endY > startY) { "endY > startY 필요 — I-PE1 정합" }

        // NOTE: startX/Y/endX/Y(Int) → RectEMU(Long) cascade로 .toLong() 변환 (164 영역에서 자연 해소).
        return StrokeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = startX.toLong(), top = startY.toLong(), right = endX.toLong(), bottom = endY.toLong()),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f,
            points = listOf(
                StrokePoint(x = startX, y = startY, pressure = 1.0f, timestamp = 0L),
                StrokePoint(x = endX, y = endY, pressure = 1.0f, timestamp = 1L)
            )
        )
    }

    /**
     * 단일 [PermanentPage] 만 보유하는 Document fixture.
     *
     * @param overlays page.overlays 에 등록할 [StrokeElement] 리스트.
     * @param actualPageId 생성된 PermanentPage 의 id. 기본값 = [pageId] (test field).
     *                     Test 5 (Page not found) 만 다른 PageId 지정.
     */
    private fun documentWithOverlays(
        overlays: List<StrokeElement>,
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

    /** 기본 empty Document — setUp 의 documentFlow 초기 값. */
    private fun emptyDocument(): Document = documentWithOverlays(emptyList())
}
