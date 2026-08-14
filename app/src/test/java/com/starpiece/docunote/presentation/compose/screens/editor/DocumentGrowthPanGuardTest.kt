package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-228 T1 — 문서 성장 후 pan 도달 범위 회귀 가드 (AC2(b)/AC3).
 *
 * # 무엇을 재는가
 *
 * 실 [EditorScreenHost] 조립 위에서 2페이지 문서를 부팅하고, 첫 pan(pointerInput coroutine 을
 * 정상 gesture 1 회로 "가동"시키는 준비 동작 — 아래 "pre-fix RED 재현 절차" 참조) 이후
 * [EditorCommand.SplitPageAtCursor] dispatch(성장 fallback B —
 * [PageNavigationGuardHarness.buildGrowableDocument] KDoc 참조)로 3페이지로 성장시킨 뒤,
 * 두 번째 pan(1-finger drag)이 성장 후 새 clamp 한계까지 도달하는지를
 * [EditorCanvasTestTags.CONTENT_ANCHOR] 의 `localToRoot` 실측 위치로 판정한다.
 *
 * # 오라클 — 손계산 리터럴 (R8)
 *
 * `TransformState.pan`(screen delta → content delta, scale 나눗셈) 이 `viewportCalculator
 * .constrainTransform` 을 경유하는 production 산식을 그대로 호출해 기대값을 얻지 않는다.
 * [PageNavigationGuardHarness] 의 fitScale=1.0 전제([PageNavigationGuardHarness.assertFitScaleIsOne])
 * 아래 clamp 최대치는 `cumulativeContentHeightPx − viewportHeightPx` 로 닫힌 형태다(클래스
 * KDoc "페이지 기하" 참조) — 이 클래스는 그 닫힌 형태만 재사용한다.
 *
 * # 터치 hit-test 영역 (실측으로 확정한 전제)
 *
 * `EditorInputLayer` 는 outer viewport Box 전체가 아니라 **content 영역**(가로
 * `cumulativeContentWidthPx` = [PageNavigationGuardHarness.PAGE_WIDTH_PX], 세로
 * `min(cumulativeContentHeightPx, viewportHeightPx)`, origin = viewport 좌상단)만 hit-test 한다
 * — `EditorCanvas.kt` 의 `layerWidthHeightModifier`("page 영역만 입력 받음, toolbar 영역 외
 * pointer event consume 0")가 EditorInputLayer 자신의 `fillMaxSize()` 보다 우선 제약한다. 터치 x
 * 가 그 content 폭 밖(예: viewport 정중앙)이면 `awaitFirstDown` 이 영원히 미해결 — 이 하네스가
 * 실제로 실패해 확인한 전제다.
 *
 * # pre-fix RED 재현 절차 (DP8)
 *
 * 이 클래스는 **현재(수리 전) HEAD 에서 이미 RED** 다(Stage 1 실측). Stage 2(D1=B,
 * `documentProvider = { currentDocument }` 결선)가 착수되면 GREEN 으로 전환된다. Stage 2 이후
 * 누군가 `EditorCanvas.kt` 의 `documentProvider = { currentDocument }` 결선을 다시 값형
 * `document` 직접 전달로 되돌리면, 이 클래스를 재실행했을 때 동일 RED 가 재현된다 — 구체적으로
 * pan 최종 위치가 [expectedRootYPostFix] 대신 **성장 전(2페이지) 한계**
 * (`viewportTop − (2×PAGE_HEIGHT_PX − viewportHeight)`, 이 Stage 1 실측 root Y = **-520.0**,
 * 기대(성장 후) root Y = **-1420.0**) 로 관측된다.
 *
 * 원인: `EditorInputLayer` 의 `pointerInput` 4-key(`fingerAsPenEnabled, inputMode, penConfig,
 * elementControllers`) 는 성장으로 변하지 않으므로 `awaitEachGesture` coroutine 은 재시작되지
 * 않는다 — 그 coroutine 이 이미 첫 pan(위 "무엇을 재는가" 참조)으로 SingleTouch 판정·pumpLoop
 * 진입을 1 회 거쳐 **가동된 상태**에서, `document` 가 composition 시점(성장 전) 값으로 클로저에
 * 고정된 채 이후 모든 drag 프레임의 `constrainTransform` 이 그 stale 2페이지 `document` 를 본다.
 * (부팅 직후 첫 gesture 만으로는 이 stale 고정이 관측되지 않았다 — 최초 실측으로 확인, 하단
 * "첫 pan 이 필수인 이유" 참조.)
 *
 * # 첫 pan 이 필수인 이유
 *
 * 성장 **전** 준비 pan 없이 곧장 성장 후 pan 만 수행하면 이 가드는 GREEN 이 되어(Stage 1 최초
 * 실측으로 확인 — RED 미재현), 회귀 가드로서 무의미해진다. 실사용 경로(사용자가 이미 pan/타이핑
 * 등으로 상호작용한 세션 도중 문서가 성장)를 재현하려면 stale 클로저를 "가동"시키는 최초
 * gesture 가 선행되어야 한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class DocumentGrowthPanGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Ignore("DOCUNOTE-228 pre-fix RED — Stage 2 활성화 (D1=B documentProvider 결선)")
    @Test
    fun `문서 성장 후 pan 이 성장 후 새 한계까지 도달한다`() {
        val fixture = PageNavigationGuardHarness.buildGrowableDocument()
        PageNavigationGuardHarness.startTestKoin(fixture.document)

        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        // 준비 pan — pointerInput coroutine 을 1 회 gesture 로 가동시켜 stale 클로저 재현 조건을
        //   충족한다(클래스 KDoc "첫 pan 이 필수인 이유"). 작은 이동이면 충분하다.
        run {
            val vr = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
            val tx = vr.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
            composeTestRule.onRoot().performTouchInput {
                swipe(start = Offset(tx, vr.top + 100f), end = Offset(tx, vr.top + 50f), durationMillis = 100)
            }
            composeTestRule.waitForIdle()
        }

        // 성장 구동 — cursor 를 성장 지점(P1A 끝)으로 옮긴 뒤 SplitPageAtCursor dispatch.
        //   pointerInput 4-key(R9/R17) 는 전혀 건드리지 않는다.
        editorViewModel.setDocument(
            fixture.document,
            fixture.growthCursor,
            Selection.collapsed(fixture.growthCursor)
        )
        editorViewModel.dispatch(EditorCommand.SplitPageAtCursor)
        composeTestRule.waitForIdle()

        // 전제 단언 — 성장 성공 (R17: RED 미관측이 (i)수리불요/(ii)성장미발생/(iii)4-key오염
        //   중 무엇인지 구분되게 한다).
        val grownDocument = editorViewModel.document.value
        assertWithMessage(
            "전제 — SplitPageAtCursor dispatch 후 pages.size 가 3 미만이다 " +
                "(성장 실패, pages=${grownDocument.pages.size})"
        ).that(grownDocument.pages.size).isAtLeast(3)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val cumulativeHeightPxPreGrowth = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val cumulativeHeightPxPostGrowth = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        // scale=1.0 전제 → clamp maxOffsetY = cumulative − viewportHeight ([0, max] 의 상한).
        val expectedOffsetYPostFix = (cumulativeHeightPxPostGrowth - viewportRect.height)
            .coerceAtLeast(0f)
        val redOffsetYPreFix = (cumulativeHeightPxPreGrowth - viewportRect.height)
            .coerceAtLeast(0f)
        val expectedRootYPostFix = viewportRect.top - expectedOffsetYPostFix
        val redRootYPreFix = viewportRect.top - redOffsetYPreFix

        // pan — clamp 한계를 확실히 넘는 대형 up-swipe (초과폭은 clamp 가 흡수하므로 무관).
        //   EditorInputLayer 는 outer viewport Box 전체가 아니라 content 영역(가로
        //   cumulativeContentWidthPx = PAGE_WIDTH_PX, 세로 min(cumulativeContentHeightPx,
        //   viewportHeightPx))만 hit-test 한다(EditorCanvas.kt 의 `layerWidthHeightModifier` —
        //   "page 영역만 입력 받음"). 터치 x 는 반드시 그 content 폭 안이어야 한다.
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val startPos = Offset(touchX, viewportRect.top + viewportRect.height - 20f)
        val endPos = Offset(touchX, startPos.y - (cumulativeHeightPxPostGrowth + viewportRect.height))
        composeTestRule.onRoot().performTouchInput {
            swipe(start = startPos, end = endPos, durationMillis = 300)
        }
        composeTestRule.waitForIdle()

        val contentAnchor = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val anchorRoot = contentAnchor.layoutInfo.coordinates.localToRoot(Offset.Zero)

        assertWithMessage(
            "DOCUNOTE-228 증상 2 — 문서 성장 후 pan 이 새 페이지까지 도달하지 못한다 " +
                "(EditorInputLayer 의 documentProvider 미결선으로 clamp 가 stale 2페이지 document 를 " +
                "본다). 실측 root Y=${anchorRoot.y}, 기대(성장 후) root Y=$expectedRootYPostFix, " +
                "RED 시 관측되는 성장 전 한계 root Y=$redRootYPreFix"
        ).that(anchorRoot.y.toDouble()).isWithin(1.0).of(expectedRootYPostFix.toDouble())
    }
}
