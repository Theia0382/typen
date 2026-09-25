package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.View
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.ViewCompat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.editor.keyboardDismissEdgePreservesSelection
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 소프트 키보드 표출→비표출 하강 시작 에지 실호스팅 가드(editor Spec §18.8) — IME 인셋의
 * `imeAnimationTarget` 이 >0→0 으로 전이하면, 유예·pending·타이머 없이 즉시 IME 세션을
 * `Inactive` 로 전이시키고(caret 소거·선택 접기 포함) focus 자체는 유지함을 [PageNavigationGuardHarness]
 * 의 `viewCapture` 로 얻은 실 [View] 위에 [ViewCompat.dispatchApplyWindowInsets] 로 주입해 잰다.
 *
 * 표출만으로는 전이가 없고(대조 leg①), 이미 비활성인 세션은 하강 주입에도 무영향이며(leg②),
 * 같은 표출 값을 재주입해도(에지가 아니므로) 무영향임(leg③)을 인접 대조로 함께 봉인한다.
 *
 * 위 실호스팅 leg 들은 전부 편집형 필드 claim 이 없는(claims=0) 경로만 잰다 — 하강이 claim>0
 * 동안 선택을 보존하는 갈래([keyboardDismissEdgePreservesSelection])는 하네스로 claim 을
 * 걸 통로가 없어, 순수 함수를 직접 호출하는 leg 하나로 별도 봉인한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class ImeSessionKeyboardDismissGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `T23 keyboard dismiss start edge deactivates ime session immediately`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        lateinit var capturedView: View
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule) { view -> capturedView = view }
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 선택이 비-collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = IME_SHOWN_BOTTOM_PX),
            )
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule,
            "대조 ① — 표출 주입만으로는 세션이 비활성화되면 안 된다(에지 아님, 레벨 유지)",
        )

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = 0, plantImeAtZero = true),
            )
        }
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "T23 — 하강 시작 에지(>0→0) 뒤 세션이 즉시 비활성화돼야 한다",
        )
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        assertWithMessage("T23 — 세션 비활성화는 선택을 접어야 한다(비활성 ∧ claim 0 ⇒ collapsed 불변식)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
    }

    @Test
    fun `T23 leg1 show injection alone keeps the session active`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        lateinit var capturedView: View
        PageNavigationGuardHarness.hostEditor(composeTestRule) { view -> capturedView = view }
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        PageNavigationGuardHarness.assertSessionActive(composeTestRule, "사전조건 — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = IME_SHOWN_BOTTOM_PX),
            )
        }
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule,
            "leg① — 표출 주입만으로는 세션이 활성 상태를 유지해야 한다",
        )
    }

    /**
     * leg② — 비활성 사전에서 하강 에지를 주입해도 비활성으로 남는다. 관측자 유무와 무관하게
     * 성립하므로 구현 전후 모두 GREEN 이며, **판별 대상은 극성 역전뿐**이다 — 관측자가 `!visible`
     * 대신 `visible` 을 게이트로 삼거나 `activateImeSession` 을 부르는 형상이면 이 leg 만 RED 가
     * 된다. 판별력 있는 본가드는 활성 사전에서 하강 에지를 주입하는
     * `T23 keyboard dismiss start edge deactivates ime session immediately` 쪽이다. 이 구분을
     * 지우면 vacuous leg 로 오인된다.
     */
    @Test
    fun `T23 leg2 inactive precondition, 300 to 0 injection leaves the session inactive`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        lateinit var capturedView: View
        PageNavigationGuardHarness.hostEditor(composeTestRule) { view -> capturedView = view }
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "사전조건 — 프렐류드 tap 없이 진입하면 세션은 비활성이어야 한다",
        )

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = IME_SHOWN_BOTTOM_PX),
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = 0, plantImeAtZero = true),
            )
        }
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "leg② — 이미 비활성인 세션은 300→0 주입에도 상태가 바뀌면 안 된다(관측 전용 leg)",
        )
    }

    @Test
    fun `T23 leg3 re-injecting the same shown value is not an edge and keeps the session active`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        lateinit var capturedView: View
        PageNavigationGuardHarness.hostEditor(composeTestRule) { view -> capturedView = view }
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = IME_SHOWN_BOTTOM_PX),
            )
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertSessionActive(composeTestRule, "사전조건 — 최초 표출 주입 뒤 세션이 활성이어야 한다")

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = IME_SHOWN_BOTTOM_PX),
            )
        }
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule,
            "leg③ — 같은 표출 값 재주입은 에지가 아니므로 세션이 활성 상태를 유지해야 한다",
        )
    }

    /**
     * 순수 leg — [keyboardDismissEdgePreservesSelection] 규칙 표를 하네스 없이 직접 잰다.
     * claims=0(편집형 필드 claim 없음)은 하강이 선택을 접어야(`false`) 하고, claims=1·2(하나
     * 이상 걸림)는 접지 않아야(`true`) 한다 — 위 하네스 leg 들은 claims=0 경로만 실호스팅으로
     * 봉인하므로, claim 이 걸린 경로는 이 순수 leg 가 유일한 판정면이다.
     */
    @Test
    fun `keyboardDismissEdgePreservesSelection returns false at zero claims and true once a claim is held`() {
        assertWithMessage("claims=0 — 편집형 claim 이 없으면 하강은 선택을 접어야 한다(트리거 KEYBOARD_DISMISSED)")
            .that(keyboardDismissEdgePreservesSelection(editableFocusClaims = 0)).isFalse()
        assertWithMessage("claims=1 — 편집형 claim 이 하나 걸려 있으면 하강이 선택을 보존해야 한다(트리거 EDITABLE_FIELD_CLAIM)")
            .that(keyboardDismissEdgePreservesSelection(editableFocusClaims = 1)).isTrue()
        assertWithMessage("claims=2 — 편집형 claim 이 여럿 걸려 있어도 하강이 선택을 보존해야 한다")
            .that(keyboardDismissEdgePreservesSelection(editableFocusClaims = 2)).isTrue()
    }

    private companion object {
        /** 표출 주입 ime bottom — 프로브([WindowInsetsInjectionProbeTest])와 동일 규모. */
        private const val IME_SHOWN_BOTTOM_PX = 300
    }
}
