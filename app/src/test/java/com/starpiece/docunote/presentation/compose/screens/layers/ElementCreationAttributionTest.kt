package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import io.mockk.verify
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * element 생성/삭제 attribution 가드 — element 생성(도형·손글씨) / eraser 삭제의 owner page 귀속이
 * **그린 band**(firstHit.pageId) 와 일치함을 봉인한다.
 *
 * # 검증 축 (AC1)
 *
 * `cursor.pageId ≠ 터치 band` fixture 에서 실 [EditorInputLayer] pointerInput pump 를 pointer
 * 주입으로 구동해, 생성 helper 가 dispatch 하는 targetPageId 를 관측한다:
 *
 * - **도형**([ShapeViewModel.commitShape]) — commitShape 이 받는 `targetPageId`.
 * - **손글씨**([HandwritingViewModel.endLiveStroke]) — endLiveStroke 의 `targetPageId`.
 * - **eraser**([HandwritingViewModel.eraseStrokeElementsAt]) — eraseStrokeElementsAt 의 `pageId`.
 *
 * # oracle 원칙 (독립 리터럴 + pre-fix RED)
 *
 * 기대값은 **터치가 떨어진 band = `document.pages[1].id`** 로, fixture 로부터 직접 얻은 독립
 * 리터럴이다 (생성 seam 의 산식을 재유도하지 않는다). 실 [ViewportManagerImpl] resolver 가 주입
 * 터치 좌표를 page1 band 로 사상하므로 firstHit.pageId=page1 이 production 경로에서 산출된다.
 *
 * pre-fix 는 세 call-site 가 cursor.pageId(=page0) 로 귀속하므로 관측 pageId=page0 ≠ page1 →
 * RED. 생성/삭제 owner 를 firstHit.pageId(그린 band) 로 교정한 후 GREEN.
 *
 * # 하네스
 *
 * IDENTITY transform (scale=1) → content pixel == content 좌표. 노드 크기를 [LocalDensity] 로
 * px 고정해 density 무관하게 주입 좌표가 정확히 content px 가 되도록 한다. dpi=72 에서 A5 page0
 * 높이(px)는 약 595px 이므로 y≈800px 주입은 page1 band 에 사상된다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1000dp-h1600dp")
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

    private fun cursorOnPage0(document: Document): Cursor {
        val page0 = document.pages[0] as PermanentPage
        return Cursor(
            pageId = page0.id,
            paragraphId = page0.flow.paragraphs.first().id,
            charOffset = 0
        )
    }

    @Test
    fun `shape creation attributes owner to touched band not cursor page`() {
        val document = twoA5PageDoc()
        val cursor = cursorOnPage0(document)
        val expectedBand = document.pages[1].id

        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        hostAndDrag(
            document = document,
            cursor = cursor,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(),
            shapeViewModel = shapeVm,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        // commitShape 은 그린 band(page1) 로 정확히 1회 호출된다 (owner=band). pre-fix 는
        //   cursor page(page0) 로 호출되어 이 검증이 no-match RED.
        verify(exactly = 1) { shapeVm.commitShape(expectedBand) }
    }

    @Test
    fun `stroke creation attributes owner to touched band not cursor page`() {
        val document = twoA5PageDoc()
        val cursor = cursorOnPage0(document)
        val expectedBand = document.pages[1].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        hostAndDrag(
            document = document,
            cursor = cursor,
            inputMode = InputMode.HandwritingInput,
            penConfig = PenConfig(penType = PenType.PEN),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        // endLiveStroke 은 그린 band(page1) targetPageId 로 정확히 1회 호출된다 (owner=band).
        verify(exactly = 1) { hwVm.endLiveStroke(expectedBand, any(), any(), any()) }
    }

    @Test
    fun `eraser erases strokes on touched band not cursor page`() {
        val document = twoA5PageDoc()
        val cursor = cursorOnPage0(document)
        val expectedBand = document.pages[1].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        hostAndDrag(
            document = document,
            cursor = cursor,
            inputMode = InputMode.HandwritingInput,
            penConfig = PenConfig(penType = PenType.ERASER),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        // eraseStrokeElementsAt 은 그린 band(page1) pageId 로 (첫 프레임 포함) 호출된다.
        //   pre-fix 는 cursor page(page0) 로 호출되어 이 검증이 no-match RED.
        verify(atLeast = 1) { hwVm.eraseStrokeElementsAt(expectedBand, any(), any(), any()) }
    }

    /**
     * 실 [EditorInputLayer] 를 px 고정 노드에 호스팅하고 down→move→up 을 주입해 생성/삭제 helper
     * 를 구동한다. [ViewportManagerImpl] 을 실 resolver 로 결합(band-resolution 실 구동).
     */
    private fun hostAndDrag(
        document: Document,
        cursor: Cursor,
        inputMode: InputMode,
        penConfig: PenConfig,
        shapeViewModel: ShapeViewModel?,
        handwritingViewModel: HandwritingViewModel,
        editorViewModel: EditorViewModel
    ) {
        val viewportManager = ViewportManagerImpl()
        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            // 부모 Box 를 px 고정 → 내부 fillMaxSize 노드가 정확히 그 px 를 채운다(density 무관).
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    document = document,
                    cursor = cursor,
                    inputMode = inputMode,
                    fingerAsPenEnabled = true,
                    penConfig = penConfig,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    shapeViewModel = shapeViewModel,
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            moveBy(Offset(10f, 10f))
            up()
        }
        composeTestRule.waitForIdle()
    }
}
