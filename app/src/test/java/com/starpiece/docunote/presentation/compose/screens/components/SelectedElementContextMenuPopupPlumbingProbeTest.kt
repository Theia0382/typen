package com.starpiece.docunote.presentation.compose.screens.components

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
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
 * Popup sub-window 배치가 이 하네스(Robolectric)에서 관측 가능한지를 봉인하는 plumbing 가드.
 *
 * # 무엇을 재는가 — 두 측정 경로의 규약
 *
 * [SelectedElementContextMenu] 를 기지 offset·기지 크기의 부모 아래 직접 emit 하고, provider 가
 * 내는 배치가 (1) semantics 트리 경로([androidx.compose.ui.semantics.SemanticsNode.positionOnScreen],
 * **경로 A**) 와 (2) 프레임워크 window 배치 경로([android.view.WindowManager.LayoutParams], **경로 B**
 * — [org.robolectric.shadows.ShadowWindowManagerImpl.getViews] 로 `PopupLayout` view 를 식별해
 * `layoutParams` 를 직독) 에서 각각 어떻게 나타나는지를 잰다.
 *
 * **실측 규약 (이 환경의 고정 사실)**: 경로 A 는 경로 B 와 같은 값이다 — 이 하네스(Robolectric 4.17)는
 * `WindowManager.addView` 로 등록된 sub-window 의 창 오프셋(LayoutParams x/y)을 View 트리의 "screen
 * 위치" 합성에 반영한다. 관측값: anchor 변주 전 경로 A `(138, 104)` = 경로 B `(138, 104)`, 변주 뒤
 * 경로 A `(189, 154)` = 경로 B `(189, 154)`. 경로 A 의 값은 하네스가 그 합성을 하는지에 달려 있어
 * 하네스 구현에 따라 의미가 갈린다 — 합성을 하지 않는 하네스에서는 각 window 의 root view 가 자기
 * 로컬 `(0,0)` 을 screen origin 으로 삼아 상시 `(0, 0)` 을 반환한다. 경로 B 는 provider 반환값이 창
 * params 로 채택됐는지를 직접 읽으므로 그 합성 구현에 기대지 않는다. 따라서 좌표를 재는 모든 상위
 * 가드(층1)의 측정 경로는 **경로 B 단독**이다.
 *
 * 이 파일이 유지하는 임무는 그 규약 자체의 감시다 — Robolectric · Compose BOM 상향으로 하네스의
 * sub-window 위치 합성 규약이 조용히 바뀌면 이 파일이 RED 가 되어 층1 측정 경로 선택을 다시 보게 한다:
 * 경로 A 는 여전히 경로 B 와 같은가, 두 경로는 여전히 anchor 변화에 반응하는가, 두 측정이 결정론적인가.
 * **정확한 목적지 값의 오라클은 이 파일이 갖지 않는다** — 층1
 * ([SelectedElementContextMenuOriginGuardTest], 실 [EditorCanvas] 결선)과 층2
 * ([AnchorPositionProviderPlacementGuardTest], provider 직접 호출 리터럴)가 전담한다.
 *
 * # 왜 anchor 변주로 재는가 (부모 offset 변주가 아니라)
 *
 * 부모 offset 변주는 "provider 가 원점 항을 소비하는가" 를 재는 오라클이지 "plumbing 이 성립하는가"
 * 를 재는 오라클이 아니다 — 원점 소비를 재는 것은 층1 의 L1-a(Δ-추종)가 담당한다. 이 파일은
 * `anchorScreenPx` 자체를 2회 변주해, provider 반환값의 변화가 실제 창 좌표에 전파되는지만 잰다.
 *
 * # 부모는 비-퇴화 크기다 (양축 반응 확보)
 *
 * 부모 Box 에 크기를 주어 `anchorBounds` 가 폭·높이 0 인 퇴화 rect 가 되지 않게 한다. 퇴화 rect
 * 에서는 provider 의 clamp 가 `coerceIn(min, min)` 이 되어 x 가 항상 `R.left` 로 붕괴하고, 반응이
 * 세로 분기 전이 하나에만 걸려 popup 메트릭 편차(실기기 48dp vs Robolectric 52dp 계열)로 AC 와
 * 무관하게 흔들릴 수 있다. 부모 offset·크기는 인셋 가드 선례의 캔버스 rect
 * (`(130, 104)`~`(1020, 1250)dp`)를 **등가 구성**한 값이며, 밴드·패널 폭의 실값 봉인은
 * [EditorInsetSingleCountGuardTest] 에 위임한다(이 파일은 그 좌표를 상수로만 소비한다).
 *
 * # 프로덕션 접촉 0
 *
 * 이 파일은 production 코드를 어떤 방식으로도 수정하지 않는다 — [SelectedElementContextMenu] 의
 * 공개 시그니처만 소비한다.
 *
 * # 측정 의미 경계
 *
 * 경로 B 는 "창 픽셀이 화면 그 자리에 있다" 가 아니라 "프레임워크가 provider 반환값을 창
 * LayoutParams 로 채택했다" 를 잰다 — 실배치(screen 합성 결과)는 AC4 실기기 소관이다.
 *
 * @see SelectedElementContextMenuSeamAndTransformProbeTest 프로브 2 — seam·non-identity·P2 판별
 * @see SelectedElementContextMenuOriginGuardTest 층1 확정 가드 — anchor 값의 정확한 window 좌표 반영
 * @see AnchorPositionProviderPlacementGuardTest 층2 확정 가드 — provider 순수 분기·clamp 정책 리터럴 오라클
 */
/**
 * Compose Popup 이 `WindowManager` 에 등록하는 sub-window view 의 클래스 단순명 — 이 패키지의
 * popup 가드들이 `ShadowWindowManagerImpl.views` 에서 popup 창을 식별하는 단일 기준이다
 * (`androidx.compose.ui.window.PopupLayout` 은 라이브러리 internal 이라 타입으로 참조할 수 없다).
 * Compose BOM 상향으로 이 이름이 바뀌면 popup 을 찾지 못해 관련 가드가 일제히 RED 가 된다.
 */
internal const val POPUP_LAYOUT_VIEW_SIMPLE_NAME = "PopupLayout"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class SelectedElementContextMenuPopupPlumbingProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `plumbing 규약 — 경로 A 는 경로 B 와 같고 둘 다 anchor 변주에 반응한다`() {
        var anchor by mutableStateOf(Offset(37f, 29f))

        composeTestRule.setContent {
            DocunoteTheme {
                // 트리 최외곽 — 메인 root 의 화면 원점 전제 측정용 마커.
                Box(Modifier.testTag(ROOT_MARKER_TAG)) {
                    // 기지 offset·크기 부모 — 인셋 가드 선례 캔버스 rect 의 등가 구성
                    //   (원점 130dp/104dp, 크기 890x1146dp). 비-퇴화 anchorBounds 확보용.
                    Box(
                        Modifier
                            .offset(x = PARENT_START_DP, y = PARENT_TOP_DP)
                            .requiredSize(width = PARENT_WIDTH_DP, height = PARENT_HEIGHT_DP)
                    ) {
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

        // 전제 — 메인 root 는 화면 (0,0) 에 있다. 이 전제가 무너지면 이하 좌표 산술의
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
            val popupView = views.firstOrNull { it.javaClass.simpleName == POPUP_LAYOUT_VIEW_SIMPLE_NAME }
            assertWithMessage(
                "경로 B 판정 (ii) — ${POPUP_LAYOUT_VIEW_SIMPLE_NAME} view 를 windowManager.views 에서" +
                    " 찾지 못했다 (등록된 view = ${views.map { it.javaClass.simpleName }})"
            ).that(popupView).isNotNull()
            val layoutParams = popupView!!.layoutParams
            assertWithMessage(
                "경로 B 판정 (iii) — ${POPUP_LAYOUT_VIEW_SIMPLE_NAME}.layoutParams 가" +
                    " WindowManager.LayoutParams 로 캐스팅되지 않는다 (실 타입 = ${layoutParams.javaClass})"
            ).that(layoutParams).isInstanceOf(WindowManager.LayoutParams::class.java)
            val wmParams = layoutParams as WindowManager.LayoutParams
            return IntOffset(wmParams.x, wmParams.y)
        }

        val a1 = pathA()
        val b1 = pathB()

        // anchorScreenPx 변주 — provider 반환값 변화가 창 좌표에 전파되는지 잰다.
        anchor = Offset(anchor.x + DELTA_X, anchor.y + DELTA_Y)
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        val a2 = pathA()
        val b2 = pathB()

        // 판정 (i) — anchor 변경에도 두 경로 모두 popup 좌표가 불변이면 실패.
        val pathAUnchanged = hypot((a2.x - a1.x).toDouble(), (a2.y - a1.y).toDouble()) < TOLERANCE_PX
        val pathBUnchanged = hypot((b2.x - b1.x).toDouble(), (b2.y - b1.y).toDouble()) < TOLERANCE_PX
        assertWithMessage(
            "판정 (i) FAIL — 경로 A·B 모두 anchorScreenPx 변주(+${DELTA_X}, +${DELTA_Y})에 불변이다" +
                " (a1=$a1, a2=$a2, b1=$b1, b2=$b2) — plumbing 전면 불성립"
        ).that(pathAUnchanged && pathBUnchanged).isFalse()

        // 경로 A 규약 — 각 측정 시점에서 경로 B 와 같은 값이다 (클래스 KDoc "실측 규약").
        //   이 단언이 깨지는 것은 결함이 아니라 하네스의 sub-window 위치 합성 규약이 바뀐 신호이며,
        //   층1 측정 경로 선택(경로 B 단독)을 다시 보게 한다.
        assertWithMessage(
            "경로 A 가 경로 B 와 갈렸다 — 하네스의 sub-window 위치 합성 규약이 바뀐 신호이므로 층1 측정" +
                " 경로 선택(경로 B 단독)을 재검토하라 (a1=$a1, b1=$b1, a2=$a2, b2=$b2)"
        ).that(hypot((a1.x - b1.x).toDouble(), (a1.y - b1.y).toDouble()) < TOLERANCE_PX &&
            hypot((a2.x - b2.x).toDouble(), (a2.y - b2.y).toDouble()) < TOLERANCE_PX).isTrue()

        // 판정 (v) — 동일 입력 재측정 결정론 (비결정 배제). 두 경로 모두 같은 입력에서 같은 값을
        // 다시 내야 한다.
        val a2Repeat = pathA()
        val b2Repeat = pathB()
        assertWithMessage("판정 (v) FAIL — 경로 A 가 동일 입력에서 비결정이다 (a2=$a2, 재측정=$a2Repeat)")
            .that(hypot((a2.x - a2Repeat.x).toDouble(), (a2.y - a2Repeat.y).toDouble()))
            .isLessThan(TOLERANCE_PX)
        assertWithMessage("판정 (v) FAIL — 경로 B 가 동일 입력에서 비결정이다 (b2=$b2, 재측정=$b2Repeat)")
            .that(b2Repeat).isEqualTo(b2)
    }

    private companion object {
        private const val ROOT_MARKER_TAG = "PROBE1_ROOT_MARKER"
        private const val POPUP_SURFACE_TAG = "PROBE1_POPUP_SURFACE"

        /** 인셋 가드 선례 캔버스 rect 의 등가 구성 — 원점 (130, 104)dp, 크기 890x1146dp. */
        private val PARENT_START_DP = 130.dp
        private val PARENT_TOP_DP = 104.dp
        private val PARENT_WIDTH_DP = 890.dp
        private val PARENT_HEIGHT_DP = 1146.dp

        private const val DELTA_X = 51f
        private const val DELTA_Y = 73f

        /** 레이아웃 정수화 + Robolectric 프레임 스케줄 여유 (px). 기대값 재유도에 쓰지 않는다. */
        private const val TOLERANCE_PX = 2.0

        /** [androidx.compose.ui.window.PopupLayout] 의 `recalculateWindowPosition` 프레임당 1회
         * 스로틀 대비 — 최소 1프레임 진행. */
        private const val FRAME_ADVANCE_MS = 32L
    }
}
