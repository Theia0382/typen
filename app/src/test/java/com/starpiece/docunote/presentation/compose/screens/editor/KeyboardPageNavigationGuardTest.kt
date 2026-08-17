package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-228 T7 — 키보드 페이지 네비게이션(AC5, D6=A) real-node 회귀 가드.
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
 * # 오라클 — 손계산 리터럴 (R8, UDQ-1=A 전제)
 *
 * [SidebarPageJumpGuardTest] 와 동일한 D3=B 세로 중앙 배치 산식·clamp 를 손으로 계산한다(사이드바
 * 점프와 배치 정책·clamp 를 완전 공용 — computePageJumpTransform 단일 진입점, AC5 확정 문면).
 * 3-페이지 fixture 에서 마지막 페이지(page 3, index 2) 점프는 항상 clamp bottom-pin 에 접촉한다
 * (raw 세로 중앙 목표가 `fitScale=1.0` 전제 하 `maxOffsetY` 를 항상 초과 — [PageNavigationGuardHarness]
 * 의 `assertFitScaleIsOne` 이 강제하는 `viewportHeightPx >= PAGE_HEIGHT_PX/0.92` 제약에서 대수적으로
 * 유도된다). 중간 페이지(page 2, index 1) 점프는 clamp 비접촉 전제를 명시 단언한다.
 *
 * @see PageNavigationGuardHarness
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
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
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val maxOffsetY = (cumulativeHeightPx - viewportRect.height).coerceAtLeast(0f)

        // 손계산: pageTop(document.pages[1]) = 1×PAGE_HEIGHT_PX = 900.
        //   JUMP-Y raw = pageTop + (PAGE_HEIGHT_PX − viewportHeightPx) / 2.
        val pageTopOfPage2 = PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val jumpRawOffsetY = pageTopOfPage2 +
            (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f
        assertWithMessage(
            "전제 — JUMP-Y raw($jumpRawOffsetY) 가 clamp 범위 [0, $maxOffsetY] 안이어야 한다 — " +
                "이 고정 fixture 는 clamp-접촉 케이스가 아니며, 벗어나면 아래 손계산 리터럴이 무효다"
        ).that(jumpRawOffsetY in 0f..maxOffsetY).isTrue()
        val expectedRootYAfterJump = viewportRect.top - jumpRawOffsetY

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
     * 세운 page2 를 2차 press 가 기준 삼아 page3(마지막, bottom-pin)까지 전진한다. 이 클래스는
     * page3 도달을 오라클로 삼아 "정지(page2)" 대 "전진(page3)" 을 구별한다.
     */
    @Test
    fun `연속 PageDown이 통지 왕복 전에도 순차 전진한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val maxOffsetY = (cumulativeHeightPx - viewportRect.height).coerceAtLeast(0f)
        val expectedRootYAtBottom = viewportRect.top - maxOffsetY

        composeTestRule.onRoot().performKeyInput {
            pressKey(Key.PageDown)
            pressKey(Key.PageDown)
        }
        composeTestRule.waitForIdle()

        val anchor = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "R18 — 통지 왕복 전 PageDown 2회가 page3(마지막, bottom-pin) 까지 순차 전진하지 " +
                "못했다(pending-aware 기준 인덱스 미작동 시 page2 에서 정지). 실측 root " +
                "Y=${anchor.y}, 기대 root Y=$expectedRootYAtBottom"
        ).that(anchor.y.toDouble()).isWithin(1.0).of(expectedRootYAtBottom.toDouble())
    }

    /**
     * KB-3 — Ctrl+End 가 마지막 페이지(page3, bottom-pin)로, 이어지는 Ctrl+Home 이 첫 페이지
     * (page1, top-pin=0)로 직접 점프한다. `FIRST_PAGE`/`LAST_PAGE` 는 `baseIdx` 를 경유하지 않는
     * 상수 목표이므로 KB-1/KB-2 의 pending-aware 경로와 독립적인 코드 경로를 재현한다.
     */
    @Test
    fun `Ctrl+End와 Ctrl+Home이 각각 마지막-첫 페이지로 직접 점프한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val maxOffsetY = (cumulativeHeightPx - viewportRect.height).coerceAtLeast(0f)
        val expectedRootYAtBottom = viewportRect.top - maxOffsetY

        composeTestRule.onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.MoveEnd) } }
        composeTestRule.waitForIdle()
        val anchorAfterEnd = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "Ctrl+End 가 page3(마지막, bottom-pin) 로 점프하지 못했다. 실측 root " +
                "Y=${anchorAfterEnd.y}, 기대 root Y=$expectedRootYAtBottom"
        ).that(anchorAfterEnd.y.toDouble()).isWithin(1.0).of(expectedRootYAtBottom.toDouble())

        // top-pin — page1(index0) 점프는 offsetY=0 로 수렴한다(§2.3.4).
        val expectedRootYAtTop = viewportRect.top
        composeTestRule.onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.MoveHome) } }
        composeTestRule.waitForIdle()
        val anchorAfterHome = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "Ctrl+Home 이 page1(첫 페이지, top-pin) 로 점프하지 못했다. 실측 root " +
                "Y=${anchorAfterHome.y}, 기대 root Y=$expectedRootYAtTop"
        ).that(anchorAfterHome.y.toDouble()).isWithin(1.0).of(expectedRootYAtTop.toDouble())
    }
}
