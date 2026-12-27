package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.typen.presentation.compose.screens.PageThumbnailPanelTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 사이드바 클릭 점프 + 직후 pan 유지 + 부팅 직후 도달 회귀 가드
 * (AC1/AC2(a)/AC3).
 *
 * # 3 leg 구성
 *
 * 실 [EditorScreenHost] 조립 위에서 3페이지 **정적** 문서(성장 불필요 — [PageNavigationGuardHarness.buildStaticDocument]) 를
 * 부팅한다.
 *
 * - **leg 0** (AC2(a)) — 부팅 직후 pan 으로 최하단(주축 clamp 상한 `cumulative − viewportHeight/2`
 *   — 문서 아래 끝이 화면 세로 중앙) 도달. document 가 전혀 바뀌지 않는 시나리오라 stale document
 *   축과 무관하다([PageNavigationGuardHarness] KDoc "페이지 기하" 산식 그대로 성립).
 * - **leg 1** (AC1) — `PageThumbnailPanelTestTags.ITEM_PREFIX + "2"` 클릭 → 세로 중앙
 *   점프 (JUMP-Y) 의 post-clamp 위치로 이동해야 한다. 사이드바 결선을 no-op(선택 콜백이
 *   로그만 남기고 요청을 하향시키지 않는 형태)으로 되돌리면 CONTENT_ANCHOR 가 leg 0 위치에서
 *   전혀 움직이지 않는(이동 0) RED 로 재현된다.
 * - **leg 2** (AC1 "점프 직후 pan 유지") — 점프 직후 소폭 pan 이 점프 위치를 기준으로 누적되는지
 *   본다. leg 1 이 실패하면 Truth 가 즉시 throw 해 이 코드에 도달하지 않으므로, leg 2 의 판정은
 *   leg 1 GREEN 을 전제로 성립한다.
 *
 * # 경계 케이스 범위
 *
 * leg 1 의 대상(`ITEM_PREFIX+2`, 3-페이지 fixture 의 중간 page)은 clamp-접촉 케이스가 아니다 —
 * "전제" 단언이 그 조건 자체를 스스로 확인한다. 주축 clamp 밴드
 * `[−viewportHeight/2, cumulative − viewportHeight/2]` 는 화면 중앙이 문서 안이기만 하면 되므로
 * 첫 · 끝 page 점프도 그 page 를 세로 중앙에 둔다 — 끝 page 점프의 리터럴 봉인은
 * `ViewportManagerTest` 의 `computePageJumpTransform to last page centers it without clamp` 가
 * 순수 단위로 담당한다.
 *
 * # 오라클 — 손계산 리터럴
 *
 * 세로 중앙 배치 산식 `offsetY = pageTop + (pageHeight − viewportHeight) / 2` 를 그대로
 * 재구현하지 않고, 이 클래스가 손으로 계산한 리터럴 산출 과정을 주석에 남긴다 — 검증 대상
 * 함수(`ViewportCalculator.computePageJumpTransform`)를 호출해 기대값을 만들지 않는다.
 *
 * # pre-fix RED 재현 절차
 *
 * `EditorScreen.kt` 의 `PageThumbnailPanel(onPageSelected = ...)` 결선을 no-op(요청을 하향시키지
 * 않고 로그만 남기는 형태)으로 되돌리면 이 클래스가 RED 로 재현된다. 되돌릴 지점은 사이드바
 * 선택 → `pageJumpRequest` 하향 한 곳이다.
 *
 * RED 형상: leg 1 의 root Y 가 leg 0 종료 위치(clamp 최하단)에서 **전혀 변하지 않는다**(이동 0).
 * 재실측 때도 "leg 1 실측 root Y == leg 0 종료 root Y" 의 일치를 함께 확인해야 증적이 유효하다 —
 * 실패 메시지가 두 값을 나란히 출력한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class SidebarPageJumpGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `사이드바 클릭이 점프하고 직후 pan 이 위치를 유지한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        // 누적 높이 = 3 × 900 + page 사이 간격 2 × 9.448819 = 2718.898.
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + 2 * PageNavigationGuardHarness.PAGE_GAP_PX

        // leg 0 (AC2(a)) — 부팅 직후 pan 으로 최하단 도달. 주축 clamp 밴드 (scale 무관):
        //   [minOffsetY, maxOffsetY] = [−viewportHeight/2, cumulative − viewportHeight/2] — 화면
        //   세로 중앙이 문서 안. 최하단에서 문서 아래 끝(2718.898)이 화면 세로 중앙에 온다.
        val minOffsetY = -viewportRect.height / 2f
        val maxOffsetY = cumulativeHeightPx - viewportRect.height / 2f
        val expectedRootYAtBottom = viewportRect.top - maxOffsetY
        composeTestRule.onRoot().performTouchInput {
            swipe(
                start = Offset(touchX, viewportRect.top + viewportRect.height - 20f),
                end = Offset(touchX, viewportRect.top + viewportRect.height - 20f - (cumulativeHeightPx + viewportRect.height)),
                durationMillis = 300
            )
        }
        composeTestRule.waitForIdle()
        val anchorAfterLeg0 = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "leg 0(AC2(a)) — 부팅 직후 pan 이 최하단(clamp maxOffsetY=$maxOffsetY) 에 도달하지 못했다. " +
                "실측 root Y=${anchorAfterLeg0.y}, 기대 root Y=$expectedRootYAtBottom"
        ).that(anchorAfterLeg0.y.toDouble()).isWithin(1.0).of(expectedRootYAtBottom.toDouble())

        // leg 1 (AC1) — ITEM_PREFIX+2(1-based, document.pages[1]) 클릭 → 세로 중앙 점프.
        //   손계산: pageTop(document.pages[1]) = 1×(PAGE_HEIGHT_PX + PAGE_GAP_PX) = 909.448819.
        //   JUMP-Y raw = pageTop + (PAGE_HEIGHT_PX − viewportHeightPx) / 2
        //             = 909.448819 + (900 − viewportHeightPx) / 2.
        //   clamp [minOffsetY, maxOffsetY] 안에 드는지는 아래 전제 단언으로 확인한다(클램프 접촉 시
        //   이 리터럴 산식이 무효).
        val pageTopOfPage2 = PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX
        val jumpRawOffsetY = pageTopOfPage2 +
            (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f
        assertWithMessage(
            "전제 — JUMP-Y raw($jumpRawOffsetY) 가 clamp 범위 [$minOffsetY, $maxOffsetY] 안이어야 한다 — " +
                "이 고정 fixture 는 clamp-접촉 케이스가 아니며, 벗어나면 아래 손계산 리터럴이 무효다"
        ).that(jumpRawOffsetY in minOffsetY..maxOffsetY).isTrue()
        val expectedJumpOffsetY = jumpRawOffsetY
        val expectedRootYAfterJump = viewportRect.top - expectedJumpOffsetY

        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "2").performClick()
        composeTestRule.waitForIdle()
        val anchorAfterLeg1 = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "DOCUNOTE-228 증상 1 — 사이드바 항목 클릭이 뷰포트를 이동시키지 못한다 " +
                "(사이드바 선택 → pageJumpRequest 하향 → EditorCanvas 소비 사슬 중 어딘가가 끊겼을 " +
                "가능성). 실측 root Y=${anchorAfterLeg1.y}, " +
                "기대(점프 후) root Y=$expectedRootYAfterJump, leg 0 종료 위치 root Y=${anchorAfterLeg0.y}"
        ).that(anchorAfterLeg1.y.toDouble()).isWithin(1.0).of(expectedRootYAfterJump.toDouble())

        // leg 2 (AC1 "점프 직후 pan 유지") — 소폭 pan 후에도 leg 1 위치 유지(provider 의 leaf 호출
        //   시점 평가 + 점프 writer 의 기준값 분기를 거쳐야 성립). leg 1 GREEN 후에만
        //   도달하는 코드다.
        composeTestRule.onRoot().performTouchInput {
            swipe(
                start = Offset(touchX, viewportRect.top + 200f),
                end = Offset(touchX, viewportRect.top + 180f),
                durationMillis = 100
            )
        }
        composeTestRule.waitForIdle()
        val anchorAfterLeg2 = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        val expectedOffsetYAfterLeg2 = (expectedJumpOffsetY + 20f).coerceIn(minOffsetY, maxOffsetY)
        val expectedRootYAfterLeg2 = viewportRect.top - expectedOffsetYAfterLeg2
        assertWithMessage(
            "leg 2 — 점프 직후 소폭 pan 이 stale 값으로 되돌아갔다(provider 의 leaf 호출 시점 평가 위반 " +
                "재발 신호). 실측 root Y=${anchorAfterLeg2.y}, 기대 root Y=$expectedRootYAfterLeg2"
        ).that(anchorAfterLeg2.y.toDouble()).isWithin(1.0).of(expectedRootYAfterLeg2.toDouble())
    }
}
