package com.starpiece.docunote.presentation.compose.toolbar

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.testing.compose.keyDown
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * mm 여백 필드의 Enter/소프트 완료(`ImeAction.Done`) 결선 — HW 대역(G-a)·소프트 대역(G-c) 가드
 * 단독 하네스(P34 — `LayoutTabMarginCommitTest` 는 blur-commit 계약 클래스라 무수정 보존, 본
 * 클래스가 신규 IME action 결선 전담).
 *
 * # 매체 정당성
 *
 * `LayoutTab` 단독 트리(조상 결선·IME 기본 소유자 부재)를 쓴다. focus **탈취자**가 없어도
 * pre-fix RED 가 재현되는 이유는, 결선 이전 HW Enter 가 `ImeAction.Default` 로 귀착해
 * **완전 no-op**(키보드 hide 조차 없음)이기 때문이다 — "Enter 후에도 필드가 focus 를
 * 유지한다" 가 탈취자 없이 결정론적으로 재현된다. 문서 키 라우팅 복귀(AC-a ⓑ) 축은 이
 * 단독 트리로 관측할 수 없으므로 별도로 `MarginFocusClaimIntegrationTest`(G-b)가 진다.
 *
 * # 오라클 — 증분 `== 1` (`≥1` 아님)
 *
 * 오라클은 ⓐ `assertIsNotFocused()`(blur) ⓑ Enter/완료 **직전 크기를 baseline** 으로 잡은
 * 이후 emit 증분이 정확히 `1` 이고 그 1건의 `left = 1_980_000L`(55mm) 이다. `≥1` 이 아니라
 * `== 1` 인 이유는, D1 이 기각한 옵션 A(`onDone` 에서 commit 을 직접 호출)를 섞은 구현이
 * 들어와도 "증분 ≥1" 은 통과하기 때문이다 — 이중 commit 은 같은 값의 emit 2건으로 남아
 * `≥1` 을 만족시키지만 `== 1` 은 배제한다. 이 오라클이 **"commit 트리거는 blur 단독"**
 * (SSoT)의 유일한 자동 봉인 주체다.
 *
 * # 면 수 — 좌측 1면
 *
 * Enter 결선은 `MarginTextField` 내부의 `keyboardOptions`/`keyboardActions` 인자로 4면이
 * 한 몸을 공유한다 — claim 콜백(호출부 4곳의 개별 인자)처럼 면별 누락이 실재할 수 있는
 * 구조가 아니므로, "네 면 중 하나만 배선됐다" 가설이 구조적으로 성립하지 않는다. 4면
 * 복제(`MarginFocusClaimIntegrationTest` C-5c~C-5e 선례)는 그 가설이 실재하는 claim 배관에
 * 대한 대응이라 본 건에는 적용하지 않는다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33],
 * qualifiers = "w1280dp-h800dp-land")` — [LayoutTabMarginCommitTest] 동형.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LayoutTabMarginImeActionTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun hostWithoutFeedback(seed: PageSettings, onEmitted: (PageMargins) -> Unit) {
        composeRule.setContent {
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = seed,
                    onPageSettingsChanged = { onEmitted(it.margins) },
                    selectedMarginPreset = MarginPreset.CUSTOM,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    private val seedMargins = PageMargins(
        left = 1_440_000L,
        top = 1_440_000L,
        right = 1_440_000L,
        bottom = 1_440_000L
    )

    /**
     * 키 전달 양성 컨트롤 (pre-fix RED 의 원인 축 분리) — 이 클래스가 처음 키를 주입하는
     * 하네스이므로(C-8 선례는 다른 하네스), `performKeyPress` 가 실제로 mm 필드까지
     * 도달함을 먼저 확인해 둔다. 이 컨트롤이 GREEN 인 위에서만 "Enter RED = 결선 부재" 로
     * 판정할 수 있다(C-8 절차 동형 — mm 필드 내장 KeyMapping 이 Backspace 로 텍스트를
     * 편집함을 직접 관측). 입력값은 **숫자**("12")를 쓴다 — mm 필드는
     * `KeyboardType.Decimal` 전용 필터(`^\d*\.?\d*$`)로 비숫자 입력을 거부하므로(C-8 의
     * "ab"→"a" 는 필터 없는 범용 필드 대상이라 이 필드에는 적용되지 않는다), "12"→DEL→"1"
     * 로 대체한다.
     */
    @Test
    fun keyPress_positiveControl_deleteEditsFieldText() {
        hostWithoutFeedback(PageSettings(margins = seedMargins)) {}

        composeRule.onNodeWithText("좌측").assertExists(
            "좌측 mm 필드 노드를 찾지 못했다 — MarginPreset.CUSTOM 주입이 mm 필드를 노출하지 않았다"
        ).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("12")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performKeyPress(keyDown(NativeKeyEvent.KEYCODE_DEL))
        composeRule.waitForIdle()

        composeRule.onNodeWithText("1").assertExists(
            "performKeyPress(KEYCODE_DEL) 가 mm 필드까지 도달하지 않았다 — 이 하네스의 키 " +
                "전달 자체가 죽어 있으면 이후 Enter RED 를 결선 부재로 오독할 수 있다(양성 컨트롤)"
        )
    }

    /**
     * G-a — HW Enter 는 필드를 blur 시키고, blur-commit 경로로 정확히 1건만 commit 된다.
     *
     * # pre-fix RED 의 실측 범위 (과장 방지)
     *
     * 결선 부재 상태에서 Enter 는 `ImeAction.Default` 로 귀착해 완전 no-op 이므로 두 오라클
     * ⓐ blur ⓑ commit 증분 `== 1` 이 모두 성립하지 않는다. 다만 **실측으로 관측된 RED 는
     * ⓐ 한 축**이다 — 단언 순서상 `assertIsNotFocused()` 에서 먼저 중단돼 증분 단언은
     * 실행되지 않는다. ⓑ 는 같은 근본 원인(no-op)에서 연역되는 축이지 별도 실측이 아니며,
     * RED 실측 증거를 인용할 때 두 축을 나란히 세우지 않는다.
     */
    @Test
    fun g_a_hwEnter_blursFieldAndCommitsExactlyOnce() {
        val recorded = mutableListOf<PageMargins>()
        hostWithoutFeedback(PageSettings(margins = seedMargins)) { recorded += it }

        composeRule.onNodeWithText("좌측").assertExists(
            "좌측 mm 필드 노드를 찾지 못했다 — MarginPreset.CUSTOM 주입이 mm 필드를 노출하지 않았다"
        ).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").assertIsFocused()

        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("55")
        composeRule.waitForIdle()

        // mount 잡음(필드 4개의 무변경 commit) 이후, 그리고 이번 입력이 아직 commit 되지 않은
        //   시점을 baseline 으로 잡는다 — Enter 가 유일한 blur 원인이 되도록 이 시퀀스 중
        //   다른 노드는 클릭하지 않는다.
        val baseline = recorded.size

        composeRule.onNodeWithText("좌측").performKeyPress(keyDown(NativeKeyEvent.KEYCODE_ENTER))
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").assertIsNotFocused()

        val afterEnter = recorded.drop(baseline)
        assertWithMessage(
            "HW Enter 이후 commit 증분이 정확히 1건이 아니다 — 실제=${afterEnter.size}건 " +
                "(0건이면 결선 부재, 2건 이상이면 commit 트리거 2중화 혼입) — 값들=$afterEnter"
        )
            .that(afterEnter)
            .hasSize(1)
        assertWithMessage(
            "HW Enter 로 commit 된 좌측 여백이 입력값 55mm(1,980,000 EMU)와 다르다 — " +
                "실제=${afterEnter.single()}"
        )
            .that(afterEnter.single().left)
            .isEqualTo(1_980_000L)
    }

    /**
     * G-c — 소프트 "완료"(`performImeAction`)도 G-a 와 동일하게 blur + commit 정확히 1건으로
     * 귀결된다(결선 봉인).
     *
     * # 정직성 한계 (R2·R3 — RED 증거로 쓰지 않는다)
     *
     * `performImeAction` 은 동작 전에 `hasImeAction(Default).not()` 을 전제 단언한다. pre-fix
     * 필드는 `imeAction` 미지정(해소값 `Default`)이라 이 전제가 즉시 `Failed to perform IME
     * action.` 으로 죽는다 — 이는 **프레임워크 전제 실패**이지 값 적용 부재의 증거가 아니다.
     * 이 RED 를 pre-fix 증거로 인용하지 않는다(AC-c 의 RED 정본은 G-a 뿐이다). 또한
     * `EditorInfo ↔ InputConnection` 실 플랫폼 왕복(Default→소프트 키보드 상의 Done 승격)은
     * Robolectric 이 재현하지 못하므로, 본 GREEN 은 "명시한 `ImeAction.Done` 이 그대로
     * 온다" 수준의 결선 봉인이다 — 소프트 완료의 1차 증거는 실기기 확인이다.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun g_c_softDone_blursFieldAndCommitsExactlyOnce() {
        val recorded = mutableListOf<PageMargins>()
        hostWithoutFeedback(PageSettings(margins = seedMargins)) { recorded += it }

        composeRule.onNodeWithText("좌측").assertExists(
            "좌측 mm 필드 노드를 찾지 못했다 — MarginPreset.CUSTOM 주입이 mm 필드를 노출하지 않았다"
        ).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").assertIsFocused()

        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("55")
        composeRule.waitForIdle()

        val baseline = recorded.size

        composeRule.onNodeWithText("좌측").performImeAction()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").assertIsNotFocused()

        val afterDone = recorded.drop(baseline)
        assertWithMessage(
            "소프트 완료 이후 commit 증분이 정확히 1건이 아니다 — 실제=${afterDone.size}건 " +
                "— 값들=$afterDone"
        )
            .that(afterDone)
            .hasSize(1)
        assertWithMessage(
            "소프트 완료로 commit 된 좌측 여백이 입력값 55mm(1,980,000 EMU)와 다르다 — " +
                "실제=${afterDone.single()}"
        )
            .that(afterDone.single().left)
            .isEqualTo(1_980_000L)
    }
}
