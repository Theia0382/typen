package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [ImeSessionController] 전이 규칙 가드 — 트리거별 활성 · 비활성 전이와 비활성화의 부수 순서를 기록 대역으로 잰다. 기대값은
 * UI 조립 Spec §13.3 트리거 표 · editor Spec §18.8 에서 수기로 옮겼다.
 *
 * | 관측 | 조건 | 기대 |
 * |---|---|---|
 * | 비활성화 | 트리거 무관 | 조합 확정 → 선택 접기 → 상태 쓰기(접기 시점에는 아직 활성) |
 * | 비활성화 | 편집형 양보 획득 | 조합 확정만 · 선택 접기 없음 |
 * | element | (선택 있음, 조작 없음) | 비활성화 / 그 밖 무동작 |
 * | 획 · 지우개 놓음 | 횟수 증가 | 비활성화 / 같은 값 · 감소 무동작 · 첫 값은 기준점 |
 * | 키보드 하강 | 활성 · 양보 0 | 선택 접기 포함 비활성화 |
 * | 키보드 하강 | 활성 · 양보 ≥ 1 | 선택 접기 없이 비활성화 |
 * | 키보드 하강 · 앱 이탈 | 비활성 | 무동작(조합 확정도 없음) |
 * | 양보 카운터 | ≥ 1 · 활성 | 선택 접기 없이 비활성화 |
 * | 양보 카운터 | 0 · 비활성 | 선택 접기만 |
 * | 수식 패널 재개 | 대기 ∧ 양보 0(해제 처분 뒤) ∧ 활동 창 focus ∧ 키보드 내려감 | 그 조건이 마지막으로 갖춰진 관측에서 켬(반환 true) |
 * | 수식 패널 재개 대기 | tap 활성 · 앱 이탈 · 재개 요청 아닌 닫힘 | 대기 해제 |
 */
class ImeSessionControllerTest {

    private val calls = mutableListOf<String>()

    private fun controller(initialStroke: Long = 0L, initialEraser: Long = 0L): ImeSessionController {
        lateinit var target: ImeSessionController
        target = ImeSessionController(
            finalizeComposing = { calls += "finalize(active=${target.active})" },
            collapseSelection = { calls += "collapse(active=${target.active})" },
            initialStrokeReleases = initialStroke,
            initialEraserReleases = initialEraser,
        )
        return target
    }

    private fun activeController(initialStroke: Long = 0L, initialEraser: Long = 0L) =
        controller(initialStroke, initialEraser).also {
            it.activate(ImeSessionTrigger.TAP)
            calls.clear()
        }

    @Test
    fun `활성화는 비활성에서만 상태를 켜고 부수 호출이 없다`() {
        val session = controller()
        assertThat(session.active).isFalse()

        session.activate(ImeSessionTrigger.TAP)
        session.activate(ImeSessionTrigger.LONG_PRESS)

        assertThat(session.active).isTrue()
        assertThat(calls).isEmpty()
    }

    @Test
    fun `비활성화는 조합 확정 다음 선택 접기 다음 상태 쓰기 순서다`() {
        val session = activeController()

        session.deactivate(ImeSessionTrigger.TAP_OUTSIDE_PAGE)

        assertThat(calls).containsExactly("finalize(active=true)", "collapse(active=true)").inOrder()
        assertThat(session.active).isFalse()
    }

    @Test
    fun `편집형 양보 획득 비활성화는 선택을 접지 않는다`() {
        val session = activeController()

        session.deactivate(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)

        assertThat(calls).containsExactly("finalize(active=true)")
        assertThat(session.active).isFalse()
    }

    @Test
    fun `이미 비활성이어도 비활성화는 조합 확정과 선택 접기를 한다`() {
        val session = controller()

        session.deactivate(ImeSessionTrigger.SHAPE_TOOL)

        assertThat(calls).containsExactly("finalize(active=false)", "collapse(active=false)").inOrder()
        assertThat(session.active).isFalse()
    }

    @Test
    fun `element 는 선택 있음 · 조작 없음일 때만 비활성화한다`() {
        val session = activeController()

        session.onElementSelection(elementSelected = true, transformActive = true)
        session.onElementSelection(elementSelected = false, transformActive = false)
        assertThat(session.active).isTrue()

        session.onElementSelection(elementSelected = true, transformActive = false)
        assertThat(session.active).isFalse()
        assertThat(calls).containsExactly("finalize(active=true)", "collapse(active=true)").inOrder()
    }

    @Test
    fun `획 놓음은 첫 기준점보다 늘 때만 비활성화한다`() {
        val session = activeController(initialStroke = 3L)

        session.onStrokeReleases(3L)
        session.onStrokeReleases(2L)
        assertThat(session.active).isTrue()

        session.onStrokeReleases(3L)
        assertThat(session.active).isFalse()
        assertThat(calls).containsExactly("finalize(active=true)", "collapse(active=true)").inOrder()

        calls.clear()
        session.onStrokeReleases(3L)
        assertThat(calls).isEmpty()
    }

    @Test
    fun `지우개 놓음은 첫 기준점보다 늘 때만 비활성화한다`() {
        val session = activeController(initialEraser = 5L)

        session.onEraserReleases(5L)
        assertThat(session.active).isTrue()

        session.onEraserReleases(6L)
        assertThat(session.active).isFalse()
        assertThat(calls).containsExactly("finalize(active=true)", "collapse(active=true)").inOrder()
    }

    @Test
    fun `키보드 하강은 양보가 없으면 선택을 접고 양보가 있으면 접지 않는다`() {
        val withoutClaim = activeController()
        withoutClaim.onImeVisibility(visible = true, editableFocusClaims = 0)
        assertThat(withoutClaim.active).isTrue()
        withoutClaim.onImeVisibility(visible = false, editableFocusClaims = 0)
        assertThat(withoutClaim.active).isFalse()
        assertThat(calls).containsExactly("finalize(active=true)", "collapse(active=true)").inOrder()

        calls.clear()
        val withClaim = activeController()
        withClaim.onImeVisibility(visible = false, editableFocusClaims = 1)
        assertThat(withClaim.active).isFalse()
        assertThat(calls).containsExactly("finalize(active=true)")
    }

    @Test
    fun `비활성 세션의 키보드 하강과 앱 이탈은 무동작이다`() {
        val session = controller()

        session.onImeVisibility(visible = false, editableFocusClaims = 0)
        session.onAppPause()

        assertThat(calls).isEmpty()
        assertThat(session.active).isFalse()
    }

    @Test
    fun `앱 이탈은 활성 세션을 선택 접기와 함께 끈다`() {
        val session = activeController()

        session.onAppPause()

        assertThat(session.active).isFalse()
        assertThat(calls).containsExactly("finalize(active=true)", "collapse(active=true)").inOrder()
    }

    @Test
    fun `양보 카운터는 획득 때 접지 않고 끄며 해제 때 비활성이면 선택만 접는다`() {
        val session = activeController()

        session.onEditableFocusClaims(1)
        assertThat(session.active).isFalse()
        assertThat(calls).containsExactly("finalize(active=true)")

        calls.clear()
        session.onEditableFocusClaims(2)
        assertThat(calls).isEmpty()

        session.onEditableFocusClaims(0)
        assertThat(calls).containsExactly("collapse(active=false)")
    }

    /**
     * 수식 패널을 연 동안: 활동 창 키보드가 떠 있고(패널 소스 칸의 키보드) focus 는 패널 창 쪽이었다가 돌아온 상태. 닫힘 신호 ·
     * 양보 0 이 와도 키보드가 아직 내려가지 않았으면 켜지 않고, 패널 창 제거의 키보드 하강을 관측한 그 호출에서 켠다.
     */
    @Test
    fun `수식 패널 재개는 키보드 하강을 관측하기 전에는 켜지 않고 하강 관측에서 켠다`() {
        val session = controller()
        session.onImeVisibility(visible = true, editableFocusClaims = 1)
        session.onWindowFocus(focused = true, editableFocusClaims = 1)
        session.onFormulaPanelClosed(resumeImeSession = true)

        assertThat(session.onEditableFocusClaims(0)).isFalse()
        assertThat(session.active).isFalse()

        assertThat(session.onImeVisibility(visible = false, editableFocusClaims = 0)).isTrue()
        assertThat(session.active).isTrue()
        assertThat(session.formulaPanelResumePending).isFalse()
    }

    @Test
    fun `대조 — 재개를 요청하지 않은 닫힘은 같은 순서에서도 켜지 않는다`() {
        val session = controller()
        session.onImeVisibility(visible = true, editableFocusClaims = 1)
        session.onWindowFocus(focused = true, editableFocusClaims = 1)
        session.onFormulaPanelClosed(resumeImeSession = false)

        assertThat(session.onEditableFocusClaims(0)).isFalse()
        assertThat(session.onImeVisibility(visible = false, editableFocusClaims = 0)).isFalse()
        assertThat(session.active).isFalse()
    }

    /** 하드웨어 키보드만 — 키보드 가시성은 한 번도 참이 아니다. 활동 창 focus 회복 전에는 켜지 않는다. */
    @Test
    fun `수식 패널 재개는 활동 창 focus 를 되찾기 전에는 켜지 않는다`() {
        val session = controller()
        session.onImeVisibility(visible = false, editableFocusClaims = 1)
        session.onWindowFocus(focused = false, editableFocusClaims = 1)
        session.onFormulaPanelClosed(resumeImeSession = true)

        assertThat(session.onEditableFocusClaims(0)).isFalse()
        assertThat(session.active).isFalse()

        assertThat(session.onWindowFocus(focused = true, editableFocusClaims = 0)).isTrue()
        assertThat(session.active).isTrue()
    }

    @Test
    fun `수식 패널 재개는 양보 해제의 선택 접기 뒤에 켠다`() {
        val session = controller()
        session.onImeVisibility(visible = false, editableFocusClaims = 1)
        session.onWindowFocus(focused = true, editableFocusClaims = 1)
        session.onFormulaPanelClosed(resumeImeSession = true)

        assertThat(session.onEditableFocusClaims(0)).isTrue()

        assertThat(calls).containsExactly("collapse(active=false)")
        assertThat(session.active).isTrue()
    }

    /**
     * 패널 창 제거로 양보 카운터는 이미 0 인데 양보 해제 처분(선택 접기)이 아직 돌지 않은 사이에 활동 창 focus 회복이 먼저
     * 관측되면 켜지 않고, 처분한 그 호출에서 선택을 접은 뒤 켠다.
     */
    @Test
    fun `수식 패널 재개는 양보 해제 처분 전의 focus 관측에서 켜지 않는다`() {
        val session = controller()
        session.onEditableFocusClaims(1)
        session.onImeVisibility(visible = false, editableFocusClaims = 1)
        session.onWindowFocus(focused = false, editableFocusClaims = 1)
        session.onFormulaPanelClosed(resumeImeSession = true)

        assertThat(session.onWindowFocus(focused = true, editableFocusClaims = 0)).isFalse()
        assertThat(session.active).isFalse()

        assertThat(session.onEditableFocusClaims(0)).isTrue()
        assertThat(calls).containsExactly("collapse(active=false)")
        assertThat(session.active).isTrue()
    }

    @Test
    fun `tap 활성은 수식 패널 재개 대기를 내려 뒤의 키보드 하강이 다시 켜지 않는다`() {
        val session = controller()
        session.onImeVisibility(visible = true, editableFocusClaims = 1)
        session.onWindowFocus(focused = true, editableFocusClaims = 1)
        session.onFormulaPanelClosed(resumeImeSession = true)
        session.onEditableFocusClaims(0)

        session.activate(ImeSessionTrigger.TAP)
        assertThat(session.formulaPanelResumePending).isFalse()

        session.deactivate(ImeSessionTrigger.KEYBOARD_DISMISSED)
        assertThat(session.onImeVisibility(visible = false, editableFocusClaims = 0)).isFalse()
        assertThat(session.onWindowFocus(focused = true, editableFocusClaims = 0)).isFalse()
        assertThat(session.active).isFalse()
    }

    @Test
    fun `앱 이탈은 비활성 세션에서도 수식 패널 재개 대기를 내린다`() {
        val session = controller()
        session.onFormulaPanelClosed(resumeImeSession = true)

        session.onAppPause()

        assertThat(session.formulaPanelResumePending).isFalse()
        assertThat(session.active).isFalse()
        assertThat(calls).isEmpty()
    }

    @Test
    fun `재개를 요청하지 않은 닫힘은 남은 재개 대기를 내린다`() {
        val session = controller()
        session.onFormulaPanelClosed(resumeImeSession = true)

        session.onFormulaPanelClosed(resumeImeSession = false)

        assertThat(session.formulaPanelResumePending).isFalse()
    }

    @Test
    fun `수식 패널 재개 판정은 네 조건이 모두일 때만 참이다`() {
        assertThat(shouldResumeImeAfterFormulaPanel(pendingResume = true, editableFocusClaims = 0, windowFocused = true, imeVisible = false)).isTrue()
        assertThat(shouldResumeImeAfterFormulaPanel(pendingResume = false, editableFocusClaims = 0, windowFocused = true, imeVisible = false)).isFalse()
        assertThat(shouldResumeImeAfterFormulaPanel(pendingResume = true, editableFocusClaims = 1, windowFocused = true, imeVisible = false)).isFalse()
        assertThat(shouldResumeImeAfterFormulaPanel(pendingResume = true, editableFocusClaims = 0, windowFocused = false, imeVisible = false)).isFalse()
        assertThat(shouldResumeImeAfterFormulaPanel(pendingResume = true, editableFocusClaims = 0, windowFocused = true, imeVisible = true)).isFalse()
    }

    @Test
    fun `양보가 없는 활성 세션의 카운터 0 관측은 무동작이다`() {
        val session = activeController()

        session.onEditableFocusClaims(0)

        assertThat(calls).isEmpty()
        assertThat(session.active).isTrue()
    }
}
