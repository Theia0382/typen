package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 페이지 배열 축 화면 결선 — 현재 페이지의 주축 판정과 방향 전환 프로토콜.
 *
 * 실 production [EditorCanvas] 를 축별 실 [ViewportManagerImpl] 두 인스턴스(축 접근자)로 단독 호스팅한다.
 *
 * fixture: 화면 dpi 160(density 1 — 1 px = 5,715 EMU), viewport 2000×1400 px(pivot (1000, 700)), A4 세로
 * page W = 1322.8346 · H = 1870.8661 px. 진입 맞춤 배율 s = min(2000·0.92/W, 1400·0.92/H) = 0.6884512.
 * content 원점(CONTENT_ANCHOR 좌상단)의 화면 위치 = `(0 − offset)·s + P·(1 − s)` — 리터럴은 각 테스트
 * KDoc 의 산식으로 손으로 유도했다. 허용 오차 1 px: 그 노드의 `offset(가시 폭, 가시 높이)` 가 레이아웃에서
 * 정수 px 로 반올림되어(예: 1400/s = 2033.54 → 2034) 화면 위치가 최대 0.5·s px 어긋난다. 판별 대상
 * 값들(옛 변환 · 추종 착지)은 수백 px 떨어져 있다.
 *
 * "새 축 + 옛 변환" 프레임 관측은 레이아웃 단계에서 한다 — 메인 클럭을 한 프레임씩 진행하며 매 프레임 content
 * 노드의 크기(누적 치수 — 축이 정한다)와 화면 위치(변환이 정한다)를 함께 읽는다. 이 계층(Robolectric)에서는
 * draw 단계가 돌지 않아 렌더 파이프라인 기록으로는 프레임을 관측할 수 없다(기록 0건 — 통제 실험).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasPageFlowAxisSwitchGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val viewportW = 2000
    private val viewportH = 1400
    private val managers = PageFlowAxis.entries.associateWith { ViewportManagerImpl(it) }
    private val a4 = PageSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L)

    /**
     * 좌우 현재 페이지 — A4 세로 5장 좌우 배치, page 3 점프 → offsetX = 2W + W/2 − 1000 = 2307.0864, 화면
     * 중앙의 주축 content x = 3307.0864 ∈ page 3 [2645.6692, 3968.504) → 현재 페이지 page 3. 원점 Y(모두 0)로
     * 판정하면 가시 page(x [1853.6, 4758.6] — page 2 · 3 · 4) 중 마지막인 page 4 가 된다.
     */
    @Test
    fun horizontalJump_reportsTargetPageAsCurrent() {
        val doc = buildDocument(5)
        val reported = mutableListOf<PageId>()
        var jump by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            Host {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { managers.getValue(it) },
                    inputCoordinateResolverFor = { managers.getValue(it) },
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    pageFlowAxis = PageFlowAxis.HORIZONTAL,
                    pageJumpRequest = jump,
                    onPageJumpHandled = { jump = null },
                    onCurrentPageChanged = { reported += it },
                    modifier = Modifier.requiredSize(viewportW.dp(), viewportH.dp())
                )
            }
        }
        composeTestRule.waitForIdle()
        assertThat(reported.last()).isEqualTo(doc.pages[0].id)

        jump = doc.pages[2].id
        composeTestRule.waitForIdle()
        assertThat(reported.last()).isEqualTo(doc.pages[2].id)
    }

    /** 상하 현재 페이지(봉인) — 같은 문서를 상하로, page 3 점프 → 화면 중앙 y = 2H + H/2 ∈ page 3 → page 3. */
    @Test
    fun verticalJump_reportsTargetPageAsCurrent() {
        val doc = buildDocument(5)
        val reported = mutableListOf<PageId>()
        var jump by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            Host {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { managers.getValue(it) },
                    inputCoordinateResolverFor = { managers.getValue(it) },
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    pageJumpRequest = jump,
                    onPageJumpHandled = { jump = null },
                    onCurrentPageChanged = { reported += it },
                    modifier = Modifier.requiredSize(viewportW.dp(), viewportH.dp())
                )
            }
        }
        composeTestRule.waitForIdle()
        jump = doc.pages[2].id
        composeTestRule.waitForIdle()
        assertThat(reported.last()).isEqualTo(doc.pages[2].id)
    }

    /**
     * 전환 프로토콜 — A4 세로 3장을 상하로, 복원 앵커 = page 2 중앙(3,780,000, 5,346,000 EMU)으로 진입:
     * 상하 변환 (W/2 − 1000, H + H/2 − 700) = (−338.5827, 2106.299). 좌우로 전환하면 page 2 원점 (W, 0) →
     * 앵커 content (W + W/2, H/2) = (1984.252, 935.433), 변환 (984.252, 235.433), 배율 0.6884512 유지.
     * content 원점 화면 위치 = (−984.252·s + 1000·(1 − s), −235.433·s + 700·(1 − s)) = (−366.06, 56.00).
     * - 전환 뒤 프레임마다: content 노드 크기가 좌우 누적 (3W, H) = (3968.5, 1870.9) 인 프레임은 위치도 전환 값
     *   이다 — 크기가 좌우인데 위치가 옛 변환(544.65, −1232.0)인 프레임이 없다. 관측에 좌우 크기 프레임이
     *   있어야 한다(비공허). 최종 크기가 상하 누적 (W, 3H) 로 남으면 파생 캐시의 축 키 누락이다.
     * - 이탈 캡처가 기록(Record)으로 불린다 — 진입 앵커가 있고 사용자 조작이 없으면 기록하지 않으므로(Retain),
     *   전환이 사용자 변형 래치를 세웠다는 뜻이다. 기록 지점은 page 2.
     */
    @Test
    fun axisSwitch_keepsCenterPointAndScaleInOneFrame() {
        val doc = buildDocument(3)
        val captured = mutableListOf<ViewportAnchor?>()
        val rootPos = AtomicReference(Offset.Zero)
        var axis by mutableStateOf(PageFlowAxis.VERTICAL)
        var hosted by mutableStateOf(true)
        composeTestRule.setContent {
            Host {
                if (hosted) {
                    EditorCanvas(
                        document = doc,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { managers.getValue(it) },
                        inputCoordinateResolverFor = { managers.getValue(it) },
                        positionCalculator = mockk<PositionCalculator>(relaxed = true),
                        pageFlowAxis = axis,
                        restoreAnchor = ViewportAnchor(doc.pages[1].id, 1, PointEMU(3_780_000L, 5_346_000L)),
                        onViewportAnchorCaptured = { captured += it },
                        modifier = Modifier
                            .requiredSize(viewportW.dp(), viewportH.dp())
                            .onGloballyPositioned { rootPos.set(it.positionInRoot()) }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        val before = contentOriginOnScreen(rootPos.get())
        assertThat(before.x.toDouble()).isWithin(TOL).of(544.6465)    // (338.5827·s + 1000·(1 − s))
        assertThat(before.y.toDouble()).isWithin(TOL).of(-1232.0)     // (−2106.299·s + 700·(1 − s))

        composeTestRule.mainClock.autoAdvance = false
        axis = PageFlowAxis.HORIZONTAL
        val frames = List(FRAME_STEPS) {
            composeTestRule.mainClock.advanceTimeByFrame()
            contentAnchorSize() to contentOriginOnScreen(rootPos.get())
        }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val horizontalSized = frames.filter { (size, _) -> abs(size.first - 3968.504) <= 1.0 }
        assertThat(horizontalSized).isNotEmpty()
        horizontalSized.forEach { (_, origin) ->
            assertThat(origin.x.toDouble()).isWithin(TOL).of(-366.0606)
            assertThat(origin.y.toDouble()).isWithin(TOL).of(56.0)
        }
        val size = contentAnchorSize()
        assertThat(size.first.toDouble()).isWithin(1.0).of(3968.504)
        assertThat(size.second.toDouble()).isWithin(1.0).of(1870.8661)
        val after = contentOriginOnScreen(rootPos.get())
        assertThat(after.x.toDouble()).isWithin(TOL).of(-366.0606)
        assertThat(after.y.toDouble()).isWithin(TOL).of(56.0)

        hosted = false
        composeTestRule.waitForIdle()
        assertThat(captured).hasSize(1)
        assertThat(captured.single()!!.pageIndex).isEqualTo(1)
    }

    /**
     * 전환 직후 커서 추종 억제 — 위 문서 · 진입, TextInput, caret 이 page 3 의 page-local (1300~1302, 100~140) px
     * 에 머문 채 좌우로 전환. 추종 키(주축 원점 성분)는 상하 2H → 좌우 2W 로 바뀌지만 전환이 남긴 표지가 그
     * 재시작을 소비해 변환은 전환 값 그대로다(content 원점 화면 (−366.06, 56.00)). 표지가 없으면 caret
     * content x 2W + 1302 = 3947.67 이 여백 밴드 오른쪽 3320.585(가시 왼쪽 531.716 + 2905.072 − 116.203)
     * 밖이라 offsetX 가 984.252 + 627.08 = 1611.336 으로 옮겨진다.
     */
    @Test
    fun axisSwitch_doesNotFollowCaretOnAnotherPage() {
        val doc = buildDocument(3)
        val caretPage = doc.pages[2]
        val engine = caretEngine { _ -> CaretPosition(caretPage.id, pxRect(1300f, 100f, 1302f, 140f), 0L) }
        val rootPos = AtomicReference(Offset.Zero)
        var axis by mutableStateOf(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            Host {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { managers.getValue(it) },
                    inputCoordinateResolverFor = { managers.getValue(it) },
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    cursor = Cursor(paragraphIdOf(caretPage), 0),
                    layoutEngine = engine,
                    pageFlowAxis = axis,
                    restoreAnchor = ViewportAnchor(doc.pages[1].id, 1, PointEMU(3_780_000L, 5_346_000L)),
                    modifier = Modifier
                        .requiredSize(viewportW.dp(), viewportH.dp())
                        .onGloballyPositioned { rootPos.set(it.positionInRoot()) }
                )
            }
        }
        composeTestRule.waitForIdle()
        axis = PageFlowAxis.HORIZONTAL
        composeTestRule.waitForIdle()

        val after = contentOriginOnScreen(rootPos.get())
        assertThat(after.x.toDouble()).isWithin(TOL).of(-366.0606)
        assertThat(after.y.toDouble()).isWithin(TOL).of(56.0)
    }

    /**
     * 표지가 정당한 추종을 삼키지 않는다 — caret 이 page 1 (10~12, 100~140) px 일 때 전환(page 1 원점 주축
     * 성분은 두 축 모두 0 이라 키 불변 — 표지는 소비되지 않고 남는다). 그 뒤 한 글자 입력으로 caret 이 page 1
     * (10~12, 300~340) px 로 옮겨 키가 바뀌면 추종이 발화한다: 가로 여백 밴드 왼쪽 647.919 > 10 → offsetX =
     * 984.252 + (10 − 647.919) = 346.333, 세로는 밴드 [0, 1870.87] 안이라 235.433 유지. content 원점 화면 x =
     * −346.333·s + 1000·(1 − s) = 73.115. 대조 leg: 입력 전(전환 직후)은 전환 값 그대로 −366.06.
     */
    @Test
    fun axisSwitchMark_doesNotSwallowNextFollow() {
        val doc = buildDocument(3)
        val firstPage = doc.pages[0]
        var cursor by mutableStateOf(Cursor(paragraphIdOf(firstPage), 0))
        val engine = caretEngine { offset ->
            val top = if (offset == 0) 100f else 300f
            CaretPosition(firstPage.id, pxRect(10f, top, 12f, top + 40f), 0L)
        }
        val rootPos = AtomicReference(Offset.Zero)
        var axis by mutableStateOf(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            Host {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { managers.getValue(it) },
                    inputCoordinateResolverFor = { managers.getValue(it) },
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    cursor = cursor,
                    layoutEngine = engine,
                    pageFlowAxis = axis,
                    restoreAnchor = ViewportAnchor(doc.pages[1].id, 1, PointEMU(3_780_000L, 5_346_000L)),
                    modifier = Modifier
                        .requiredSize(viewportW.dp(), viewportH.dp())
                        .onGloballyPositioned { rootPos.set(it.positionInRoot()) }
                )
            }
        }
        composeTestRule.waitForIdle()
        axis = PageFlowAxis.HORIZONTAL
        composeTestRule.waitForIdle()
        assertThat(contentOriginOnScreen(rootPos.get()).x.toDouble()).isWithin(TOL).of(-366.0606)

        cursor = Cursor(paragraphIdOf(firstPage), 1)
        composeTestRule.waitForIdle()
        val after = contentOriginOnScreen(rootPos.get())
        assertThat(after.x.toDouble()).isWithin(TOL).of(73.1154)
        assertThat(after.y.toDouble()).isWithin(TOL).of(56.0)
    }

    /**
     * 한 장 문서의 전환 뒤 교차축 크기 변화 — A4 세로 1장을 상하로 진입(맞춤 · 중앙: 변환 (W/2 − 1000, H/2 − 700)
     * = (−338.583, 235.433)), 좌우로 전환(page 1 중앙 앵커 → 같은 변환)한 뒤 page 높이를 2H = 3741.732 px 로
     * 늘린다. 한 장이면 두 축의 누적 치수가 (W, H) 로 같아 전환이 누적 치수로는 재-clamp 를 재발화시키지 않는다
     * — 적용 축 키가 재발화시켜 직전 교차축 크기 보관소를 좌우 스냅숏(H)으로 바꿔야, 높이 변화에서 교차축 중심축
     * 보정이 걸린다: offsetY = 235.433 + (2H − H)/2 = 1170.866(교차축 pan 밴드 [235.43, 2106.30] 안) → content
     * 원점 화면 y = −1170.866·s + 700·(1 − s) = −588.0. 보관소가 상하 스냅숏(W)으로 남으면 축이 달라 보정 없이
     * plain clamp — offsetY 235.433 → 화면 y 56.0. 주축(가로)은 page 폭 불변이라 화면 x 544.65 그대로.
     */
    @Test
    fun axisSwitch_singlePage_keepsCrossCenterAxisOnNextExtentChange() {
        assertCrossCenterAxisKeptAfterSwitch(pageCount = 1)
    }

    /**
     * 대조 — 두 장이면 전환이 누적 치수(상하 (W, 2H) → 좌우 (2W, H))를 바꿔 재-clamp 가 재발화한다. 같은 조작
     * (진입 변환 · 앵커 page 1 중앙 · 높이 2H)에서 같은 값 −588.0 · 544.65 다.
     */
    @Test
    fun axisSwitch_twoPages_keepsCrossCenterAxisOnNextExtentChange() {
        assertCrossCenterAxisKeptAfterSwitch(pageCount = 2)
    }

    private fun assertCrossCenterAxisKeptAfterSwitch(pageCount: Int) {
        val docId = DocumentId.generate()
        val pageIds = List(pageCount) { PageId.generate() }
        var doc by mutableStateOf(buildDocument(docId, pageIds, a4))
        val rootPos = AtomicReference(Offset.Zero)
        var axis by mutableStateOf(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            Host {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { managers.getValue(it) },
                    inputCoordinateResolverFor = { managers.getValue(it) },
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    pageFlowAxis = axis,
                    modifier = Modifier
                        .requiredSize(viewportW.dp(), viewportH.dp())
                        .onGloballyPositioned { rootPos.set(it.positionInRoot()) }
                )
            }
        }
        composeTestRule.waitForIdle()
        axis = PageFlowAxis.HORIZONTAL
        composeTestRule.waitForIdle()
        val switched = contentOriginOnScreen(rootPos.get())
        assertThat(switched.x.toDouble()).isWithin(TOL).of(544.6465)   // 338.583·s + 1000·(1 − s)
        assertThat(switched.y.toDouble()).isWithin(TOL).of(56.0)       // −235.433·s + 700·(1 − s)

        doc = buildDocument(docId, pageIds, PageSize(widthEmu = 7_560_000L, heightEmu = 21_384_000L))
        composeTestRule.waitForIdle()
        val after = contentOriginOnScreen(rootPos.get())
        assertThat(after.x.toDouble()).isWithin(TOL).of(544.6465)
        assertThat(after.y.toDouble()).isWithin(TOL).of(-588.0)
    }

    @androidx.compose.runtime.Composable
    private fun Host(content: @androidx.compose.runtime.Composable () -> Unit) {
        Box(modifier = Modifier.requiredSize(viewportW.dp(), viewportH.dp())) { content() }
    }

    @androidx.compose.runtime.Composable
    private fun Int.dp() = with(LocalDensity.current) { this@dp.toDp() }

    /** content 원점(CONTENT_ANCHOR 좌상단)의 EditorCanvas 기준 화면 위치. */
    private fun contentOriginOnScreen(canvasRoot: Offset): Offset {
        val coords = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates
        return coords.localToRoot(Offset.Zero) - canvasRoot
    }

    /** content 노드의 layout 크기(변환 이전 px). */
    private fun contentAnchorSize(): Pair<Int, Int> {
        val size = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.size
        return size.width to size.height
    }

    private fun caretEngine(at: (Int) -> CaretPosition): LayoutEngine {
        val engine = mockk<LayoutEngine>(relaxed = true)
        every { engine.resolveCaretPosition(any(), any(), any(), any()) } answers { at(thirdArg()) }
        return engine
    }

    /** page-local px 사각형 → EMU (1 px = 5,715 EMU). */
    private fun pxRect(left: Float, top: Float, right: Float, bottom: Float) = RectEMU(
        left = (left * EMU_PER_PX).toLong(),
        top = (top * EMU_PER_PX).toLong(),
        right = (right * EMU_PER_PX).toLong(),
        bottom = (bottom * EMU_PER_PX).toLong()
    )

    private fun paragraphIdOf(page: Page): ParagraphId = (page as PermanentPage).flow.paragraphs.first().id

    private fun buildDocument(pageCount: Int): Document =
        buildDocument(DocumentId.generate(), List(pageCount) { PageId.generate() }, a4)

    /** 문서 id · page id 를 고정한 채 용지 크기만 바꾼 문서를 다시 만들 수 있게 한다(같은 문서의 편집 재방출). */
    private fun buildDocument(docId: DocumentId, pageIds: List<PageId>, pageSize: PageSize): Document {
        val pages = pageIds.map { pageId ->
            val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            PermanentPage(
                id = pageId,
                pageSettings = PageSettings(pageSize = pageSize, margins = PageMargins.DEFAULT_40MM),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = docId, pages = pages, metadata = null)
    }

    private companion object {
        const val TOL = 1.0
        const val FRAME_STEPS = 6
        const val EMU_PER_PX = 5715f
    }
}
