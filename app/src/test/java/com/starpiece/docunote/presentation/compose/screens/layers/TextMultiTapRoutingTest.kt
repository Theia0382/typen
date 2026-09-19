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
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.docunote.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Rule
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.runner.RunWith

/**
 * `TextMultiTap` 라우팅 결선(G35) — 실 [EditorInputLayer] pointerInput pump 를 호스팅하고
 * `EditorViewModel` 은 mockk 로 `dispatch`/`lastOutcome` 만 관측한다. 탭 사슬은
 * [nextTapCount]·`viewConfiguration.doubleTap{MinTime,Timeout}Millis` 를 그대로 타므로, 개별
 * gesture 사이 `mainClock.advanceTimeBy` 로 사슬 창 안 간격을 흘려보낸다(tap 사슬은 `pointerInput`
 * 스코프에 생존하므로 프렐류드·임의 tap 뒤 다음 down 도 이 창 안에 들면 사슬이 이어진다).
 *
 * G44 의 mock VM leg(미발생 다중 tap 폴백)도 이 파일이 담당한다.
 *
 * # pre-fix RED
 *
 * S6 이전에는 `TextMultiTap` 분기가 `Log.w` 만 남기는 defensive no-op placeholder(S2)였고,
 * `GestureContext.tapCount` 도 항상 기본값 1 로 baking 됐다(`nextTapCount` 미결선) — 그 상태에서는
 * 두 번째 tap 도 `ctx.tapCount == 1` 이라 엔진이 `TextMultiTap` 대신 `TextTap` 을 냈고,
 * `dispatch(MoveCursor)` 만 두 차례 관측되어 `verify(exactly = 1) { dispatch(SelectTextUnitAt(...)) }`
 * 가 실패했다(`Verification failed: call 1 of 1: ... was not called`) — 실측 후 결선을 복원했다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-mdpi")
class TextMultiTapRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // page0(A5, dpi=72 에서 높이 약 595px) 안쪽 점.
    private val insideX = 300f
    private val insideY = 300f

    // 노드 안(0~1200px) · page 영역(0~약 595px) 밖 — 어떤 page 로도 hit 되지 않음.
    private val outsideX = 300f
    private val outsideY = 900f

    // 사슬 창 안(≥40, ≤300 기본값) 간격.
    private val withinChainWindowMillis = 100L

    private fun a5PageDoc(): Document {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = Document.createEmpty().pages.first().let { (it as PermanentPage).flow },
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
    }

    private fun pxToEmu(px: Float): Long = Math.round(px * 12_700.0)

    /** End 핸들 원 중심이 정확히 (screenX, screenY) 에 오도록 anchor 를 역산한다(size 25 半 12.5). */
    private fun endHandleAnchorsAt(pageId: PageId, screenX: Float, screenY: Float): SelectionHandleAnchors {
        val anchorX = screenX - 12.5f
        val anchorY = screenY - 12.5f
        val anchorPoint = PointEMU(pxToEmu(anchorX), pxToEmu(anchorY))
        return SelectionHandleAnchors(
            start = PageAnchoredPoint(pageId, PointEMU(0L, 0L)),
            end = PageAnchoredPoint(pageId, anchorPoint),
            startFocusRef = PageAnchoredPoint(pageId, PointEMU(0L, 0L)),
            endFocusRef = PageAnchoredPoint(pageId, anchorPoint)
        )
    }

    private class Harness(
        val editorViewModel: EditorViewModel,
        val dispatched: MutableList<EditorCommand>,
        var anchorsProvider: () -> SelectionHandleAnchors?
    )

    private fun host(
        document: Document,
        lastOutcome: ExecutionOutcome = ExecutionOutcome.Success,
        selection: Selection = Selection.collapsed(Cursor(ParagraphId.generate(), 0)),
        onTapOutsidePage: () -> Unit = {}
    ): Harness {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow(lastOutcome).asStateFlow()
        every { editorViewModel.selection } returns MutableStateFlow(selection).asStateFlow()
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers { dispatched.add(firstArg()) }
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)
        val viewportManager = ViewportManagerImpl()
        val harness = Harness(editorViewModel, dispatched) { null }

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(),
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    onTapOutsidePage = onTapOutsidePage,
                    selectionHandleAnchorsProvider = { harness.anchorsProvider() },
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        return harness
    }

    private fun tapAt(x: Float, y: Float) {
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(x, y))
            up()
        }
        composeTestRule.waitForIdle()
    }

    private fun moveBeyondSlopFrom(x: Float, y: Float) {
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(x, y))
            moveBy(Offset(40f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `second tap within the chain window dispatches SelectTextUnitAt sentence literal`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id
        val harness = host(document)

        tapAt(insideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(insideX, insideY)

        val expectedPoint = PointEMU(3_810_000L, 3_810_000L)
        verify(exactly = 1) {
            harness.editorViewModel.dispatch(
                EditorCommand.SelectTextUnitAt(pageId, expectedPoint, TextSelectionUnit.Sentence)
            )
        }
        assertThat(harness.dispatched.count { it is EditorCommand.MoveCursor }).isEqualTo(1)
    }

    @Test
    fun `third tap within the chain window dispatches SelectTextUnitAt paragraph literal`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id
        val harness = host(document)

        tapAt(insideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(insideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(insideX, insideY)

        val expectedPoint = PointEMU(3_810_000L, 3_810_000L)
        verify(exactly = 1) {
            harness.editorViewModel.dispatch(
                EditorCommand.SelectTextUnitAt(pageId, expectedPoint, TextSelectionUnit.Paragraph)
            )
        }
    }

    /** 창 밖(대조 leg) — 둘째 tap 이 doubleTapTimeoutMillis 를 넘겨 사슬이 끊기면 여전히 MoveCursor(tapCount=1). */
    @Test
    fun `second tap beyond the chain window stays a single tap`() {
        val document = a5PageDoc()
        val harness = host(document)
        val doubleTapTimeoutMillis = android.view.ViewConfiguration.getDoubleTapTimeout().toLong()

        tapAt(insideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)
        tapAt(insideX, insideY)

        assertThat(harness.dispatched.count { it is EditorCommand.MoveCursor }).isEqualTo(2)
        assertThat(harness.dispatched.none { it is EditorCommand.SelectTextUnitAt }).isTrue()
    }

    /**
     * 트리플탭 보호 — 둘째 tap(더블탭 성립) 뒤 provider 가 end 핸들 원 중심을 셋째 down 지점에
     * 놓아도(hit = SelectionHandle) 이동 0 up 은 `SelectTextUnitAt(Paragraph)` 를 낸다(핸들
     * 드래그로 오인되지 않는다) — 트리플탭 보호는 엔진의 Up 판정이 맡는다(hit 단계 skip 없음).
     */
    @Test
    fun `third tap landing on a handle without movement still selects paragraph not a handle grab`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id
        val harness = host(document)

        tapAt(insideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(insideX, insideY)

        // 둘째 tap(더블탭) 성립 뒤 핸들이 셋째 down 지점과 정확히 겹치도록 provider 를 바꾼다.
        harness.anchorsProvider = { endHandleAnchorsAt(pageId, insideX, insideY) }
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(insideX, insideY)

        val expectedPoint = PointEMU(3_810_000L, 3_810_000L)
        verify(exactly = 1) {
            harness.editorViewModel.dispatch(
                EditorCommand.SelectTextUnitAt(pageId, expectedPoint, TextSelectionUnit.Paragraph)
            )
        }
        verify(exactly = 0) { harness.editorViewModel.dispatch(match { it is EditorCommand.AlignSelectionFocus }) }
    }

    /**
     * 같은 조건에서 slop 을 넘겨 이동하면(핸들 위 move) 핸들 드래그로 라우팅된다
     * (`AlignSelectionFocus` 1회) — tapCount 는 이 분기에 영향을 주지 않는다(Move 는 tapCount
     * 무관).
     */
    @Test
    fun `move beyond slop on the same handle grabs it instead of multi-tapping`() {
        val document = a5PageDoc()
        val pageId = document.pages.first().id
        val harness = host(
            document,
            selection = Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(ParagraphId.generate(), 5))
        )

        tapAt(insideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(insideX, insideY)

        harness.anchorsProvider = { endHandleAnchorsAt(pageId, insideX, insideY) }
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        // 첫째·둘째 tap(더블탭)까지는 tap 경로다 — 이 시점 이후(셋째 gesture, move)에 새로
        //   dispatch 되는 명령만 판별력이 있다(둘째 tap 자체가 SelectTextUnitAt(Sentence) 를
        //   이미 정당하게 낸다).
        val dispatchedBeforeThirdGesture = harness.dispatched.size
        moveBeyondSlopFrom(insideX, insideY)

        verify(exactly = 1) {
            harness.editorViewModel.dispatch(match { it is EditorCommand.AlignSelectionFocus })
        }
        val afterThirdGesture = harness.dispatched.drop(dispatchedBeforeThirdGesture)
        assertThat(afterThirdGesture.none { it is EditorCommand.SelectTextUnitAt }).isTrue()
    }

    /**
     * G44 mock VM leg — 지점 기반 선택이 미발생(hit null, 문서 세로 extent 밖)이면 같은 두
     * 술어로 단일 tap 처분(`collapseSelectionIfActive` + `onTapOutsidePage`)에 낙하한다.
     * `SelectTextUnitAt` dispatch 는 0 이고, 낙하도 tap 사슬을 잇지 않는다.
     */
    @Test
    fun `second tap outside any page falls back to a single tap and does not extend the chain`() {
        val document = a5PageDoc()
        var onTapOutsidePageCalls = 0
        val harness = host(document, onTapOutsidePage = { onTapOutsidePageCalls++ })

        tapAt(insideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(outsideX, outsideY)

        assertThat(onTapOutsidePageCalls).isEqualTo(1)
        assertThat(harness.dispatched.none { it is EditorCommand.SelectTextUnitAt }).isTrue()
        verify(exactly = 1) { harness.editorViewModel.collapseSelectionIfActive() }

        // 낙하는 사슬을 잇지 않는다 — 이어지는 tap 은 새 사슬(단일 tap)이다.
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(insideX, insideY)
        assertThat(harness.dispatched.count { it is EditorCommand.MoveCursor }).isEqualTo(2)
    }
}
