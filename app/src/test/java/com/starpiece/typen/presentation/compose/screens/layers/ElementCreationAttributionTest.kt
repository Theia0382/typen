package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.Page
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.PageMargins
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.domain.handwriting.model.PenType
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * element 생성/삭제 attribution 가드 — element 생성(도형·손글씨) / eraser 삭제의 owner page 귀속이
 * **그린 band**(firstHit.pageId) 와 일치함을 봉인한다.
 *
 * # 검증 축
 *
 * 실 [EditorInputLayer] pointerInput pump 를 pointer 주입으로 구동해, 생성 helper 가 owner 를
 * 각인/dispatch 하는 pageId 를 관측한다:
 *
 * - **도형**([ShapeViewModel.startDrawing]) — owner 는 그리기 시작에서 각인된다(확정 함수는 page 인자를 받지
 *   않는다) — startDrawing 이 받는 `ownerPageId`.
 * - **손글씨**([HandwritingViewModel.startLiveStroke]) — owner 는 획 시작에서 각인된다(확정 함수는 page 인자를 받지
 *   않는다) — startLiveStroke 가 받는 `ownerPageId`.
 * - **eraser**([HandwritingViewModel.eraseStrokeElementsAt]) — eraseStrokeElementsAt 의 `pageId`.
 * - **eraser 시각 커서**([HandwritingViewModel.updateEraserCursor]) — 같은 입력 프레임의 지우기 호출과 **같은 인자**
 *   (pageId / center / radius)로 각인되는가(손가락 지우개는 손가락 판정이 잉크로 날 때까지 지우기를 미뤄 재생하므로 호출
 *   시점은 다를 수 있어도 인자 짝은 같다) + up 프레임의
 *   [HandwritingViewModel.clearEraserCursor]. 시각=히트 동일 값 소비가 코드 인접성이
 *   아니라 관측으로 봉인된다.
 *
 * # oracle 원칙 (독립 리터럴 + 판별 속성)
 *
 * 기대값은 **터치가 떨어진 band = `document.pages[1].id`** 로, fixture 로부터 직접 얻은 독립
 * 리터럴이다 (생성 seam 의 산식을 재유도하지 않는다). 실 [ViewportManagerImpl] resolver 가 주입
 * 터치 좌표(y≈800px)를 page0(A5, ~595px) 를 넘어 page1 band 로 사상하므로 firstHit.pageId=page1 이
 * production 경로에서 산출된다.
 *
 * 판별 속성: 생성/삭제 owner 를 firstHit.pageId(그린 band) 가 아닌 다른 page(예: 첫 page 나 편집
 * 커서 page)로 귀속하면 관측 pageId ≠ page1 로 이 가드가 실패한다.
 *
 * # 하네스
 *
 * IDENTITY transform (scale=1) → screen pixel == content 좌표. 노드 크기를 [LocalDensity] 로
 * px 고정해 density 무관하게 주입 좌표가 정확히 content px 가 되도록 한다. dpi=72 에서 A5 page0
 * 높이(px)는 약 595px 이므로 y≈800px 주입은 page1 band 에 사상된다. 손가락 펜 켬의 손가락은 slop 이내 짧은 끌기를 tap 으로
 * 판정하므로(잉크를 거둔다) 주입 끌기는 slop 을 넘는 (40, 40) px 다 — 끝점 (340, 840) 도 page1 band 안이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class ElementCreationAttributionTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"

    // 노드 px 크기 — page1 band 를 덮도록 page0(A5, ~595px) 높이 + 여유.
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // 주입 down 좌표(px) — page0(A5) 높이(약 595px)를 넘어 page1 band 로 사상.
    private val downX = 300f
    private val downY = 800f

    private fun twoA5PageDoc(): Document {
        val page0 = a5Page(PageId.generate())
        val page1 = a5Page(PageId.generate())
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page0, page1), metadata = null)
    }

    private fun a5Page(pageId: PageId): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    @Test
    fun `shape creation attributes owner to touched band not cursor page`() {
        val document = twoA5PageDoc()
        val expectedBand = document.pages[1].id

        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(),
            shapeViewModel = shapeVm,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        // startDrawing 은 그린 band(page1) 를 owner 로 정확히 1회 각인한다 (owner=band). 확정 함수(commitShape)는
        //   page 인자를 받지 않으므로 owner 의 관측 지점은 시작(startDrawing)이다. 판별 대상은 실 EditorInputLayer
        //   pointer pump 가 owner 를 그린 밴드로 판정하는가 — 잘못된 소스(cursor page0) 각인 시
        //   startDrawing(page0, …) 로 관측돼 이 검증이 no-match RED.
        verify(exactly = 1) { shapeVm.startDrawing(expectedBand, any()) }
        // commitShape 은 인자 없이 정확히 1회 호출된다 — dispatch target 은 각인된 상태에서만 읽힌다.
        verify(exactly = 1) { shapeVm.commitShape() }
    }

    @Test
    fun `stroke creation attributes owner to touched band not cursor page`() {
        val document = twoA5PageDoc()
        val expectedBand = document.pages[1].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.PEN),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        // startLiveStroke 은 그린 band(page1) 를 owner 로 정확히 1회 각인한다 (owner=band). 확정 함수(endLiveStroke)는
        //   page 인자를 받지 않으므로 owner 의 관측 지점은 시작(startLiveStroke)이다. 판별 대상은 실 EditorInputLayer
        //   pointer pump 가 owner 를 그린 밴드로 판정하는가 — 잘못된 소스(cursor page0) 각인 시
        //   startLiveStroke(page0, …) 로 관측돼 이 검증이 no-match RED.
        verify(exactly = 1) { hwVm.startLiveStroke(expectedBand, any()) }
        // endLiveStroke 은 page 인자 없이(penType · color · baseWidth 만) 정확히 1회 호출된다 — dispatch
        //   target 은 각인된 상태에서만 읽힌다.
        verify(exactly = 1) { hwVm.endLiveStroke(any(), any(), any()) }
    }

    @Test
    fun `eraser erases strokes on touched band not cursor page`() {
        val document = twoA5PageDoc()
        val expectedBand = document.pages[1].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.ERASER),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        // eraseStrokeElementsAt 은 그린 band(page1) pageId 로 (첫 프레임 포함) 호출된다.
        //   잘못된 소스(cursor page0)로 귀속하면 eraseStrokeElementsAt(page0, …) 로 관측돼 이 검증이 no-match RED.
        verify(atLeast = 1) { hwVm.eraseStrokeElementsAt(expectedBand, any(), any(), any()) }
    }

    /**
     * 지우개 시각 커서의 핵심 주장(**시각=히트 동일 값 소비**)을 각인 사슬에서 봉인한다 — draw 본체
     * ([drawEraserCursorContent]) 가 받은 값을 옳게 그리는가는 별개 축이며, 여기서는 그 값이
     * `eraseStrokeElementsAt` 에 넘어간 값과 **같은 인자**로 각인되는지를 실 pointer pump 로
     * 관측한다. 산식 이중화 0 이라는 주장이 코드 인접성이라는 사람 규율에만 의존하지 않게 한다.
     *
     * 아울러 drag 종료(up) 프레임의 [HandwritingViewModel.clearEraserCursor] 호출을 함께 단언해,
     * 커서가 gesture 종료 후에도 남는 잔상 회귀를 차단한다.
     */
    @Test
    fun `eraser cursor is stamped with the very arguments passed to erase and cleared on up`() {
        val document = twoA5PageDoc()
        val expectedBand = document.pages[1].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        // PageId 는 value class 라 mockk capture 가 underlying String 으로 언박싱한다(실측) —
        //   owner 동일성은 mockk 자체 matcher(verify)로 관측하고, capture 는 값이 데이터 클래스인
        //   좌표·반경 축에만 쓴다.
        val eraseX = mutableListOf<Long>()
        val eraseY = mutableListOf<Long>()
        val eraseR = mutableListOf<Long>()
        every {
            hwVm.eraseStrokeElementsAt(any(), capture(eraseX), capture(eraseY), capture(eraseR))
        } returns Unit

        val cursorCenters = mutableListOf<PointEMU>()
        val cursorRadii = mutableListOf<Long>()
        every {
            hwVm.updateEraserCursor(any(), capture(cursorCenters), capture(cursorRadii))
        } returns Unit

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.ERASER),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        // owner 축 — **전 호출**이 그린 band(page1) 로 일어난다. 회수 일치(exactly = 캡처 수)로
        //   "일부만 band" 를 배제한다(mockk 의 neq 는 value class 인자에서 언박싱 비대칭으로
        //   오작동하므로 쓰지 않는다 — 실측).
        assertThat(cursorCenters).isNotEmpty()
        assertThat(cursorCenters).hasSize(eraseX.size)
        verify(exactly = eraseX.size) { hwVm.eraseStrokeElementsAt(expectedBand, any(), any(), any()) }
        verify(exactly = cursorCenters.size) { hwVm.updateEraserCursor(expectedBand, any(), any()) }

        // 좌표·반경 축 — 두 호출이 같은 입력 프레임의 인자로 짝지어 일어나고 인자가 완전 동치(손가락 지우개는 손가락
        //   판정이 잉크로 날 때까지 지우기를 미뤄 재생하지만 재생 순서가 입력 순서라 i 번째 짝이 그대로 맞는다).
        //   본 하네스의 주입(down→move→up)은 밴드를 이탈하지 않으므로 1:1 이다.
        cursorCenters.indices.forEach { i ->
            assertThat(cursorCenters[i].x).isEqualTo(eraseX[i])
            assertThat(cursorCenters[i].y).isEqualTo(eraseY[i])
            assertThat(cursorRadii[i]).isEqualTo(eraseR[i])
        }
        // up 프레임에서 커서가 내려간다(잔상 차단).
        verify(atLeast = 1) { hwVm.clearEraserCursor() }
    }

    /**
     * 실 [EditorInputLayer] 를 px 고정 노드에 호스팅하고 down→move→up 을 주입해 생성/삭제 helper
     * 를 구동한다. [ViewportManagerImpl] 을 실 resolver 로 결합(band-resolution 실 구동).
     */
    private fun hostAndDrag(
        document: Document,
        inputMode: InputMode,
        penConfig: PenConfig,
        shapeViewModel: ShapeViewModel?,
        handwritingViewModel: HandwritingViewModel,
        editorViewModel: EditorViewModel
    ) {
        // EditorInputLayer 잉크 경로의 디버그 로그 분기가 이 레이어에 첫 VM selection
        //   read 를 만든다. relaxed mock 은 StateFlow<Selection> 반환을
        //   스스로 유도하지 못하므로 여기서 명시 스텁한다.
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            // 부모 Box 를 px 고정 → 내부 fillMaxSize 노드가 정확히 그 px 를 채운다(density 무관).
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = inputMode,
                    fingerAsPenEnabled = true,
                    penConfig = penConfig,
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    shapeViewModel = shapeViewModel,
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            moveBy(Offset(40f, 40f))
            up()
        }
        composeTestRule.waitForIdle()
    }
}
