package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-228 T2 — 사이드바 클릭 점프 + 직후 pan 유지 + 부팅 직후 도달 회귀 가드
 * (AC1/AC2(a)/AC3).
 *
 * # 3 leg 구성
 *
 * 실 [EditorScreenHost] 조립 위에서 3페이지 **정적** 문서(성장 불필요 — [PageNavigationGuardHarness.buildStaticDocument]) 를
 * 부팅한다.
 *
 * - **leg 0** (AC2(a)) — 부팅 직후 pan 으로 최하단(clamp maxOffsetY) 도달. document 가 전혀
 *   바뀌지 않는 시나리오라 D1 stale 축과 무관 — **pre-fix 도 GREEN 이 정상**([PageNavigationGuardHarness]
 *   KDoc "페이지 기하" 산식 그대로 성립).
 * - **leg 1** (AC1) — `PageThumbnailPanelTestTags.ITEM_PREFIX + "2"` 클릭 → D3=B 세로 중앙
 *   점프 (JUMP-Y) 의 post-clamp 위치로 이동해야 한다. 사이드바 결선을 no-op(선택 콜백이
 *   `Log.d` 만 하고 요청을 하향시키지 않는 형태)으로 되돌리면 CONTENT_ANCHOR 가 leg 0 위치에서
 *   전혀 움직이지 않는(이동 0) RED 로 재현된다.
 * - **leg 2** (AC1 "점프 직후 pan 유지") — 점프 직후 소폭 pan 이 점프 위치를 기준으로 누적되는지
 *   본다. leg 1 이 실패하면 Truth 가 즉시 throw 해 이 코드에 도달하지 않으므로, leg 2 의 판정은
 *   leg 1 GREEN 을 전제로 성립한다.
 *
 * # 경계 케이스 범위 — bottom-pin currentPage 수용 (R10)
 *
 * leg 1 의 대상(`ITEM_PREFIX+2`, 3-페이지 fixture 의 중간 page)은 §2.3.4 clamp-접촉 케이스가
 * **아니다** — "전제" 단언이 그 조건 자체를 스스로 확인한다. clamp 가 대상 페이지를 세로 중앙에
 * 놓지 못하는 bottom-pin(마지막 page 점프가 viewport 하한에 걸리는 경우)에서는 파생 currentPage 가
 * 탭한 페이지와 달라질 수 있다 — 이는 결함이 아니라 D4=A 의미상 "실제로 보이는 페이지" 가 정본이라는
 * **수용된 설계 귀결**이다(R10, Planning §2.3.4). 그 clamp 리터럴 자체의 봉인은
 * `ViewportManagerTest`(T6) 의 `computePageJumpTransform to last page clamps to bottom pin maxOffsetY`
 * 가 순수 단위로 담당하며, 본 클래스는 그 경계를 반복하지 않는다.
 *
 * # 오라클 — 손계산 리터럴 (R8, UDQ-1=A 전제)
 *
 * D3=B 세로 중앙 배치 산식 `offsetY = pageTop + (pageHeight − viewportHeight) / 2` 를 그대로
 * 재구현하지 않고, 이 클래스가 손으로 계산한 리터럴 산출 과정을 주석에 남긴다 — 검증 대상
 * 함수(`ViewportCalculator.computePageJumpTransform`)를 호출해 기대값을 만들지 않는다(R8).
 *
 * # pre-fix RED 재현 절차 (DP8)
 *
 * `EditorScreen.kt` 의 `PageThumbnailPanel(onPageSelected = ...)` 결선을 no-op(요청을 하향시키지
 * 않고 로그만 남기는 형태)으로 되돌리면 이 클래스가 RED 로 재현된다. 되돌릴 지점은 사이드바
 * 선택 → `pageJumpRequest` 하향 한 곳이다.
 *
 * 실측 RED: leg 1 의 root Y 가 leg 0 종료 위치(clamp 최하단)에서 **전혀 변하지 않는다** —
 * leg 0 root Y = -1420.0(GREEN) 이고 leg 1 실측 root Y = -1420.0(leg 0 과 완전 동일 = 이동 0),
 * 기대(점프 후) root Y = -678.0. 이 수치는 두 시점(가드 최초 작성 시점, 결선 직전 동일 HEAD)에서
 * 각각 실측해 완전히 일치했다. 재실측 때도 "leg 1 실측 root Y == leg 0 종료 root Y" 의 일치를
 * 함께 확인해야 증적이 유효하다 — 실패 메시지가 두 값을 나란히 출력한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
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
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX

        // leg 0 (AC2(a)) — 부팅 직후 pan 으로 최하단 도달. scale=1.0 전제 → maxOffsetY =
        //   cumulative − viewportHeight (클래스 KDoc 산식).
        val maxOffsetY = (cumulativeHeightPx - viewportRect.height).coerceAtLeast(0f)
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

        // leg 1 (AC1) — ITEM_PREFIX+2(1-based, document.pages[1]) 클릭 → D3=B 세로 중앙 점프.
        //   손계산: pageTop(document.pages[1]) = 1×PAGE_HEIGHT_PX = 900.
        //   JUMP-Y raw = pageTop + (PAGE_HEIGHT_PX − viewportHeightPx) / 2
        //             = 900 + (900 − viewportHeightPx) / 2.
        //   clamp [0, maxOffsetY] 안에 드는지는 아래 전제 단언으로 확인한다(클램프 접촉 시
        //   이 리터럴 산식이 무효 — R8 규율, §2.3.4).
        val pageTopOfPage2 = PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val jumpRawOffsetY = pageTopOfPage2 +
            (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f
        assertWithMessage(
            "전제 — JUMP-Y raw($jumpRawOffsetY) 가 clamp 범위 [0, $maxOffsetY] 안이어야 한다 — " +
                "이 고정 fixture 는 clamp-접촉 케이스가 아니며, 벗어나면 아래 손계산 리터럴이 무효다"
        ).that(jumpRawOffsetY in 0f..maxOffsetY).isTrue()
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

        // leg 2 (AC1 "점프 직후 pan 유지") — 소폭 pan 후에도 leg 1 위치 유지(§2.2.1 leaf 호출
        //   시점 평가 + §2.4.2 소비 effect 가 Stage 2/4 를 거쳐야 성립). leg 1 GREEN 후에만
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
        val expectedOffsetYAfterLeg2 = (expectedJumpOffsetY + 20f).coerceIn(0f, maxOffsetY)
        val expectedRootYAfterLeg2 = viewportRect.top - expectedOffsetYAfterLeg2
        assertWithMessage(
            "leg 2 — 점프 직후 소폭 pan 이 stale 값으로 되돌아갔다(§2.2.1 leaf 호출 시점 평가 위반 " +
                "재발 신호). 실측 root Y=${anchorAfterLeg2.y}, 기대 root Y=$expectedRootYAfterLeg2"
        ).that(anchorAfterLeg2.y.toDouble()).isWithin(1.0).of(expectedRootYAfterLeg2.toDouble())
    }
}
