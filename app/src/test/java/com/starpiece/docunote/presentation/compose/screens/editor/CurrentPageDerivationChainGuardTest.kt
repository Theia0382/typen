package com.starpiece.docunote.presentation.compose.screens.editor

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
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * currentPage 파생 사슬 + 통지 횟수 회귀 가드.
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

        // 점프 후 — page2 가 세로 중앙 → item2 로 전환, 나머지는 해제.
        assertSelected(pageNumber = 1, expected = false, phase = "점프 후")
        assertSelected(pageNumber = 2, expected = true, phase = "점프 후")
        assertSelected(pageNumber = 3, expected = false, phase = "점프 후")
    }

    // ============================================================
    // (d) — 짧은 마지막 page 점프 × 파생 currentPage 조합
    // ============================================================

    /**
     * 마지막 page 가 viewport 높이의 절반보다 짧아도 그 page 로 점프하면 page 가 세로 중앙에 놓이고,
     * 파생 currentPage 가 탭한 page 로 강조됨을 (a) 의 [assertSelected] 오라클로 봉인한다 — 주축
     * clamp 밴드 `[−v/2, cumulative − v/2]` 는 화면 중앙이 문서 안이기만 하면 되므로 끝 page 점프를
     * 끌어올리지 않는다. 점프 결과가 사이드바 하이라이트까지 실제로 전파돼 "뷰포트 중앙에 실제로
     * 걸린 page 가 강조된다" 는 파생 의미가 탭 대상과 일치하는지를 본다. 점프 offsetY 리터럴은
     * [com.starpiece.docunote.presentation.rendering.ViewportManagerTest] 의
     * `computePageJumpTransform to last page centers it without clamp` 가 순수 단위로 진다.
     *
     * # 기하 — 이종 높이([PageNavigationGuardHarness.buildDocumentWithPageHeights])
     *
     * page1/page2 는 표준 높이([PageNavigationGuardHarness.PAGE_HEIGHT_PX], 900), page3(탭
     * 대상, 마지막)만 [shortLastPageHeightPx](200)로 짧다 — cumulative = 2000. 가장 큰 페이지가
     * 여전히 표준 900 이므로 [PageNavigationGuardHarness.assertFitScaleIsOne] 를 무수정으로
     * 재사용해도 fitScale=1.0 전제가 그대로 성립한다.
     *
     * # 손계산 (`viewportRect.height` 는 실측값 v — 프로덕션 clamp/jump 함수 미호출)
     *
     * page3 점프 목표 offsetY = 1800 + (200 − v)/2 = 1900 − v/2. 주축 clamp 밴드
     * `[−v/2, 2000 − v/2]` 안이다(하한: 1900 ≥ 0, 상한: 1900 ≤ 2000 — v 와 무관하게 성립). 그 화면
     * 중앙점 = offsetY + v/2 = 1900 은 page3 범위 `[1800, 2000)` 안이라 파생 currentPage 는 page3 다.
     * 짧은 page 가 viewport 절반보다 짧다는 조건(v/2 > 200)은 아래 전제 단언이 실측으로 확인한다 —
     * 끝 page 를 viewport 하변에 붙이는 배치였다면 중앙점이 page2 로 밀려나는 경계 조건이다.
     */
    @Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
    @Test
    fun `짧은 마지막 페이지로 점프하면 그 페이지가 세로 중앙에 와 파생 currentPage 가 탭한 페이지로 강조된다`() {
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
        assertWithMessage(
            "전제 — v/2(${viewportRect.height / 2f}) 가 짧은 마지막 페이지 높이($shortLastPageHeightPx) " +
                "를 넘어야 끝 page 를 viewport 하변에 붙이는 배치와 세로 중앙 배치가 다른 page 를 강조한다"
        ).that(viewportRect.height / 2f > shortLastPageHeightPx).isTrue()

        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "3").performClick()
        composeTestRule.waitForIdle()

        assertSelected(
            pageNumber = 3,
            expected = true,
            phase = "짧은 마지막 page 점프 후(page3 탭, 중앙점 1900 은 page3 안)"
        )
        assertSelected(
            pageNumber = 2,
            expected = false,
            phase = "짧은 마지막 page 점프 후(page3 탭, 중앙점 1900 은 page3 안)"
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

    @Config(manifest = Config.NONE, sdk = [33], qualifiers = "mdpi")
    @Test
    fun `경계 교차 1회당 onCurrentPageChanged 가 정확히 1회 발화한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 4)
        val pageIds = document.pages.map { it.id }
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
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

        // 최초 컴포지션 — page1 이 (첫 page 세로 중앙 진입이라) 세로 중앙점을 포함해 정확히 1 회 발화.
        assertWithMessage("최초 컴포지션 발화 목록 불일치").that(recordedPages).containsExactly(pageIds[0])

        // 경계 교차 1 — page2 로 점프. 정확히 1 회 추가 발화(중복·미발화 아님).
        pageJumpRequest = pageIds[1]
        composeTestRule.waitForIdle()
        assertWithMessage("page2 점프 후 발화 목록 불일치")
            .that(recordedPages).containsExactly(pageIds[0], pageIds[1]).inOrder()

        // 경계 교차 2 — 마지막 page 로 점프. 정확히 1 회 추가 발화.
        //   (점프 offsetY 리터럴 봉인은 ViewportManagerTest 의
        //    `computePageJumpTransform to last page centers it without clamp` 소관이다.)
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
