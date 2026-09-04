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
 * 성장 dispatch(`SplitPageAtCursor`) 는 추종 write 를 **1 회** 유발한다(실측: `editorViewModel
 * .setDocument` 단독으로는 anchor rootY 가 불변이나, 그 뒤 `SplitPageAtCursor` dispatch 프레임에서
 * 실측 rootY 14.0 → -672.71 로 이동) — 대형 up-swipe 최종 pan 은 이 write 의 유무·크기와 무관하게
 * 어느 출발점에서도 clamp 상한에 도달하므로 최종 단언은 불변이다. 아래 별도 leg 가 (a) 이 write 가
 * `SplitPageAtCursor` 귀속임(`setDocument` 단독 무변화) (b) 1 회로 정착하고 이후 idle 에서 추가
 * drift 가 없음을 실측으로 봉인한다.
 *
 * # pre-fix RED 재현 절차 (DP8)
 *
 * `EditorCanvas.kt` 의 `documentProvider = { currentDocument }`([androidx.compose.runtime.rememberUpdatedState]
 * 역참조) 결선을 `documentProvider = { document }`(composable 파라미터 직접 캡처 — §2.2.3 (c)
 * 금지형)로 되돌리면 이 클래스가 RED 로 재현된다. 되돌릴 지점은 그 한 행이며, 파라미터 타입은
 * `() -> Document` 그대로다(값형 전달은 승격 이후 컴파일되지 않는다).
 *
 * 실측 RED: pan 최종 위치가 [expectedRootYPostFix] 대신 **성장 전(2페이지) 한계**
 * (`viewportTop − (2×PAGE_HEIGHT_PX − viewportHeight)`) 에 정확히 멈춘다 — 실측 root Y =
 * **-520.0**, 손계산 성장 전 한계 = **-520.0**(일치 = "임의 위치 정지" 가 아님), 기대(성장 후)
 * root Y = **-1420.0**. 재실측 때도 이 두 값(실측 root Y ↔ RED 시 관측되는 성장 전 한계 root Y)
 * 의 일치를 함께 확인해야 증적이 유효하다 — 실패 메시지가 두 값을 나란히 출력한다.
 *
 * # 원인 — pointerInput coroutine 의 지연 기동 + 미재시작 (bytecode 실측)
 *
 * `Modifier.pointerInput(k1..k4)` 의 handler 는 두 단계로 stale 이 된다
 * (`androidx.compose.ui:ui:1.7.3` 의 `SuspendingPointerInputModifierNodeImpl` 실측):
 *
 * 1. **지연 기동** — `onPointerEvent` 는 `pointerInputJob == null` 일 때만 coroutine 을
 *    `launch(UNDISPATCHED)` 한다. 즉 handler coroutine 은 컴포지션이 아니라 **최초 pointer
 *    event 시점**에 뜨며, 그때 필드에 들어있는 lambda 인스턴스를 잡는다.
 * 2. **미재시작** — `update$ui_release` 는 key 4 개가 모두 같으면 `resetPointerInputHandler()`
 *    를 호출하지 않고 `_pointerInputHandler` 필드만 새 lambda 로 갈아끼운다. 이미 떠 있는
 *    coroutine 은 **기동 시점의 lambda 본문을 계속 실행**하므로 새 필드 값을 보지 못한다.
 *
 * `EditorInputLayer` 의 4-key(`fingerAsPenEnabled, inputMode, penConfig, elementControllers`) 는
 * 문서 성장으로 변하지 않는다. 따라서 값형 캡처(`{ document }`)면 기동 시점의 성장 전 `document`
 * 가 클로저에 고정된 채 이후 모든 drag 프레임의 `constrainTransform` 이 그 stale 2페이지 문서를
 * 본다. provider 가 `rememberUpdatedState` 를 역참조하면(수리형) 클로저는 고정돼도 **읽는 값**
 * 이 매 invoke 시점 최신이라 이 사슬이 끊긴다.
 *
 * # 첫 pan 이 필수인 이유 — 위 1 의 직접 귀결
 *
 * 성장 **전** 준비 pan 없이 곧장 성장 후 pan 만 수행하면, 성장 recomposition 이 먼저 일어나
 * 필드가 이미 성장 후 lambda 로 갱신된 뒤에 최초 pointer event 가 coroutine 을 기동한다 —
 * 기동 자체가 fresh lambda 를 잡으므로 stale 이 성립하지 않아 pre-fix 에도 GREEN 이 된다(Stage 1
 * 최초 실측으로 확인). 실사용 경로(사용자가 이미 pan/타이핑으로 상호작용한 세션 도중 문서가
 * 성장)를 재현하려면 coroutine 을 성장 **전에** 기동시키는 gesture 가 선행되어야 한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class DocumentGrowthPanGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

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

        fun anchorRootY(): Float = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
            .layoutInfo.coordinates.localToRoot(Offset.Zero).y

        val anchorRootYPreGrowth = anchorRootY()

        // 성장 구동 — cursor 를 성장 지점(P1A 끝)으로 옮긴 뒤 SplitPageAtCursor dispatch.
        //   pointerInput 4-key(R9/R17) 는 전혀 건드리지 않는다.
        editorViewModel.setDocument(
            fixture.document,
            fixture.growthCursor,
            Selection.collapsed(fixture.growthCursor)
        )
        composeTestRule.waitForIdle()
        val anchorRootYPostSetDocument = anchorRootY()
        assertWithMessage(
            "setDocument(성장 커서 배치) 단독으로 anchor rootY 가 이동했다 — 성장 전=$anchorRootYPreGrowth, " +
                "setDocument 후=$anchorRootYPostSetDocument. 아래 SplitPageAtCursor 귀속 leg 의 전제(다음 " +
                "write 는 setDocument 가 아닌 dispatch 자체가 유발함)가 성립하려면 이 값이 불변이어야 한다"
        ).that(anchorRootYPostSetDocument.toDouble()).isWithin(0.01).of(anchorRootYPreGrowth.toDouble())

        editorViewModel.dispatch(EditorCommand.SplitPageAtCursor)
        composeTestRule.waitForIdle()

        // 실발생 1 회 — SplitPageAtCursor dispatch 프레임이 추종 write 를 유발한다(클래스 KDoc
        //   "성장 dispatch 는 추종 write 를 1 회 유발한다"). 위 leg 가 setDocument 단독 무변화를
        //   확인했으므로 이 이동은 dispatch 자체에 귀속된다. 절대 좌표 리터럴(fixture 의존)이 아니라
        //   "의미 있는 크기의 이동이 실제로 발생했다"를 직접 잰다. 귀속 배제 논증(같은 프레임의 다른
        //   write 원이 아님) 3 항: (1) 재-clamp effect(`EditorCanvas.kt:646-655`)는 유효 offsetY 를
        //   넓어진 밴드 안에서 움직이지 못한다 — 성장으로는 cumulative 3-키(cumulativeContentHeightPx·
        //   cumulativeContentWidthPx·viewportSize) 중 cumulativeContentHeightPx 만 변하고 offsetY 자체는
        //   그대로다. (2) center effect(`EditorCanvas.kt:585-643`)는 CenterTrigger 5 필드(viewportWidth·
        //   viewportHeight·contentWidthPx·userHasTransformed·documentId)가 이 dispatch 전후 불변이라
        //   재발화하지 않으며, 설령 재발화해도 위 준비 pan 이 이미 userHasTransformed=true 로 세팅해
        //   `CenterTriggerDecision.shouldCenter` 의 `!userHasTransformed` 게이트가 차단한다. (3) 이 leg 는
        //   `pageJumpRequest` 를 전혀 dispatch 하지 않으므로 pageJump effect(`EditorCanvas.kt:670-692`)
        //   도 무발화다. 세 원이 모두 배제되므로 남는 것은 검증 대상인 추종 effect 뿐이다.
        val anchorRootYPostSplit = anchorRootY()
        assertWithMessage(
            "SplitPageAtCursor dispatch 가 추종 write 를 유발하지 않았다 — setDocument 후 anchor rootY=" +
                "$anchorRootYPostSetDocument, dispatch 후 anchor rootY=$anchorRootYPostSplit. 클래스 KDoc " +
                "실측(14.0 → -672.71)과 어긋난다. 이 leg 는 AC 자체가 아니라 현재 결선의 실측 봉인이다 " +
                "— 추종 결선이 의도적으로 바뀌어(예: 추종 키 정제) write 가 더 이상 발생하지 않게 되면, " +
                "이 leg 와 클래스 KDoc 의 실측값(14.0 → -672.71)을 함께 갱신하라(회귀와 의도된 변경을" +
                " 구분하기 위함)"
        ).that(Math.abs(anchorRootYPostSplit - anchorRootYPostSetDocument).toDouble()).isGreaterThan(1.0)

        // 1 회 정착 — 추가 idle 프레임에서 더 이상 drift 하지 않는다(effect 가 반복 재발화하지
        //   않음을 실측으로 봉인).
        composeTestRule.waitForIdle()
        val anchorRootYAfterExtraIdle = anchorRootY()
        assertWithMessage(
            "SplitPageAtCursor 의 추종 write 가 1 회로 정착하지 않고 추가 idle 프레임에서 계속 drift 했다 " +
                "— dispatch 직후 anchor rootY=$anchorRootYPostSplit, 추가 idle 후 anchor rootY=" +
                "$anchorRootYAfterExtraIdle"
        ).that(anchorRootYAfterExtraIdle.toDouble()).isWithin(0.01).of(anchorRootYPostSplit.toDouble())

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
