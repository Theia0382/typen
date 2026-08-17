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
 * - **(a) Selected semantics 전환 오라클** — 실 [EditorScreenHost] 조립 위, 3-페이지 정적
 *   문서에서 `ITEM_PREFIX+N` 노드의 [SemanticsProperties.Selected] 값을 대조한다. 진입 직후
 *   상태는 폴백(`currentPageId == null` → 인덱스 1)과 구별되지 않으므로 오라클이 아니며,
 *   판별은 **최하단 pan 후 item3 전환** 과 **클릭 점프 후 item2 전환** 두 지점이 진다 — 둘 다
 *   폴백 상수로는 성립하지 않는다.
 * - **(b) 자동 스크롤 오라클** — 패널(120dp 폭) 항목 높이(aspectRatio 0.7 → 폭 120dp 기준 약
 *   171dp)로는 root 1280dp 에서 6~7 항목이 동시 가시라, 3-페이지 fixture 로는 스크롤량이 항상
 *   0(vacuous). 12-페이지 fixture 로 분리해 "pan 전 화면 밖(미조립)이던 항목이 pan 후
 *   [assertIsDisplayed]" 를 오라클로 쓴다.
 * - **(c) 발화 횟수 오라클** — [EditorScreenHost] 를 거치지 않고 실 프로덕션 [EditorCanvas] 를
 *   단독 호스팅해([com.starpiece.docunote.presentation.compose.screens.PageJumpEffectGateGuardTest]
 *   동형 기법) `onCurrentPageChanged` 콜백 자체를 직접 관측한다 — `PageThumbnailPanel` 의
 *   `SideEffect` recomposition 카운터가 제거된 이후의 대체 관측(R7)이다.
 *
 *   **검출 범위는 발화 횟수·순서·중복 없음에 한정된다** — 기대 목록이 요청한 [PageId] 목록과
 *   같으므로, 이 leg 단독으로는 "뷰포트 파생값 통지" 와 "요청 echo 통지" 를 구별하지 못한다.
 *   파생 경유 자체의 판별은 pan 을 쓰는 (a)·(b) 가 진다.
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

        // 진입 직후 상태는 **폴백과 구별되지 않는다** — EditorScreen 은 currentPageId 가 null
        //   (미상향)이면 1-based 인덱스를 1 로 폴백하므로, 상향 통지가 전면 파손돼도 item1
        //   Selected 는 참이다. 따라서 이 시점은 오라클이 아니라 사전 상태 확인일 뿐이다.
        assertSelected(pageNumber = 1, expected = true, phase = "진입 직후(폴백과 미구별)")

        // 판별 1 — pan 으로 최하단까지 이동. 파생이 실제로 뷰포트를 따라간다면 마지막 page 가
        //   세로 중앙에 오므로 item3 으로 전환된다. 폴백 상수(1)로는 절대 성립하지 않는다.
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        composeTestRule.onRoot().performTouchInput {
            swipe(
                start = Offset(touchX, viewportRect.top + viewportRect.height - 20f),
                end = Offset(
                    touchX,
                    viewportRect.top + viewportRect.height - 20f - (cumulativeHeightPx + viewportRect.height)
                ),
                durationMillis = 300
            )
        }
        composeTestRule.waitForIdle()
        assertSelected(pageNumber = 3, expected = true, phase = "최하단 pan 후")
        assertSelected(pageNumber = 1, expected = false, phase = "최하단 pan 후")

        // 판별 2 — 사이드바 클릭 점프가 반대 방향으로도 파생을 옮긴다.
        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "2").performClick()
        composeTestRule.waitForIdle()

        // 점프 후 — page2 가 세로 중앙 → item2 로 전환, 나머지는 해제(§2.3.4 D3=B 자기정합).
        assertSelected(pageNumber = 1, expected = false, phase = "점프 후")
        assertSelected(pageNumber = 2, expected = true, phase = "점프 후")
        assertSelected(pageNumber = 3, expected = false, phase = "점프 후")
    }

    // ============================================================
    // (d) — bottom-pin × 파생 currentPage 조합 (방침-8, R10)
    // ============================================================

    /**
     * bottom-pin(마지막 page 점프가 viewport 하한에 걸리는 경우) 에서 파생 currentPage 가 탭한
     * 페이지와 달라지는 경계를 (a) 의 [assertSelected] 오라클로 봉인한다. clamp 자체의 offsetY
     * 리터럴은 [com.starpiece.docunote.presentation.rendering.ViewportManagerTest] 의
     * `computePageJumpTransform to last page clamps to bottom pin maxOffsetY` 가 이미 순수
     * 단위로 진다(무수정 재사용) — 이 leg 는 그 clamp 결과가 사이드바 하이라이트까지 실제로
     * 전파돼 "탭한 page 가 아니라 뷰포트 중앙에 실제로 걸린 page 가 강조된다" 는 D4=A 의미상
     * 수용된 설계 귀결(Planning §2.3.4, `SidebarPageJumpGuardTest` 클래스 KDoc "경계 케이스
     * 범위" 참조)이 조용히 깨지지 않는지를 본다.
     *
     * # 기하 — 이종 높이([PageNavigationGuardHarness.buildDocumentWithPageHeights])
     *
     * page1/page2 는 표준 높이([PageNavigationGuardHarness.PAGE_HEIGHT_PX], 900), page3(탭
     * 대상, 마지막)만 [shortLastPageHeightPx](200)로 짧다 — cumulative = 2000. 가장 큰 페이지가
     * 여전히 표준 900 이므로 [PageNavigationGuardHarness.assertFitScaleIsOne] 를 무수정으로
     * 재사용해도 fitScale=1.0 전제가 그대로 성립한다.
     *
     * # 손계산 (R8, `viewportRect.height` 는 실측값 v — 프로덕션 clamp/jump 함수 미호출)
     *
     * bottom-pin 후 offsetY = maxOffsetY = cumulative − v, 그 중앙점 = maxOffsetY + v/2 =
     * cumulative − v/2. page3(탭 대상) 범위는 `[1800, 2000)`, page2 범위는 `[900, 1800)` —
     * 중앙점이 page3 범위 안에 남으려면 v/2 ≤ 200 이어야 하는데,
     * [PageNavigationGuardHarness.assertFitScaleIsOne] 전제가 이미 v ≥ 900/0.92 ≈ 978 을
     * 강제하므로(위 fitScale 단언) v/2 ≥ 489 > 200 이 항상 성립해 중앙점은 page3 범위를 벗어난다.
     * 반대쪽 경계(중앙점 ≥ page2 top = 900 ⟺ v/2 ≤ 1100)까지 함께 고정해야 기대 인덱스 2 가
     * 전제만으로 닫힌다 — 아래 전제 단언 3종(항목 수 · 하한 · 상한)이 이 산식을 실측으로
     * 재확인한다.
     */
    @Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
    @Test
    fun `bottom-pin 점프에서 파생 currentPage 는 탭한 마지막 페이지가 아니라 실제로 중앙에 걸린 페이지로 강조된다`() {
        val shortLastPageHeightPx = 200f
        val document = PageNavigationGuardHarness.buildDocumentWithPageHeights(
            PageNavigationGuardHarness.PAGE_HEIGHT_PX,
            PageNavigationGuardHarness.PAGE_HEIGHT_PX,
            shortLastPageHeightPx
        )
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        // 손계산 리터럴(cumulative)이 선 기하 전제를 실측에 결속한다 — 패널 항목이 3개를 넘으면
        //   (예: reflow 가 EphemeralPage 를 끼워 넣으면) cumulative 리터럴이 조용히 표류한다.
        assertWithMessage("전제 — 패널 항목이 정확히 3개여야 아래 cumulative 리터럴이 실 기하와 일치한다")
            .that(
                composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "4")
                    .fetchSemanticsNodes()
            ).isEmpty()

        val cumulativeHeightPx = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + shortLastPageHeightPx
        assertWithMessage(
            "전제 — cumulative($cumulativeHeightPx) 가 viewport(${viewportRect.height}) 보다 " +
                "커야 pan clamp(bottom-pin) regime 이 성립한다"
        ).that(cumulativeHeightPx > viewportRect.height).isTrue()
        assertWithMessage(
            "전제 — v/2(${viewportRect.height / 2f}) 가 짧은 마지막 페이지 높이($shortLastPageHeightPx) " +
                "를 넘어야 bottom-pin 중앙점이 page3 범위 밖(page2 안)으로 밀려난다"
        ).that(viewportRect.height / 2f > shortLastPageHeightPx).isTrue()
        // 상한 — 중앙점(cumulative − v/2) 이 page2 top(=900) 아래로 내려가지 않아야 기대 인덱스
        //   2 가 전제 사슬만으로 닫힌다. v 가 이보다 크면 중앙점이 page1 로 밀려 RED 가 나는데,
        //   이 단언이 없으면 실패 메시지가 원인을 지목하지 못한다.
        assertWithMessage(
            "전제 — v/2(${viewportRect.height / 2f}) 가 page2 범위 두께 + 짧은 마지막 페이지 " +
                "(${PageNavigationGuardHarness.PAGE_HEIGHT_PX + shortLastPageHeightPx}) 이하여야 " +
                "bottom-pin 중앙점이 page2 범위 안에 머문다"
        ).that(
            viewportRect.height / 2f <= PageNavigationGuardHarness.PAGE_HEIGHT_PX + shortLastPageHeightPx
        ).isTrue()

        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "3").performClick()
        composeTestRule.waitForIdle()

        assertSelected(
            pageNumber = 2,
            expected = true,
            phase = "bottom-pin 점프 후(page3 탭, 파생은 중앙에 걸린 page2)"
        )
        assertSelected(
            pageNumber = 3,
            expected = false,
            phase = "bottom-pin 점프 후(page3 탭, 파생은 중앙에 걸린 page2)"
        )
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

        // 경계 교차 2 — 마지막 page 로 점프. 정확히 1 회 추가 발화.
        //   (이 fixture 가 bottom-pin clamp 를 실제로 타는지는 이 leg 가 확인하지 않는다 —
        //    clamp 리터럴 봉인은 ViewportManagerTest T6 ②-b 소관이다.)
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
