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
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.Page
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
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
import com.starpiece.typen.core.document.testing.TestBodies

/**
 * 잉크 스트로크 시작의 선택 접기 가드 (S1~S4) — 펜 down 은 무엇을 그리기 전에 텍스트 선택을 접는다.
 *
 * `EditorInputLayer` 의 진입 라우팅이 엔진 진입 전이로 손글씨 · 지우개 경로를 고르면, 그 경로는 그리기를 시작하기 전에
 * `editorViewModel.collapseSelectionIfActive()` 를 1회 부른다 — 실 [EditorInputLayer] pointerInput pump 로 관측한다. 이 호출은
 * 그리기 경로의 page hit · 시작 게이트 · ERASER 분기보다 앞이라 page 밖 펜 down · 지우개 drag 시작까지 선택 접기 범위를 덮는다.
 *
 * S1~S3 세 건은 손가락 펜 켬(`fingerAsPenEnabled = true`)의 손가락 down 이다 — 엔진 진입 판정이 손글씨로 보내는 손가락이다.
 * 스타일러스 · 지우개 입력의 down 이 같은 잉크 경로에서 선택을 접는 것은 `EntryRoutingTest` 가 `MotionEvent` 툴 타입 주입으로
 * 잰다. S4 는 손가락 펜 꺼짐의 순수 tap 이 엔진 펌프로 가 선택 접기를 부르지 않음을 보이는 대조군이다(아무 down 에나
 * 부르지 않는다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class StrokeDownSelectionCollapseGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // page(A5, dpi=72 에서 높이 약 595px) 안쪽 점.
    private val insideX = 300f
    private val insideY = 300f

    // 노드 안(0~1200px) · page 영역(0~약 595px) 밖 — 어떤 page 로도 hit 되지 않는 펜 down.
    private val outsideX = 300f
    private val outsideY = 900f

    private fun a5PageDoc(): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
    }

    @Test
    fun `S1 touch down inside a page collapses selection exactly once when finger-as-pen is enabled`() {
        hostAndDown(
            fingerAsPenEnabled = true,
            penConfig = PenConfig(),
            downX = insideX,
            downY = insideY
        ) { editorViewModel, handwritingViewModel ->
            verify(exactly = 1) { editorViewModel.collapseSelectionIfActive() }
            // page 안 도달 증거 — PEN 갈래는 firstHit 성립 후 startLiveStroke 로 진입한다.
            verify(exactly = 1) { handwritingViewModel.startLiveStroke(any(), any()) }
        }
    }

    @Test
    fun `S2 touch down outside any page collapses selection exactly once when finger-as-pen is enabled`() {
        hostAndDown(
            fingerAsPenEnabled = true,
            penConfig = PenConfig(),
            downX = outsideX,
            downY = outsideY
        ) { editorViewModel, handwritingViewModel ->
            verify(exactly = 1) { editorViewModel.collapseSelectionIfActive() }
            // page 밖 미도달 증거 — firstHit 이 null 이라 PEN/ERASER 두 갈래 모두 startLiveStroke
            //   에 이르지 못한다(선택 접기는 page hit 판정보다 앞이라 여전히 1회 발화).
            verify(exactly = 0) { handwritingViewModel.startLiveStroke(any(), any()) }
        }
    }

    @Test
    fun `S3 eraser drag start collapses selection exactly once when finger-as-pen is enabled`() {
        hostAndDown(
            fingerAsPenEnabled = true,
            penConfig = PenConfig(penType = PenType.ERASER),
            downX = insideX,
            downY = insideY
        ) { editorViewModel, handwritingViewModel ->
            verify(exactly = 1) { editorViewModel.collapseSelectionIfActive() }
            // ERASER 갈래 도달 증거 — startLiveStroke 는 미도달(0 회), 대신 first-frame 지우개 커서가 발화한다
            //   (지우개 처리기 도달 판별). 손가락 지우개는 손가락 판정 전까지 지우기를 미루므로 down 만으로는 아직 지우지 않는다.
            verify(exactly = 0) { handwritingViewModel.startLiveStroke(any(), any()) }
            verify(exactly = 1) { handwritingViewModel.updateEraserCursor(any(), any(), any()) }
            verify(exactly = 0) { handwritingViewModel.eraseStrokeElementsAt(any(), any(), any(), any()) }
        }
    }

    @Test
    fun `S4 plain tap without finger-as-pen never reaches the stroke path (control)`() {
        hostAndDown(
            fingerAsPenEnabled = false,
            penConfig = PenConfig(),
            downX = insideX,
            downY = insideY,
            alsoUp = true
        ) { editorViewModel, _ -> verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() } }
    }

    /**
     * 실 [EditorInputLayer] 를 px 고정 노드에 호스팅하고 down(옵션 up)을 주입한다.
     * [ElementCreationAttributionTest.hostAndDrag] 하네스 원형(px 고정 · `IDENTITY` transform ·
     * 실 [ViewportManagerImpl]).
     */
    private fun hostAndDown(
        fingerAsPenEnabled: Boolean,
        penConfig: PenConfig,
        downX: Float,
        downY: Float,
        alsoUp: Boolean = false,
        verifyBlock: (EditorViewModel, HandwritingViewModel) -> Unit
    ) {
        val document = a5PageDoc()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        // 잉크 경로의 디버그 로그 분기가 이 레이어에 첫 VM selection read 를 만든다.
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = fingerAsPenEnabled,
                    penConfig = penConfig,
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            if (alsoUp) up()
        }
        composeTestRule.waitForIdle()

        verifyBlock(editorViewModel, handwritingViewModel)
    }
}
