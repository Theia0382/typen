package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.Page
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.PageMargins
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.document.model.ParagraphId
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.TextSelectionUnit
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.domain.handwriting.model.PenType
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.DOUBLE_TAP_SLOP_DP
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.compose.screens.input.nextTapCount
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.input.InputMode
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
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
 * `TextMultiTap` 분기가 경고 로그만 남기는 defensive no-op placeholder 이고 `nextTapCount` 가
 * 결선되지 않아 `GestureContext.tapCount` 가 항상 기본값 1 로 baking 되는 구현에서는 그 상태에서
 * 두 번째 tap 도 `ctx.tapCount == 1` 이라 엔진이 `TextMultiTap` 대신 `TextTap` 을 냈고,
 * `dispatch(MoveCursor)` 만 두 차례 관측되어 `verify(exactly = 1) { dispatch(SelectTextUnitAt(...)) }`
 * 가 실패했다(`Verification failed: call 1 of 1: ... was not called`) — 실측 후 결선을 복원했다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-mdpi")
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
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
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
                match {
                    it is EditorCommand.SelectTextUnitAt && it.pageId == pageId && it.pointPageLocal == expectedPoint &&
                        it.unit == TextSelectionUnit.Sentence && it.basis != null
                }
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
                match {
                    it is EditorCommand.SelectTextUnitAt && it.pageId == pageId && it.pointPageLocal == expectedPoint &&
                        it.unit == TextSelectionUnit.Paragraph && it.basis != null
                }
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
                match {
                    it is EditorCommand.SelectTextUnitAt && it.pageId == pageId && it.pointPageLocal == expectedPoint &&
                        it.unit == TextSelectionUnit.Paragraph && it.basis != null
                }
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
     * G44 mock VM leg — 첫 tap 을 페이지 우측 가장자리 안쪽(x=380, A5 폭 ≈419.5px 안)에, 둘째 tap
     * 을 그로부터 70px 떨어진 우측 회색(x=450, 페이지 밖·노드 폭 600px 안)에 놓는다. 70px 는
     * 사슬 slop([DOUBLE_TAP_SLOP_DP] 100dp = mdpi 100px) 안이라 [nextTapCount] 가 2 를 내고,
     * band-clamp 는 y 만으로 페이지를 hit 시키므로 `resolveHit` 은 `HitTarget.Text` 를 낸다 —
     * 그래서 이 down/up 은 실제로 엔진의 `TextMultiTap(count=2)` 분기까지 도달하고,
     * `ScreenPageMapping.isOutsidePageRect` 가 이 x 를 페이지 사각형 밖으로 판정해 그 안의 null 낙하 경로
     * (else 블록)로 떨어진다. 같은 두 술어(hit null · 페이지 사각형 밖)라
     * `dispatchTapAtScreenPixel` 도 동일하게 낙하해 단일 tap 처분(`collapseSelectionIfActive`
     * + `onTapOutsidePage`)에 이른다. `SelectTextUnitAt` dispatch 는 0 이고, 낙하는 tap 사슬을
     * 잇지 않는다 — 셋째 tap 을 둘째 tap 과 70px(slop 안) 거리의 페이지 안(x=380)에 두어,
     * 낙하가 사슬을 이었다면 tapCount 2 → `SelectTextUnitAt` 이 나와 `MoveCursor` 계수 2 가
     * 깨지도록 판별력을 확보한다.
     *
     * 변이 프로브 — `TextMultiTap` 분기의 null 낙하(else 블록)를 no-op 으로 둔 프로덕션에서는
     * `onTapOutsidePage` 가 0 회로 남아 첫 단언이 RED 다(첫 tap 을 x=300 에 두면 둘째 tap 과
     * 150px 이라 slop 밖 → 단일 tap 경로 → 낙하 부재에도 GREEN 인 vacuous leg 가 된다).
     */
    @Test
    fun `second tap into the right margin within the chain falls back and deactivates the session`() {
        val document = a5PageDoc()
        val edgeInsideX = 380f
        val marginX = 450f
        var onTapOutsidePageCalls = 0
        val harness = host(document, onTapOutsidePage = { onTapOutsidePageCalls++ })

        tapAt(edgeInsideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(marginX, insideY)

        assertThat(onTapOutsidePageCalls).isEqualTo(1)
        assertThat(harness.dispatched.none { it is EditorCommand.SelectTextUnitAt }).isTrue()
        verify(exactly = 1) { harness.editorViewModel.collapseSelectionIfActive() }

        // 낙하는 사슬을 잇지 않는다 — 둘째 tap 과 slop 안(70px)인 이어지는 tap 도 새 사슬(단일 tap)이다.
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(edgeInsideX, insideY)
        assertThat(harness.dispatched.count { it is EditorCommand.MoveCursor }).isEqualTo(2)
        assertThat(harness.dispatched.none { it is EditorCommand.SelectTextUnitAt }).isTrue()
    }

    /**
     * tap 사슬 즉시 소비(ADR-0116) — 첫 tap 뒤 사슬 창 안에서 `pointerKind != Touch` 인 gesture
     * (여기서는 Mouse)가 벌어지면 그 gesture 는 진입 라우팅의 무시(Mouse/Unknown — 엔진 진입 전이 `Idle`)로 끝나
     * tap 사슬의 자연 종료 지점(`EditorInputLayer` 가 tap 으로 끝난 gesture 의 `tapNote` 를 기록하는 곳)을 거치지
     * 않는다. `awaitFirstDown` 직후 사슬을 소비하지 않으면 이 gesture 가 무엇을 했든 stale
     * chain 이 살아남아, 뒤이은 단일 tap 이 부당하게 tapCount 2(`SelectTextUnitAt`)로
     * escalate 한다.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `a mouse gesture within the chain window cuts the tap chain`() {
        val document = a5PageDoc()
        val harness = host(document)

        tapAt(insideX, insideY)
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        composeTestRule.onNodeWithTag(tag).performMouseInput {
            press()
            release()
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(withinChainWindowMillis)
        tapAt(insideX, insideY)

        assertThat(harness.dispatched.count { it is EditorCommand.MoveCursor }).isEqualTo(2)
        assertThat(harness.dispatched.none { it is EditorCommand.SelectTextUnitAt }).isTrue()
    }
}
