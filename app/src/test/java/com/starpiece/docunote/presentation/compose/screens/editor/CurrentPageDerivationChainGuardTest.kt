package com.starpiece.docunote.presentation.compose.screens.editor

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-228 T3 — currentPage 파생 사슬 + 통지 횟수 회귀 가드 (AC1/AC3).
 *
 * "currentPage 상수 고정" 동형 결함(파생이 항상 같은 값에 머물거나, 상향 통지가 발화하지 않거나,
 * 경계 교차마다 중복 발화하는 결함)의 재유입을 3 갈래 오라클로 차단한다.
 *
 * - (a) [Selected semantics 전환 오라클][사이드바 항목의 Selected semantics 가 페이지 경계 교차에 맞춰 전환된다]
 *   — 실 [com.starpiece.docunote.presentation.compose.screens.EditorScreenHost] 조립 위, 3-페이지
 *   정적 문서에서 사이드바 클릭 점프 전/후 `ITEM_PREFIX+N` 노드의 [SemanticsProperties.Selected] 값을
 *   대조한다.
 * - (b) [자동 스크롤 오라클][가시 수용량을 초과하는 페이지로 pan 이 사이드바를 자동 스크롤한다]
 *   — 패널(120dp 폭) 항목 높이(aspectRatio 0.7 → 폭 120dp 기준 약 171dp)로는 root 1280dp 에서
 *   6~7 항목이 동시 가시라, 3-페이지 fixture 로는 스크롤량이 항상 0(vacuous). 12-페이지 fixture 로
 *   분리해 "점프 전 화면 밖(미조립)이던 항목이 점프 후 [assertIsDisplayed]" 를 오라클로 쓴다.
 * - (c) [발화 횟수 오라클][경계 교차 1회당 onCurrentPageChanged 가 정확히 1회 발화한다]
 *   — [EditorScreenHost] 를 거치지 않고 실 프로덕션 [EditorCanvas] 를 단독 호스팅해([PageJumpEffectGateGuardTest]
 *   동형 기법) `onCurrentPageChanged` 콜백 자체를 직접 관측한다 — `PageThumbnailPanel` 의
 *   `SideEffect` recomposition 카운터가 제거된(Stage 4 §2.4.5) 이후의 대체 관측(R7)이다. 오라클은
 *   수신한 [PageId] 목록의 항등 비교(구조적) 이며, 좌표 리터럴을 다시 계산하지 않는다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
class CurrentPageDerivationChainGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    // ============================================================
    // (a) — Selected semantics 전환 (실 EditorScreenHost, 3-페이지)
    // ============================================================

    @Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
    @Test
    fun `사이드바 클릭 점프가 Selected semantics 를 대상 항목으로 전환한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        // 진입 직후 — top-pinned 초기 배치가 page1 을 뷰포트 세로 중앙점에 포함시킨다
        //   (EditorCanvas 최초 컴포지션 currentVisiblePageId 파생, §2.4.4). item1 Selected.
        assertSelected(pageNumber = 1, expected = true, phase = "진입 직후")
        assertSelected(pageNumber = 2, expected = false, phase = "진입 직후")

        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "2").performClick()
        composeTestRule.waitForIdle()

        // 점프 후 — page2 가 세로 중앙 → item2 로 전환, item1 은 해제(§2.3.4 D3=B 자기정합).
        assertSelected(pageNumber = 1, expected = false, phase = "점프 후")
        assertSelected(pageNumber = 2, expected = true, phase = "점프 후")
    }

    private fun assertSelected(pageNumber: Int, expected: Boolean, phase: String) {
        val node = composeTestRule
            .onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + pageNumber.toString())
            .fetchSemanticsNode()
        val actual = node.config.getOrNull(SemanticsProperties.Selected)
        assertWithMessage(
            "$phase — ITEM_PREFIX+$pageNumber 의 Selected semantics 가 기대($expected) 와 다르다 " +
                "(실측=$actual)"
        ).that(actual).isEqualTo(expected)
    }

    // ============================================================
    // (b) — 자동 스크롤 (실 EditorScreenHost, 12-페이지 — 가시 수용량 초과 fixture)
    // ============================================================

    @Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
    @Test
    fun `가시 수용량을 초과하는 페이지로 pan 하면 사이드바가 자동 스크롤한다`() {
        val pageCount = 12
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = pageCount)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val lastItemTag = PageThumbnailPanelTestTags.ITEM_PREFIX + pageCount.toString()

        // 전제 — 패널 가시 수용량(6~7 항목)을 넘는 마지막 항목은 진입 직후 미조립(화면 밖)이다.
        assertWithMessage(
            "전제 — $lastItemTag 가 진입 직후 이미 조립돼 있다 (12-페이지 fixture 가 가시 수용량을 " +
                "충분히 넘지 못한 것으로 보인다 — vacuous 스크롤 오라클 위험)"
        ).that(composeTestRule.onAllNodesWithTag(lastItemTag).fetchSemanticsNodes()).isEmpty()

        // pan 으로 최하단(clamp maxOffsetY) 도달 → currentPage 가 마지막 페이지로 경계 교차 다회.
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val cumulativeHeightPx = pageCount * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        composeTestRule.onRoot().performTouchInput {
            swipe(
                start = Offset(touchX, viewportRect.top + viewportRect.height - 20f),
                end = Offset(touchX, viewportRect.top + viewportRect.height - 20f - (cumulativeHeightPx + viewportRect.height)),
                durationMillis = 300
            )
        }
        composeTestRule.waitForIdle()
        // 자동 스크롤 애니메이션(LazyColumn.animateScrollToItem) 진행 — mainClock 명시 구동.
        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(lastItemTag).assertIsDisplayed()
    }

    // ============================================================
    // (c) — 발화 횟수 (실 프로덕션 EditorCanvas 단독 호스팅, PageJumpEffectGateGuardTest 동형)
    // ============================================================

    private class NoOpRenderingPipeline : RenderingPipeline {
        override fun renderPage(
            canvas: Canvas,
            document: Document,
            page: Page,
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun renderDocument(
            document: Document,
            mediaContext: RenderMediaContext,
            onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
            onPageEnd: (page: Page, pageIndex: Int) -> Unit
        ) { /* no-op */ }

        override fun renderViewport(
            canvas: Canvas,
            document: Document,
            viewportPages: List<PageViewport>,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<ElementId>
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    @Config(manifest = Config.NONE, sdk = [33], qualifiers = "mdpi")
    @Test
    fun `경계 교차 1회당 onCurrentPageChanged 가 정확히 1회 발화한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 4)
        val pageIds = document.pages.map { it.id }
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        val recordedPages = mutableListOf<PageId>()
        var pageJumpRequest by mutableStateOf<PageId?>(null)

        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(width = 500.dp, height = 250.dp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = null,
                    layoutEngine = null,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    pageJumpRequest = pageJumpRequest,
                    onPageJumpHandled = { pageJumpRequest = null },
                    onCurrentPageChanged = { recordedPages.add(it) }
                )
            }
        }
        composeTestRule.waitForIdle()

        // 최초 컴포지션 — page1 이 (top-pinned) 세로 중앙점을 포함해 정확히 1 회 발화.
        assertWithMessage("최초 컴포지션 발화 목록 불일치").that(recordedPages).containsExactly(pageIds[0])

        // 경계 교차 1 — page2 로 점프. 정확히 1 회 추가 발화(중복·미발화 아님).
        pageJumpRequest = pageIds[1]
        composeTestRule.waitForIdle()
        assertWithMessage("page2 점프 후 발화 목록 불일치")
            .that(recordedPages).containsExactly(pageIds[0], pageIds[1]).inOrder()

        // 경계 교차 2 — page4(bottom-pin clamp 경유)로 점프. 정확히 1 회 추가 발화.
        pageJumpRequest = pageIds[3]
        composeTestRule.waitForIdle()
        assertWithMessage("page4 점프 후 발화 목록 불일치")
            .that(recordedPages).containsExactly(pageIds[0], pageIds[1], pageIds[3]).inOrder()

        // 경계 교차 3 — page3 로 역방향 점프. 정확히 1 회 추가 발화.
        pageJumpRequest = pageIds[2]
        composeTestRule.waitForIdle()
        assertWithMessage("page3 점프 후 발화 목록 불일치")
            .that(recordedPages).containsExactly(pageIds[0], pageIds[1], pageIds[3], pageIds[2]).inOrder()
    }
}
