package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.KeyEvent as NativeKeyEvent
import android.view.View
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PermanentPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * 편집 창의 focus 가 키보드 모드에서 빈 순간 첫 진입이 IME 기본 focus 소유자에게 동기로
 * 배정되는지를 실 [EditorScreenHost] 로 판정하는 가드(editor Spec §18.1 · §18.3).
 *
 * # 결함 기제
 *
 * 하드웨어 Enter 의 KeyDown 이 IME 에 소비되지 않고 앱에 오면 창은 터치 모드를 벗어나고, 입력
 * 모드가 Keyboard 가 되어 앱 바의 아이콘 버튼도 focus 를 받을 수 있게 된다. LAYOUT 탭 mm 필드의
 * 완료 처리 `clearFocus()` 는 View 의 `clearFocus()` 까지 내려가고, 터치 모드가 아니면 Android
 * 가 루트에 새 focus 를 요청한다(refocus). Compose 의 초기 focus 탐색은 화면 좌상단의 앱 바
 * 뒤로가기 버튼을 고르고, IME 기본 소유자의 재획득(다음 프레임의 effect)보다 먼저 도착한 같은
 * 키의 KeyUp 이 Compose clickable 의 "KeyUp 단독 클릭" 으로 그 버튼을 눌러 편집 화면을 떠난다.
 * 진입 리다이렉트는 refocus 가 고르는 진입처를 그 자리에서 IME 기본 소유자로 고정한다.
 *
 * # 하네스
 *
 * - 터치 모드는 `ViewRootImpl.ensureTouchMode` 를 반사 호출해 **명시**한다 — Robolectric 의 창은
 *   처음부터 터치 모드가 아니므로, 비터치 전제를 묵시적으로 기대지 않는다
 * - 키는 조립 루트 [View] 의 `dispatchKeyEvent` 로 보낸다 — IME 단계와 `ViewRootImpl` 입력 단계는
 *   거치지 않는다(실기기의 IME 소비 여부는 이 계층이 관측하지 못한다)
 * - **KeyDown 과 KeyUp 사이에 노드 조회 · idle 을 두지 않는다** — Compose 테스트의 노드 조회는
 *   조회 전에 UI 를 idle 까지 진행시켜, 그 사이 재획득 effect 가 돌면 수정 전 코드에서도 이탈이
 *   사라진다(공허 통과)
 * - KeyDown 직후 focus 보유자는 테스트 시계를 멈춘 채(`mainClock.autoAdvance = false`) 조회한다 —
 *   시계가 멈춰 재획득 effect 가 돌지 않으므로 조회가 동기 배정 결과를 그대로 본다
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorFocusEntryGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var navigateUpCount = 0
    private lateinit var rootView: View
    private lateinit var store: ViewModelStore

    /** 실 호스트 → 페이지 tap(세션 활성) → LAYOUT 탭 → "좌측" mm 필드 focus(양보 획득). */
    private fun hostAndFocusLeftMarginField() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        store = PageNavigationGuardHarness.hostEditor(
            composeTestRule,
            onNavigateUp = { navigateUpCount++ },
        ) { rootView = it }
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.onNodeWithContentDescription("레이아웃").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertWithMessage("전제 실패 — \"좌측\" mm 필드가 focus 를 받지 못했다")
            .that(isLeftFieldFocused())
            .isTrue()
    }

    private fun setTouchMode(inTouchMode: Boolean) {
        val viewRoot = ReflectionHelpers.callInstanceMethod<Any>(rootView, "getViewRootImpl")
        ReflectionHelpers.callInstanceMethod<Boolean>(
            viewRoot,
            "ensureTouchMode",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, inTouchMode),
        )
    }

    private fun dispatchEnter(action: Int): Boolean =
        rootView.dispatchKeyEvent(NativeKeyEvent(action, NativeKeyEvent.KEYCODE_ENTER))

    private fun isLeftFieldFocused(): Boolean =
        composeTestRule.onNodeWithText("좌측").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Focused) == true

    private fun leftMarginEmu(): Long =
        (PageNavigationGuardHarness.resolveEditorViewModel(store).document.value.pages.first() as PermanentPage)
            .pageSettings.margins.left

    private fun focusedNodes(): List<SemanticsNode> =
        composeTestRule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()

    @Test
    fun `비터치 모드에서 mm 필드 Enter 의 KeyDown 직후 KeyUp 이 와도 편집 화면을 떠나지 않는다`() {
        hostAndFocusLeftMarginField()
        val marginBefore = leftMarginEmu()
        setTouchMode(false)

        dispatchEnter(NativeKeyEvent.ACTION_DOWN)
        dispatchEnter(NativeKeyEvent.ACTION_UP)
        val navigateUpAtKeyUp = navigateUpCount
        composeTestRule.waitForIdle()

        assertWithMessage("Enter 의 KeyUp 이 앱 바 뒤로가기를 눌러 편집 화면을 떠났다")
            .that(navigateUpAtKeyUp)
            .isEqualTo(0)
        assertWithMessage("Enter 가 \"좌측\" 필드에 닿지 않았다 — 필드가 여전히 focus 다(키 미도달 공허 통과 차단)")
            .that(isLeftFieldFocused())
            .isFalse()
        assertWithMessage("무편집 Enter 가 좌측 여백을 바꿨다")
            .that(leftMarginEmu())
            .isEqualTo(marginBefore)
    }

    @Test
    fun `터치 모드에서 mm 필드 Enter 는 편집 화면을 떠나지 않는다`() {
        hostAndFocusLeftMarginField()
        setTouchMode(true)

        dispatchEnter(NativeKeyEvent.ACTION_DOWN)
        dispatchEnter(NativeKeyEvent.ACTION_UP)
        composeTestRule.waitForIdle()

        assertWithMessage("터치 모드의 Enter 가 편집 화면을 떠났다")
            .that(navigateUpCount)
            .isEqualTo(0)
    }

    @Test
    fun `비터치 모드에서 KeyDown 과 KeyUp 사이에 프레임이 지나면 편집 화면을 떠나지 않는다`() {
        hostAndFocusLeftMarginField()
        setTouchMode(false)

        dispatchEnter(NativeKeyEvent.ACTION_DOWN)
        composeTestRule.waitForIdle()
        dispatchEnter(NativeKeyEvent.ACTION_UP)
        composeTestRule.waitForIdle()

        assertWithMessage("프레임이 지난 뒤의 KeyUp 이 편집 화면을 떠나게 했다")
            .that(navigateUpCount)
            .isEqualTo(0)
    }

    @Test
    fun `비터치 모드에서 값을 고친 mm 필드 Enter 는 값을 확정하고 편집 화면에 남는다`() {
        hostAndFocusLeftMarginField()
        composeTestRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("25")
        composeTestRule.waitForIdle()
        setTouchMode(false)

        dispatchEnter(NativeKeyEvent.ACTION_DOWN)
        dispatchEnter(NativeKeyEvent.ACTION_UP)
        val navigateUpAtKeyUp = navigateUpCount
        composeTestRule.waitForIdle()

        assertWithMessage("값을 고친 Enter 의 KeyUp 이 편집 화면을 떠나게 했다")
            .that(navigateUpAtKeyUp)
            .isEqualTo(0)
        assertWithMessage("Enter 가 좌측 여백 25 mm(900,000 EMU)를 확정하지 않았다")
            .that(leftMarginEmu())
            .isEqualTo(900_000L)
    }

    @Test
    fun `비터치 모드에서 mm 필드 Enter 의 KeyDown 직후 focus 는 IME 기본 소유자가 쥔다`() {
        hostAndFocusLeftMarginField()
        setTouchMode(false)
        composeTestRule.mainClock.autoAdvance = false

        dispatchEnter(NativeKeyEvent.ACTION_DOWN)
        val focused = focusedNodes()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val description = focused.map { node ->
            "contentDescription=${node.config.getOrNull(SemanticsProperties.ContentDescription)} " +
                "editable=${node.config.contains(SemanticsProperties.EditableText)} bounds=${node.boundsInRoot}"
        }
        assertWithMessage("KeyDown 직후 focus 노드가 1개가 아니다 — 실제=$description")
            .that(focused)
            .hasSize(1)
        val owner = focused.single()
        assertWithMessage("KeyDown 직후 focus 가 IME 통로 필드(1×1 dp 편집 노드)가 아니다 — 실제=$description")
            .that(
                owner.config.contains(SemanticsProperties.EditableText) &&
                    owner.boundsInRoot.width <= 1f && owner.boundsInRoot.height <= 1f
            )
            .isTrue()
    }
}
