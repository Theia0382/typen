package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.EditorCanvasTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 키보드 페이지 네비게이션 real-node 회귀 가드.
 *
 * 실 [EditorScreenHost] 조립 위에서 bare PageUp/Down·Ctrl+Home/End 키 주입이 실제로 뷰포트를
 * 이동시키는지 확인한다(판정 SSoT 단위 테스트는 [BareKeyRouteResolverTest]/[CtrlShortcutResolverTest]/
 * [HandleEditorPreviewKeyTest] — 이 클래스는 EditorScreen 결선(`navigatePage`, §2.5.3)이 실제로
 * 관통하는지를 재는 통합 축이다).
 *
 * # 키 주입 경로
 *
 * 조상 Box.onPreviewKeyEvent 는 항상 focus 를 쥔 자손이 있어야 발화한다(focus-무관 도달, D2). IME
 * 기본 focus 소유자(invisible BasicTextField)가 `LaunchedEffect(Unit)` 로 첫 컴포지션에 focus 를
 * 점유하므로, [PageNavigationGuardHarness.hostEditor] 가 끝난 시점에 이미 focus 가 성립해 있다.
 * `onRoot().performKeyInput { ... }` 로 주입하면 Compose 는 현재 focus 를 쥔 그 자손으로 이벤트를
 * 라우팅한다(대상 노드 인자는 root 선택용일 뿐 키 이벤트 자체는 focus 를 따른다).
 *
 * # 오라클 — 손계산 리터럴
 *
 * [SidebarPageJumpGuardTest] 와 동일한 세로 중앙 배치 산식·clamp 를 손으로 계산한다(사이드바
 * 점프와 배치 정책·clamp 를 완전 공용 — computePageJumpTransform 단일 진입점). page index k 점프의
 * 목표 offsetY = `k·(PAGE_HEIGHT_PX + PAGE_GAP_PX) + (PAGE_HEIGHT_PX − viewportHeightPx)/2`(PAGE_GAP_PX = 이웃한 page 사이 간격
 * 54,000 EMU = 9.448819 px)이고, 주축 clamp 밴드
 * `[−viewportHeightPx/2, cumulative − viewportHeightPx/2]` 는 화면 중앙이 문서 안이기만 하면 되므로
 * 첫 · 끝 page 를 포함한 모든 page 의 목표가 clamp 비접촉이다 — [expectedRootYForPageJump] 가 그
 * 전제를 page 마다 명시 단언한다. scale=1.0(`assertFitScaleIsOne`)이라 화면 root Y =
 * `viewportRect.top − offsetY`.
 *
 * @see PageNavigationGuardHarness
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class KeyboardPageNavigationGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * KB-1 — bare PageDown 1회가 부팅 직후(page1) 상태에서 다음 페이지(page2, 중간)로 점프한다.
     * base 로 쓰이는 `currentPageIndex` 가 부팅 시점에 이미 page1 로 파생돼 있음을 함께 검증한다.
     */
    @Test
    fun `bare PageDown 1회가 다음 페이지로 점프한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        // 손계산: pageTop(document.pages[1]) = 1×(PAGE_HEIGHT_PX + 간격 9.448819) = 909.448819.
        //   JUMP-Y = pageTop + (PAGE_HEIGHT_PX − viewportHeightPx) / 2.
        val expectedRootYAfterJump = expectedRootYForPageJump(viewportRect, pageIndex = 1)

        composeTestRule.onRoot().performKeyInput { pressKey(Key.PageDown) }
        composeTestRule.waitForIdle()

        val anchor = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "bare PageDown 1회가 page2(중간) 로 점프하지 못했다. 실측 root Y=${anchor.y}, " +
                "기대 root Y=$expectedRootYAfterJump"
        ).that(anchor.y.toDouble()).isWithin(1.0).of(expectedRootYAfterJump.toDouble())
    }

    /**
     * KB-2 (R18) — 통지 왕복 전 PageDown 연타(2회 이상)가 대상 PageId 를 순차 전진시킨다(동일값
     * 정체 아님). 두 `pressKey` 를 **같은 `performKeyInput` 블록**에 배치해 중간에 recomposition 이
     * 끼어들지 않게 한다 — `pageJumpRequest`(EditorScreen state)는 첫 press 의 쓰기를 두 번째
     * press 의 pending-aware 읽기가(§2.5.3) 즉시 관측한다(같은 스레드의 snapshot 읽기).
     *
     * pending-aware 기준 인덱스가 없으면(버그 형상) 두 press 모두 `currentPageIndex`(부팅 시 1,
     * 왕복 전이라 미갱신) 만을 기준으로 삼아 동일 대상(page2)을 재계산해 — §2.4.1 "동일값 재설정
     * = no-op" 에 흡수되어 — page2 에서 정지한다. 기준을 pending 값으로 승격하면 1차 press 가
     * 세운 page2 를 2차 press 가 기준 삼아 page3(마지막, 세로 중앙)까지 전진한다. 이 클래스는
     * page3 도달을 오라클로 삼아 "정지(page2)" 대 "전진(page3)" 을 구별한다.
     */
    @Test
    fun `연속 PageDown이 통지 왕복 전에도 순차 전진한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        // page3(index 2) 세로 중앙: offsetY = 2×(900 + 9.448819) + (900 − viewportHeightPx)/2 — page2 에서 정지했다면
        //   offsetY 는 그보다 PAGE_HEIGHT_PX + PAGE_GAP_PX(909.45) 작아 1 px 허용 오차로 확실히 갈린다.
        val expectedRootYAtLast = expectedRootYForPageJump(viewportRect, pageIndex = 2)

        composeTestRule.onRoot().performKeyInput {
            pressKey(Key.PageDown)
            pressKey(Key.PageDown)
        }
        composeTestRule.waitForIdle()

        val anchor = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "통지 왕복 전 PageDown 2회가 page3(마지막, 세로 중앙) 까지 순차 전진하지 " +
                "못했다(pending-aware 기준 인덱스 미작동 시 page2 에서 정지). 실측 root " +
                "Y=${anchor.y}, 기대 root Y=$expectedRootYAtLast"
        ).that(anchor.y.toDouble()).isWithin(1.0).of(expectedRootYAtLast.toDouble())
    }

    /**
     * KB-3 — Ctrl+End 가 마지막 페이지(page3)로, 이어지는 Ctrl+Home 이 첫 페이지(page1)로 직접
     * 점프한다 — 둘 다 그 page 를 세로 중앙에 둔다(첫 · 끝 page 도 clamp 비접촉). `FIRST_PAGE`/`LAST_PAGE` 는 `baseIdx` 를 경유하지 않는
     * 상수 목표이므로 KB-1/KB-2 의 pending-aware 경로와 독립적인 코드 경로를 재현한다.
     */
    @Test
    fun `Ctrl+End와 Ctrl+Home이 각각 마지막-첫 페이지로 직접 점프한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        // page3(index 2): offsetY = 2 × (900 + 9.448819) + (900 − viewportHeightPx)/2.
        val expectedRootYAtLast = expectedRootYForPageJump(viewportRect, pageIndex = 2)

        composeTestRule.onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.MoveEnd) } }
        composeTestRule.waitForIdle()
        val anchorAfterEnd = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "Ctrl+End 가 page3(마지막, 세로 중앙) 로 점프하지 못했다. 실측 root " +
                "Y=${anchorAfterEnd.y}, 기대 root Y=$expectedRootYAtLast"
        ).that(anchorAfterEnd.y.toDouble()).isWithin(1.0).of(expectedRootYAtLast.toDouble())

        // page1(index 0): offsetY = (900 − viewportHeightPx)/2 — 첫 page 도 세로 중앙.
        val expectedRootYAtFirst = expectedRootYForPageJump(viewportRect, pageIndex = 0)
        composeTestRule.onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.MoveHome) } }
        composeTestRule.waitForIdle()
        val anchorAfterHome = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "Ctrl+Home 이 page1(첫 페이지, 세로 중앙) 로 점프하지 못했다. 실측 root " +
                "Y=${anchorAfterHome.y}, 기대 root Y=$expectedRootYAtFirst"
        ).that(anchorAfterHome.y.toDouble()).isWithin(1.0).of(expectedRootYAtFirst.toDouble())
    }

    /**
     * 3-페이지 fixture 에서 page index [pageIndex] 점프 뒤 CONTENT_ANCHOR 의 기대 root Y(손계산).
     * 목표 offsetY = `pageIndex·(900 + 9.448819) + (900 − viewportHeightPx)/2`(9.448819 = 이웃한 page 사이 간격 px)가 주축 clamp 밴드
     * `[−viewportHeightPx/2, 2718.898 − viewportHeightPx/2]`(2718.898 = 3 × 900 + 2 × 9.448819) 안(clamp 비접촉)임을 전제로 단언한다.
     */
    private fun expectedRootYForPageJump(viewportRect: Rect, pageIndex: Int): Float {
        val pageHeightPx = PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val pageGapPx = PageNavigationGuardHarness.PAGE_GAP_PX
        val halfViewportPx = viewportRect.height / 2f
        val cumulativeHeightPx = 3 * pageHeightPx + 2 * pageGapPx
        val jumpOffsetY = pageIndex * (pageHeightPx + pageGapPx) + (pageHeightPx - viewportRect.height) / 2f
        assertWithMessage(
            "전제 — page index $pageIndex 점프 목표 offsetY($jumpOffsetY) 가 주축 clamp 밴드 " +
                "[${-halfViewportPx}, ${cumulativeHeightPx - halfViewportPx}] 안이어야 한다 — 벗어나면 " +
                "clamp 가 개입해 손계산 리터럴이 무효다"
        ).that(jumpOffsetY in -halfViewportPx..(cumulativeHeightPx - halfViewportPx)).isTrue()
        return viewportRect.top - jumpOffsetY
    }
}
