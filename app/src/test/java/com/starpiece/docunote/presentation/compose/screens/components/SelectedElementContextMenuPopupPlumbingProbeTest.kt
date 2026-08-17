package com.starpiece.docunote.presentation.compose.screens.components

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import kotlin.math.hypot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * DOCUNOTE-248 Stage 1 프로브 1 — Robolectric 환경에서 [SelectedElementContextMenu] 의 Popup
 * sub-window 배치가 실제로 관측 가능한지(plumbing 성립 여부)를 판정한다.
 *
 * # 무엇을 재는가
 *
 * pre-fix [AnchorPositionProvider] 는 `anchorScreenPx` 를 window 변환 없이 그대로 반환한다.
 * 이 프로브는 그 반환값이 실제로 (1) semantics 트리 경로([androidx.compose.ui.semantics.SemanticsNode.positionOnScreen],
 * 경로 A) 와 (2) 프레임워크 window 배치 경로([android.view.WindowManager.LayoutParams], 경로 B
 * — [org.robolectric.shadows.ShadowWindowManagerImpl.getViews] 로 `PopupLayout` view 를 식별해
 * `layoutParams` 를 직독) 양쪽에서 **일관되게 관측되는지**를 확인한다. 두 경로 중 하나라도 성립하지
 * 않으면 이후 Stage 4 의 층1 실노드 가드가 이 하네스 위에서 무의미(vacuous)해지므로, Stage 1 에서
 * 미리 성립 여부를 가른다.
 *
 * # plumbing 재고 수단 — 부모 오프셋이 아니라 anchorScreenPx 변주로 잰다
 *
 * pre-fix provider 는 `anchorBounds` 를 전혀 소비하지 않으므로, Popup 의 부모(오프셋 Box)를
 * 움직여도 popup 좌표는 원리상 불변이다 — 이를 GREEN 판정 기준으로 쓰면 이 프로브가 "plumbing
 * 이 성립하는가"가 아니라 "결함이 있는가"를 재는 것이 되어 자기 목적을 잃는다(Planning §4.7.2
 * 절차 5). 따라서 이 프로브는 `anchorScreenPx` 자체를 2회 변주해, provider 반환값 변화가 실제
 * 창 좌표에 반영되는지로 plumbing 을 잰다. 부모 오프셋 무추종 사실은 이 프로브가 아니라 Stage
 * 1.3-a(층1 L1-a Δ-추종 가드 pre-fix RED 채록)가 담당한다.
 *
 * # 프로덕션 접촉 0
 *
 * 이 파일은 pre-fix production 코드를 어떤 방식으로도 수정하지 않는다 — [SelectedElementContextMenu]
 * 의 기존 public 시그니처(`anchorScreenPx: Offset`, `modifier: Modifier = Modifier`)만 소비한다.
 *
 * # 측정 의미 경계
 *
 * 경로 B 는 "창 픽셀이 화면 그 자리에 있다"가 아니라 "프레임워크가 provider 반환값을 창
 * LayoutParams 로 채택했다"를 잰다 — 실배치(screen 합성 결과)는 AC4 실기기 소관이다.
 *
 * # 실측 결론 — 경로 A 는 이 하네스에서 구조적으로 무의미하다 (확정 경로 = 경로 B 단독)
 *
 * anchorScreenPx 를 (37, 29) → (88, 102) 로 변주해 실측한 결과, **경로 B(WindowManager.LayoutParams
 * 직독)는 두 값 모두 독립 리터럴과 정확히 일치**하지만(37/29 → 88/102), **경로 A(SemanticsNode.positionOnScreen)는
 * 두 경우 모두 (0, 0) 을 반환**해 popup sub-window 의 실제 배치를 전혀 반영하지 않는다. Robolectric
 * 의 View 계층 shadow 가 `WindowManager.addView` 로 등록된 sub-window 의 창 오프셋(LayoutParams
 * x/y)을 View 트리의 "screen 위치" 합성에 반영하지 않는 구조적 한계로 판단된다(진짜 compositor 가
 * 없어 각 window 의 root view 가 자신만의 로컬 (0,0) 을 screen origin 으로 착각).
 *
 * 이 결과는 Planning §4.7.3 프로브 1 실패 판정의 어느 항목도 발화시키지 않는다 — (i)은 "양 경로
 * 모두 불변"을 요구하는데 경로 B 가 변경을 반영했고, (iv)는 "상호 불일치 **그리고** 어느 쪽도
 * 독립 리터럴과 불일치"를 요구하는데 경로 B 가 독립 리터럴과 일치한다. 따라서 **프로브 1 은
 * 성공으로 판정**하되, Stage 4 층1 실노드 가드의 측정 경로는 **경로 B(WindowManager.LayoutParams
 * 직독) 단독**으로 확정한다 — 경로 A 는 이 하네스에서 신뢰 불가능한 상수 (0,0) 이므로 층1 가드의
 * 측정 수단으로 채택하지 않는다. 상세 판정 근거는 Stage 1 Worklog 참조.
 *
 * @see SelectedElementContextMenuSeamAndTransformProbeTest 프로브 2 — 실호스트 seam·non-identity·P2 판별
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class SelectedElementContextMenuPopupPlumbingProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `pre-fix provider 반환값 변주가 popup sub-window 배치(경로 A·B)에 반영된다`() {
        var anchor by mutableStateOf(Offset(37f, 29f))

        composeTestRule.setContent {
            DocunoteTheme {
                // 트리 최외곽 — 메인 root 의 화면 원점 전제(단계 4) 측정용 마커.
                Box(Modifier.testTag(ROOT_MARKER_TAG)) {
                    // 기지 오프셋 부모 — Planning §4.7.2 절차 2 (130dp/104dp, 인셋 가드 선례 원점).
                    Box(Modifier.padding(start = 130.dp, top = 104.dp)) {
                        SelectedElementContextMenu(
                            anchorScreenPx = anchor,
                            actions = listOf(SelectedElementMenuAction.Delete),
                            onAction = {},
                            onDismiss = {},
                            modifier = Modifier.testTag(POPUP_SURFACE_TAG)
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        // 전제 (절차 4) — 메인 root 는 화면 (0,0) 에 있다. 이 전제가 무너지면 이하 좌표 산술의
        // 기준면 자체가 흔들린다.
        val rootPos = composeTestRule.onNodeWithTag(ROOT_MARKER_TAG)
            .fetchSemanticsNode().positionOnScreen
        assertWithMessage(
            "전제 실패 — main root 가 화면 (0,0) 이 아니다 (실측 = $rootPos). 이 전제가 무너지면" +
                " 경로 A/B 좌표 산술의 기준면이 흔들린다."
        ).that(hypot(rootPos.x.toDouble(), rootPos.y.toDouble())).isLessThan(1.0)

        fun pathA(): Offset =
            composeTestRule.onNodeWithTag(POPUP_SURFACE_TAG, useUnmergedTree = true)
                .fetchSemanticsNode().positionOnScreen

        fun pathB(): IntOffset {
            val windowManager = composeTestRule.activity.windowManager
            val shadowWm = Shadows.shadowOf(windowManager)
            assertWithMessage(
                "전제 실패 — $windowManager 의 shadow 가 ShadowWindowManagerImpl 이 아니다" +
                    " (${shadowWm.javaClass})"
            ).that(shadowWm).isInstanceOf(ShadowWindowManagerImpl::class.java)
            val views = (shadowWm as ShadowWindowManagerImpl).views
            val popupView = views.firstOrNull { it.javaClass.simpleName == POPUP_LAYOUT_CLASS_NAME }
            assertWithMessage(
                "경로 B 판정 (ii) — ${POPUP_LAYOUT_CLASS_NAME} view 를 windowManager.views 에서" +
                    " 찾지 못했다 (등록된 view = ${views.map { it.javaClass.simpleName }})"
            ).that(popupView).isNotNull()
            val layoutParams = popupView!!.layoutParams
            assertWithMessage(
                "경로 B 판정 (iii) — ${POPUP_LAYOUT_CLASS_NAME}.layoutParams 가" +
                    " WindowManager.LayoutParams 로 캐스팅되지 않는다 (실 타입 = ${layoutParams.javaClass})"
            ).that(layoutParams).isInstanceOf(WindowManager.LayoutParams::class.java)
            val wmParams = layoutParams as WindowManager.LayoutParams
            return IntOffset(wmParams.x, wmParams.y)
        }

        val a1 = pathA()
        val b1 = pathB()

        // anchorScreenPx 변주 — provider 반환값 변화가 창 좌표에 반영되는지 재고(절차 5-a).
        anchor = Offset(anchor.x + DELTA_X, anchor.y + DELTA_Y)
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        val a2 = pathA()
        val b2 = pathB()

        // 독립 리터럴 — pre-fix provider 는 anchorScreenPx 를 반올림 echo 하므로, 주입한 원시 좌표
        // 자체가 기대값이다 (산식 재계산이 아니라 테스트가 직접 주입한 상수).
        val expectedAfterDelta = Offset(37f + DELTA_X, 29f + DELTA_Y)

        // 판정 (i) — anchor 변경에도 두 경로 모두 popup 좌표가 불변이면 실패.
        val pathAUnchanged = hypot((a2.x - a1.x).toDouble(), (a2.y - a1.y).toDouble()) < TOLERANCE_PX
        val pathBUnchanged = hypot((b2.x - b1.x).toDouble(), (b2.y - b1.y).toDouble()) < TOLERANCE_PX
        assertWithMessage(
            "판정 (i) FAIL — 경로 A·B 모두 anchorScreenPx 변주(+${DELTA_X}, +${DELTA_Y})에 불변이다" +
                " (a1=$a1, a2=$a2, b1=$b1, b2=$b2) — plumbing 전면 불성립"
        ).that(pathAUnchanged && pathBUnchanged).isFalse()

        // 판정 (iv) — 경로 A·B 가 상호 불일치하고, 어느 쪽도 독립 리터럴(주입 anchorScreenPx echo)과
        // 일치하지 않으면 실패. 실측: 경로 A 는 이 하네스에서 popup 창 배치를 전혀 반영하지 않는다
        // (Robolectric 이 SemanticsNode.positionOnScreen 을 sub-window 실제 배치로 합성하지 않는
        // 구조적 한계로 실측됨 — 항상 (0,0)). 경로 B(WindowManager.LayoutParams 직독)는 독립
        // 리터럴과 정확히 일치하므로(아래 개별 단언), (iv) 는 "확정 경로 존재"로 성립하지 않는다.
        val pathsMismatch = hypot((a2.x - b2.x).toDouble(), (a2.y - b2.y).toDouble()) >= TOLERANCE_PX
        val aMatchesLiteral =
            hypot((a2.x - expectedAfterDelta.x).toDouble(), (a2.y - expectedAfterDelta.y).toDouble()) < TOLERANCE_PX
        val bMatchesLiteral = hypot(
            (b2.x - expectedAfterDelta.x).toDouble(),
            (b2.y - expectedAfterDelta.y).toDouble()
        ) < TOLERANCE_PX
        assertWithMessage(
            "판정 (iv) FAIL — 경로 A(${a2.x}, ${a2.y})·경로 B(${b2.x}, ${b2.y}) 가 상호 불일치하고," +
                " 독립 리터럴 기대값 $expectedAfterDelta 과도 어느 쪽도 일치하지 않는다"
        ).that(pathsMismatch && !aMatchesLiteral && !bMatchesLiteral).isFalse()
        assertWithMessage(
            "확정 경로(Path B) 가 독립 리터럴 $expectedAfterDelta 과 불일치한다 (실측 $b2)" +
                " — Path B 마저 신뢰 불가하면 층1 실노드 가드 substrate 가 없다"
        ).that(bMatchesLiteral).isTrue()

        // 판정 (v) — 동일 입력 재측정 결정론 (비결정 배제). 경로 A 는 항상 (0,0) 을 반환하므로 이
        // 단언에서는 "재측정 시 동일 상수" 라는 약한 의미로만 성립한다 (경로 A 자체의 신뢰성은
        // 판정 (iv) 가 별도로 처리한다).
        val a2Repeat = pathA()
        val b2Repeat = pathB()
        assertWithMessage("판정 (v) FAIL — 경로 A 가 동일 입력에서 비결정이다 (a2=$a2, 재측정=$a2Repeat)")
            .that(hypot((a2.x - a2Repeat.x).toDouble(), (a2.y - a2Repeat.y).toDouble()))
            .isLessThan(TOLERANCE_PX)
        assertWithMessage("판정 (v) FAIL — 경로 B 가 동일 입력에서 비결정이다 (b2=$b2, 재측정=$b2Repeat)")
            .that(b2Repeat).isEqualTo(b2)
    }

    // ==========================================================================================
    // Stage 1.3-a — 층1 L1-a Δ-추종 가드 초안 (pre-fix RED 채록, 프로덕션 무접촉)
    // ==========================================================================================

    /**
     * Stage 1.3-a — Planning §4.7.1 L1-a(Δ-추종) 의 초안. `anchorScreenPx` 는 두 시나리오에서
     * **동일**하게 두고, popup 의 부모(오프셋 Box) padding 만 (+20dp, −20dp) 변주한다(인셋 가드
     * 선례의 "합 보존" 설계와 동형 — 캔버스 rect 원점만 이동시키는 시나리오).
     *
     * # pre-fix RED (본 채록의 목적)
     *
     * pre-fix [AnchorPositionProvider] 는 `anchorBounds`(부모 위치가 반영되는 프레임워크 측정값)
     * 를 전혀 소비하지 않으므로, 부모 padding 을 바꿔도 popup 의 window 좌표(경로 B — 프로브 1
     * 확정 경로)는 **불변**이다. 이 불변 자체가 원점 오차 결함의 실측 증거이며, Stage 4 의 확정
     * L1-a 가드는 동일 산식에서 **Δ 정확 추종**(post-fix GREEN)으로 반전되어야 한다.
     *
     * 이 클래스는 초안이다 — 확정판(테스트 tag·하네스 config 인셋 가드 선례 승계)은 Stage 4 가
     * 작성한다. 여기서는 pre-fix 상태의 Δ=(0,0) 관측만 채록한다.
     */
    @Test
    fun `Stage1_3-a 층1 L1-a 초안 — 부모 padding 변주에도 popup window 좌표가 불변이다 (pre-fix RED)`() {
        var paddingStart by mutableStateOf(130.dp)
        var paddingTop by mutableStateOf(104.dp)
        val fixedAnchor = Offset(37f, 29f)

        composeTestRule.setContent {
            DocunoteTheme {
                Box(Modifier.testTag(ROOT_MARKER_TAG)) {
                    Box(Modifier.padding(start = paddingStart, top = paddingTop)) {
                        SelectedElementContextMenu(
                            anchorScreenPx = fixedAnchor,
                            actions = listOf(SelectedElementMenuAction.Delete),
                            onAction = {},
                            onDismiss = {},
                            modifier = Modifier.testTag(POPUP_SURFACE_TAG)
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        fun pathBOnly(): IntOffset {
            val shadowWm = Shadows.shadowOf(composeTestRule.activity.windowManager) as ShadowWindowManagerImpl
            val popupView = shadowWm.views.first { it.javaClass.simpleName == POPUP_LAYOUT_CLASS_NAME }
            val params = popupView.layoutParams as WindowManager.LayoutParams
            return IntOffset(params.x, params.y)
        }

        val scenario1 = pathBOnly()

        // 시나리오 2 — 부모 padding 만 변주(+20dp start, −20dp top). anchorScreenPx 는 불변.
        paddingStart = 150.dp
        paddingTop = 84.dp
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        val scenario2 = pathBOnly()

        val deltaX = scenario2.x - scenario1.x
        val deltaY = scenario2.y - scenario1.y
        println(
            "STAGE1_3A_RED_RECORD scenario1=$scenario1 scenario2=$scenario2 " +
                "actualDelta=($deltaX, $deltaY) expectedDeltaIfFixed=(20, -20)"
        )

        // pre-fix RED 채록 — 결함 상태의 실제 거동(Δ=(0,0))을 GREEN 으로 고정한다. Stage 4 확정
        // 가드는 이 부호를 반전해 "Δ 정확 추종"을 GREEN 조건으로 삼는다.
        assertWithMessage(
            "Stage 1.3-a RED 재현 실패 — 부모 padding 변주에 popup 좌표가 반응했다" +
                " (Δ=($deltaX, $deltaY)) — pre-fix 결함이 이미 없어졌거나 하네스가 달라졌다는" +
                " 신호이므로 이 Stage 의 pre-fix 전제를 재검토해야 한다"
        ).that(IntOffset(deltaX, deltaY)).isEqualTo(IntOffset(0, 0))
    }

    private companion object {
        private const val ROOT_MARKER_TAG = "PROBE1_ROOT_MARKER"
        private const val POPUP_SURFACE_TAG = "PROBE1_POPUP_SURFACE"
        private const val POPUP_LAYOUT_CLASS_NAME = "PopupLayout"
        private const val DELTA_X = 51f
        private const val DELTA_Y = 73f

        /** 레이아웃 정수화 + Robolectric 프레임 스케줄 여유 (px). 기대값 재유도에 쓰지 않는다. */
        private const val TOLERANCE_PX = 2.0

        /** [androidx.compose.ui.window.PopupLayout] 의 `recalculateWindowPosition` 프레임당 1회
         * 스로틀 대비 — 최소 1프레임 진행. */
        private const val FRAME_ADVANCE_MS = 32L
    }
}
