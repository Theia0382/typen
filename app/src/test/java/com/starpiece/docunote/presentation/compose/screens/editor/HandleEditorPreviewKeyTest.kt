package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.ui.input.key.KeyEvent
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.editor.ClipboardAction
import com.starpiece.docunote.presentation.compose.editor.PageNavRequest
import com.starpiece.docunote.presentation.compose.editor.handleEditorPreviewKey
import com.starpiece.docunote.presentation.compose.editor.isEditableFieldFocused
import com.starpiece.docunote.testing.compose.keyDown
import com.starpiece.docunote.testing.compose.keyUp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 조상 Box.onPreviewKeyEvent 결선 본문 [handleEditorPreviewKey] 단위 테스트(P31) — D2
 * pass-through 판정이 결선 수준에서 부수효과 0 을 실제로 보장하는지 검증한다.
 *
 * production 이 호출하는 [handleEditorPreviewKey] 를 직접 호출한다(forward replica 아님). 부수효과
 * ([EditorCommand] dispatch / composing finalize / buffer reset / 클립보드 액션 위임) 는 전부
 * 콜백 인자로 노출되므로, 각 케이스가 호출 횟수를 직접 오라클로 삼는다 — production 경로가 실제로
 * 이 함수를 관통함은 `EditorScreen.kt` 의 `Box.onPreviewKeyEvent` 결선(`onCommand` 는 DEBUG 채록 뒤
 * `editorViewModel.dispatch` 를 호출하는 lambda, `onFinalizeComposing`/`onResetBuffer` 는
 * `imeCoordinator::finalizeComposingIfActive` / `imeCoordinator::resetBuffer` 메서드 참조,
 * `onClipboardAction` 은 `onCutAction`/`onCopyAction`/`onPasteAction` host 콜백으로 위임하는
 * lambda 로 결선)이 보장한다.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **C-6bⓐ** | `editableFieldFocused=true` × {Backspace, DirectionLeft, 문자, Ctrl+Z} | 반환 false + 3 콜백 호출 0회(부수효과 0) |
 * | **C-6bⓑ** | `editableFieldFocused=false` × navigation 키(Backspace) | `onFinalizeComposing` 1회 + `onCommand` 1회(기존 동작 보존) |
 * | **C-6bⓒ** | `editableFieldFocused=false` × 문자 키 | 미소비(false) + 부수효과 0 |
 * | **C-6c** | `isEditableFieldFocused(claims=1, imeHasFocus=true)` 가 `false` 인 상태의 Ctrl/bare 키 | 소비(true) + 문서 command 발화(R9 — stale claim 누수 차단) |
 * | **C-6d** | 동일 타건의 Enter `KeyUp`(`ACTION_UP`) | 미소비(false) + 3 콜백 호출 0회 — KeyDown-only 가드가 유일 차단자 |
 *
 * C-6d 는 선재 가드(`if (keyEvent.type != KeyEventType.KeyDown) return false`)의 회귀 봉인이라
 * **guard-first 대상이 아니다** — pre-fix 부터 GREEN 이며, 이 결선(mm 필드 Enter → focus 해제)이
 * 처음으로 이 축을 load-bearing 으로 만들었을 뿐 자체는 신규 동작이 아니다.
 *
 * # 검증 시나리오 — 페이지 전환(AC5, D6=A, 신설)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **C-10a** | bare PageDown/PageUp | `onPageNavigate` 1회 발화(NEXT_PAGE/PREVIOUS_PAGE) + 소비(true) + `onCommand`/`onFinalizeComposing`/`onResetBuffer` 호출 0회(문서 불변 조작) |
 * | **C-10b** | Ctrl+Home/End | `onPageNavigate` 1회 발화(FIRST_PAGE/LAST_PAGE) + 소비(true) + 나머지 3 콜백 호출 0회 |
 * | **C-10c** | `editableFieldFocused=true` 의 PageDown/Ctrl+End | 반환 false + 4 콜백 호출 0회(pass-through — 부수효과 0) |
 *
 * # 검증 시나리오 — bare Home/End 결선 + composing guard bare 한정(D7, P20, 신설)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **C-11a** | bare DirectionUp/DirectionDown | `onFinalizeComposing` 1회 + `onCommand` 1회([MoveDirection.Up]/[MoveDirection.Down], [MoveGranularity.Line]) + `onResetBuffer` 1회 + 소비(true) — `navigationOrControlKeys` 무변경 회귀 봉인 |
 * | **C-11b** | bare Home/End | `onFinalizeComposing` 1회(bare 전용 guard) + `onCommand` 1회([MoveDirection.LineStart]/[MoveDirection.LineEnd], [MoveGranularity.Line]) + `onResetBuffer` 1회 + 소비(true) |
 * | **C-11c** | `editableFieldFocused=true` 의 bare Home | 반환 false + 3 콜백 호출 0회(pass-through — 부수효과 0) |
 * | **C-11d** | Ctrl+DirectionLeft | `onFinalizeComposing` 1회 유지(무조건 원소) + `onCommand` 0회 + 소비(true) — composing guard 의 bare 한정이 기존 8키 판정을 바꾸지 않음을 잠근다 |
 *
 * # 검증 시나리오 — Shift+방향키 ExtendSelection · Ctrl+X/C/V 클립보드(editor Spec §24.4 · 참고: §9.4·§23.5, 신설)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **C-12a** | Shift+DirectionRight | `onFinalizeComposing` 1회 + `onCommand`([EditorCommand.ExtendSelection]) 1회 + `onResetBuffer` 1회 + 소비(true) |
 * | **C-12b** | Ctrl+X · Ctrl+V | `onFinalizeComposing` 1회 + `onClipboardAction(Cut/Paste)` 1회 + `onResetBuffer` 1회 + 소비(true) |
 * | **C-12c** | Ctrl+C | `onFinalizeComposing` 0회 + `onClipboardAction(Copy)` 1회 + `onResetBuffer` 0회 + 소비(true) — 복사는 문서 불변이라 composing regulation 생략 |
 * | **C-12d** | `editableFieldFocused=true` × {Shift+DirectionRight, Ctrl+X, Ctrl+C} | 반환 false + 5 콜백 호출 0회(pass-through 계약(editor Spec §18.4) 부수효과 0) |
 * | **C-12e** | bare `Key.Cut`/`Key.Copy` | Ctrl 경로와 동일 규율([BareKeyRoute.Clipboard] → `runClipboardAction` 공유) |
 * | **C-12f** | transformActive=true × {bare Key.Cut, Ctrl+X} | bare 는 clipboardActions=[Cut](게이트 없음) · Ctrl+X 는 비어있음(resolveCtrlShortcut transform 게이트) |
 *
 * # 검증 시나리오 — Ctrl+A 전체 선택 결선(editor Spec §24.8, 신설)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **C-13a** | Ctrl+A | `onFinalizeComposing` → `onCommand(SelectPageText)` → `onResetBuffer` 순서로 각 1회 + 소비(true) |
 * | **C-13b** | `editableFieldFocused=true` 의 Ctrl+A | 반환 false + 3 콜백 호출 0회(pass-through 계약(editor Spec §18.4) 부수효과 0) |
 * | **C-13c** | Ctrl+Shift+A | 소비(true) + dispatch 0(no-op swallow) |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class HandleEditorPreviewKeyTest : BaseTest() {

    /** [handleEditorPreviewKey] 의 5 콜백 호출을 기록하는 spy. */
    private class RecordedEffects {
        val commands = mutableListOf<EditorCommand>()
        val pageNavigateRequests = mutableListOf<PageNavRequest>()
        val clipboardActions = mutableListOf<ClipboardAction>()

        /** [onFinalizeComposing]/[onCommand]/[onResetBuffer] 세 콜백의 호출 순서(C-13a 전용). */
        val callOrder = mutableListOf<String>()
        var finalizeComposingCalls = 0
            private set
        var resetBufferCalls = 0
            private set

        fun invoke(
            keyEvent: KeyEvent,
            editableFieldFocused: Boolean,
            transformActive: Boolean = false,
        ): Boolean = handleEditorPreviewKey(
            keyEvent = keyEvent,
            editableFieldFocused = editableFieldFocused,
            transformActive = transformActive,
            onCommand = { callOrder.add("command"); commands.add(it) },
            onFinalizeComposing = { callOrder.add("finalize"); finalizeComposingCalls++ },
            onResetBuffer = { callOrder.add("reset"); resetBufferCalls++ },
            onPageNavigate = { pageNavigateRequests.add(it) },
            onClipboardAction = { clipboardActions.add(it) },
        )
    }

    // ================================================================================
    // C-6b — handleEditorPreviewKey 결선 (P31)
    // ================================================================================

    /**
     * C-6bⓐ — `editableFieldFocused = true` 상태에서 Backspace/DirectionLeft/문자/Ctrl+Z 전건이
     * 반환 false + 3 콜백 호출 0회(부수효과 0)다 — D2 pass-through 의 핵심 계약. composing guard
     * 는 이 상태에서 아예 건너뛰므로(navigation 키라도) `onFinalizeComposing` 도 호출되지 않는다.
     */
    @Test
    fun c6ba_editableFieldFocused_allKeys_zeroSideEffects() {
        val cases = listOf(
            keyDown(NativeKeyEvent.KEYCODE_DEL),
            keyDown(NativeKeyEvent.KEYCODE_DPAD_LEFT),
            keyDown(NativeKeyEvent.KEYCODE_A),
            keyDown(NativeKeyEvent.KEYCODE_Z, metaState = NativeKeyEvent.META_CTRL_ON),
        )
        for (keyEvent in cases) {
            val effects = RecordedEffects()
            val consumed = effects.invoke(keyEvent, editableFieldFocused = true)
            assertThat(consumed).isFalse()
            assertThat(effects.commands).isEmpty()
            assertThat(effects.finalizeComposingCalls).isEqualTo(0)
            assertThat(effects.resetBufferCalls).isEqualTo(0)
            assertThat(effects.clipboardActions).isEmpty()
        }
    }

    /**
     * C-6bⓑ — `editableFieldFocused = false`(문서 편집 상태) 의 navigation 키(Backspace)는
     * `onFinalizeComposing` 1회 + `onCommand` 1회로 기존 동작을 보존한다(D1/D2 도입 전 회귀 없음).
     */
    @Test
    fun c6bb_documentEditing_navigationKey_finalizesComposingAndDispatches() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(keyDown(NativeKeyEvent.KEYCODE_DEL), editableFieldFocused = false)
        assertThat(consumed).isTrue()
        assertThat(effects.finalizeComposingCalls).isEqualTo(1)
        assertThat(effects.commands).containsExactly(EditorCommand.DeleteBackward)
    }

    /**
     * C-6bⓒ — `editableFieldFocused = false` 상태의 문자 키는 미소비(false) + 부수효과 0 이다 —
     * 문자 키는 composing guard 대상 집합(`navigationOrControlKeys`)에 포함되지 않으므로
     * `onFinalizeComposing` 도 호출되지 않는다(문자 InsertText 는 IME onValueChange 단일 경로).
     */
    @Test
    fun c6bc_documentEditing_charKey_notConsumedZeroSideEffects() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(keyDown(NativeKeyEvent.KEYCODE_A), editableFieldFocused = false)
        assertThat(consumed).isFalse()
        assertThat(effects.commands).isEmpty()
        assertThat(effects.finalizeComposingCalls).isEqualTo(0)
        assertThat(effects.resetBufferCalls).isEqualTo(0)
    }

    // ================================================================================
    // C-6c — R9 (stale claim + IME 재획득 조합의 누수 차단)
    // ================================================================================

    /**
     * C-6c — `isEditableFieldFocused(claims=1, imeHasFocus=true)` 는 `false` 다(claim 이 stale 로
     * 남았어도 IME 필드가 focus 를 되찾으면 편집형 필드 focus 상태가 아니다 — [isEditableFieldFocused]
     * KDoc). 그 `false` 를 [handleEditorPreviewKey] 에 그대로 전달하면 Ctrl/bare 키 모두 문서 편집
     * 경로로 **소비**되어 누수가 차단됨을 봉인한다(R9).
     */
    @Test
    fun c6c_staleClaimWithImeFocused_isNotEditableFocused_andKeysAreConsumed() {
        val editableFieldFocused = isEditableFieldFocused(editableFocusClaims = 1, imeHasFocus = true)
        assertThat(editableFieldFocused).isFalse()

        val bareEffects = RecordedEffects()
        assertThat(
            bareEffects.invoke(keyDown(NativeKeyEvent.KEYCODE_DEL), editableFieldFocused)
        ).isTrue()
        assertThat(bareEffects.commands).containsExactly(EditorCommand.DeleteBackward)

        val ctrlEffects = RecordedEffects()
        assertThat(
            ctrlEffects.invoke(
                keyDown(NativeKeyEvent.KEYCODE_Z, metaState = NativeKeyEvent.META_CTRL_ON),
                editableFieldFocused,
            )
        ).isTrue()
        assertThat(ctrlEffects.commands).containsExactly(EditorCommand.Undo)
    }

    // ================================================================================
    // C-6d — 동일 타건 KeyUp 이중 사상 부재 (선재 가드 회귀 봉인, guard-first 대상 아님)
    // ================================================================================

    /**
     * C-6d — Enter `KeyUp`(`ACTION_UP`)은 KeyDown-only 가드에 의해 즉시 미소비로 반환되고
     * 3 콜백 어느 것도 호출되지 않는다. `editableFieldFocused = false`(문서 편집 상태)를 써서
     * `false` 반환의 유일 원인이 편집형 pass-through(C-6bⓐ) 가 아니라 KeyDown-only 가드임을
     * 가른다.
     */
    @Test
    fun c6d_keyUp_zeroSideEffects() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyUp(NativeKeyEvent.KEYCODE_ENTER),
            editableFieldFocused = false,
        )
        assertThat(consumed).isFalse()
        assertThat(effects.commands).isEmpty()
        assertThat(effects.finalizeComposingCalls).isEqualTo(0)
        assertThat(effects.resetBufferCalls).isEqualTo(0)
        assertThat(effects.clipboardActions).isEmpty()
    }

    // ================================================================================
    // C-10 — 페이지 전환 결선 (AC5, D6=A)
    // ================================================================================

    /**
     * C-10a — bare PageDown/PageUp 은 `onPageNavigate` 를 1회 발화하고 소비(true)한다. 뷰포트
     * 전용 조작이라(D6=A) `onCommand`/`onFinalizeComposing`/`onResetBuffer` 어느 것도 호출되지
     * 않는다 — Page Up/Down 이 composing guard 대상 집합(`navigationOrControlKeys`)에 포함되지
     * 않으므로 composing 강제 commit 도 발생하지 않는다.
     */
    @Test
    fun c10a_barePageKeys_dispatchOnPageNavigate_zeroOtherEffects() {
        val downEffects = RecordedEffects()
        val downConsumed = downEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_PAGE_DOWN), editableFieldFocused = false,
        )
        assertThat(downConsumed).isTrue()
        assertThat(downEffects.pageNavigateRequests).containsExactly(PageNavRequest.NEXT_PAGE)
        assertThat(downEffects.commands).isEmpty()
        assertThat(downEffects.finalizeComposingCalls).isEqualTo(0)
        assertThat(downEffects.resetBufferCalls).isEqualTo(0)

        val upEffects = RecordedEffects()
        val upConsumed = upEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_PAGE_UP), editableFieldFocused = false,
        )
        assertThat(upConsumed).isTrue()
        assertThat(upEffects.pageNavigateRequests).containsExactly(PageNavRequest.PREVIOUS_PAGE)
        assertThat(upEffects.commands).isEmpty()
        assertThat(upEffects.finalizeComposingCalls).isEqualTo(0)
        assertThat(upEffects.resetBufferCalls).isEqualTo(0)
    }

    /**
     * C-10b — Ctrl+Home/End 는 `onPageNavigate` 를 1회 발화하고(FIRST_PAGE/LAST_PAGE) 소비(true)
     * 한다. Undo/Redo 경로와 달리 `onFinalizeComposing`/`onResetBuffer` 는 호출되지 않는다(문서
     * 불변 조작).
     */
    @Test
    fun c10b_ctrlHomeEnd_dispatchOnPageNavigate_zeroOtherEffects() {
        val homeEffects = RecordedEffects()
        val homeConsumed = homeEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_MOVE_HOME, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
        )
        assertThat(homeConsumed).isTrue()
        assertThat(homeEffects.pageNavigateRequests).containsExactly(PageNavRequest.FIRST_PAGE)
        assertThat(homeEffects.commands).isEmpty()
        assertThat(homeEffects.finalizeComposingCalls).isEqualTo(0)
        assertThat(homeEffects.resetBufferCalls).isEqualTo(0)

        val endEffects = RecordedEffects()
        val endConsumed = endEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_MOVE_END, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
        )
        assertThat(endConsumed).isTrue()
        assertThat(endEffects.pageNavigateRequests).containsExactly(PageNavRequest.LAST_PAGE)
        assertThat(endEffects.commands).isEmpty()
        assertThat(endEffects.finalizeComposingCalls).isEqualTo(0)
        assertThat(endEffects.resetBufferCalls).isEqualTo(0)
    }

    /**
     * C-10c — `editableFieldFocused = true` 의 PageDown/Ctrl+End 는 D2 pass-through 계약대로
     * 반환 false + 5 콜백(commands/finalizeComposing/resetBuffer/pageNavigateRequests/
     * clipboardActions) 호출 0회다.
     */
    @Test
    fun c10c_editableFieldFocused_pageKeys_zeroSideEffects() {
        val downEffects = RecordedEffects()
        val downConsumed = downEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_PAGE_DOWN), editableFieldFocused = true,
        )
        assertThat(downConsumed).isFalse()
        assertThat(downEffects.pageNavigateRequests).isEmpty()
        assertThat(downEffects.commands).isEmpty()
        assertThat(downEffects.finalizeComposingCalls).isEqualTo(0)
        assertThat(downEffects.resetBufferCalls).isEqualTo(0)
        assertThat(downEffects.clipboardActions).isEmpty()

        val endEffects = RecordedEffects()
        val endConsumed = endEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_MOVE_END, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = true,
        )
        assertThat(endConsumed).isFalse()
        assertThat(endEffects.pageNavigateRequests).isEmpty()
        assertThat(endEffects.commands).isEmpty()
        assertThat(endEffects.finalizeComposingCalls).isEqualTo(0)
        assertThat(endEffects.resetBufferCalls).isEqualTo(0)
        assertThat(endEffects.clipboardActions).isEmpty()
    }

    // ================================================================================
    // C-11 — bare Home/End → LineStart/LineEnd 결선 + composing guard bare 한정(D7, P20)
    // ================================================================================

    /**
     * C-11a — bare DirectionUp/DirectionDown(`editableFieldFocused=false`)은 `onFinalizeComposing`
     * 1회 + `onCommand` 1회([EditorCommand.MoveCursor] Up/Down·[MoveGranularity.Line]) +
     * `onResetBuffer` 1회 + 소비(true)다. `navigationOrControlKeys` 판정은 이 Stage 에서 바꾸지
     * 않으므로(P20) 회귀 봉인이다.
     */
    @Test
    fun c11a_bareDirectionUpDown_finalizesComposingAndDispatches() {
        val upEffects = RecordedEffects()
        val upConsumed = upEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_DPAD_UP), editableFieldFocused = false,
        )
        assertThat(upConsumed).isTrue()
        assertThat(upEffects.finalizeComposingCalls).isEqualTo(1)
        assertThat(upEffects.commands).containsExactly(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Up, MoveGranularity.Line))
        )
        assertThat(upEffects.resetBufferCalls).isEqualTo(1)

        val downEffects = RecordedEffects()
        val downConsumed = downEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_DPAD_DOWN), editableFieldFocused = false,
        )
        assertThat(downConsumed).isTrue()
        assertThat(downEffects.finalizeComposingCalls).isEqualTo(1)
        assertThat(downEffects.commands).containsExactly(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line))
        )
        assertThat(downEffects.resetBufferCalls).isEqualTo(1)
    }

    /**
     * C-11b — bare Home/End(`editableFieldFocused=false`)는 [MoveDirection.LineStart]/
     * [MoveDirection.LineEnd] `MoveCursor` 로 dispatch 되고, bare 전용 guard 집합
     * (`bareOnlyComposingGuardKeys`)이 `onFinalizeComposing` 1회를 발화한 뒤 `onResetBuffer`
     * 1회 + 소비(true)로 이어진다.
     */
    @Test
    fun c11b_bareHomeEnd_finalizesComposingAndDispatchesLineStartLineEnd() {
        val homeEffects = RecordedEffects()
        val homeConsumed = homeEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_MOVE_HOME), editableFieldFocused = false,
        )
        assertThat(homeConsumed).isTrue()
        assertThat(homeEffects.finalizeComposingCalls).isEqualTo(1)
        assertThat(homeEffects.commands).containsExactly(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineStart, MoveGranularity.Line))
        )
        assertThat(homeEffects.resetBufferCalls).isEqualTo(1)

        val endEffects = RecordedEffects()
        val endConsumed = endEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_MOVE_END), editableFieldFocused = false,
        )
        assertThat(endConsumed).isTrue()
        assertThat(endEffects.finalizeComposingCalls).isEqualTo(1)
        assertThat(endEffects.commands).containsExactly(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineEnd, MoveGranularity.Line))
        )
        assertThat(endEffects.resetBufferCalls).isEqualTo(1)
    }

    /**
     * C-11c — `editableFieldFocused = true` 의 bare Home 은 D2 pass-through 계약대로 반환 false +
     * 3 콜백 호출 0회다.
     */
    @Test
    fun c11c_editableFieldFocused_bareHome_zeroSideEffects() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_MOVE_HOME), editableFieldFocused = true,
        )
        assertThat(consumed).isFalse()
        assertThat(effects.commands).isEmpty()
        assertThat(effects.finalizeComposingCalls).isEqualTo(0)
        assertThat(effects.resetBufferCalls).isEqualTo(0)
        assertThat(effects.clipboardActions).isEmpty()
    }

    /**
     * C-11d — Ctrl+DirectionLeft 는 P20 최소안(bare 전용 집합 병설)의 무회귀 봉인이다.
     * `DirectionLeft` 는 `navigationOrControlKeys` 의 무조건 원소라 Ctrl 눌림과 무관하게
     * `onFinalizeComposing` 1회가 유지되고, `resolveCtrlShortcut` 이 no-op swallow(`Consume`)로
     * 소비(true)한다. 이 거동을 잠그는 기존 테스트가 0건이라 신설한다.
     */
    @Test
    fun c11d_ctrlDirectionLeft_finalizesComposingAndConsumes() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_DPAD_LEFT, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
        )
        assertThat(consumed).isTrue()
        assertThat(effects.finalizeComposingCalls).isEqualTo(1)
        assertThat(effects.commands).isEmpty()
        assertThat(effects.resetBufferCalls).isEqualTo(0)
    }

    // ================================================================================
    // C-12 — Shift+방향키 ExtendSelection 결선 + Ctrl+X/C/V 클립보드 결선(editor Spec §24.4 · 참고: §9.4·§23.5, 신설)
    // ================================================================================

    /**
     * C-12a — Shift+DirectionRight(`editableFieldFocused=false`)는 `onFinalizeComposing` 1회 +
     * `onCommand`([EditorCommand.ExtendSelection], 같은 [CursorTarget.Direction]) 1회 +
     * `onResetBuffer` 1회 + 소비(true)다 — `DirectionRight` 가 `navigationOrControlKeys` 무조건
     * 원소이므로 추가 결선 없이 선택 생산자 규율(직전 finalize·직후 reset)이 성립한다.
     */
    @Test
    fun c12a_shiftDirectionRight_finalizesComposingAndExtendsSelection() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_DPAD_RIGHT, metaState = NativeKeyEvent.META_SHIFT_ON),
            editableFieldFocused = false,
        )
        assertThat(consumed).isTrue()
        assertThat(effects.finalizeComposingCalls).isEqualTo(1)
        assertThat(effects.commands).containsExactly(
            EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
        )
        assertThat(effects.resetBufferCalls).isEqualTo(1)
    }

    /**
     * C-12b — Ctrl+X(`editableFieldFocused=false`)는 `onFinalizeComposing` 1회 +
     * `onClipboardAction(Cut)` 1회 + `onResetBuffer` 1회 + 소비(true)다(문서 변이
     * 클립보드 액션은 Undo/Redo 와 동형 규율). Ctrl+V 도 `runClipboardAction` 을 Cut 과 공유하므로
     * 동일 규율(finalize 1 · onClipboardAction(Paste) 1 · reset 1)로 함께 봉인한다.
     */
    @Test
    fun c12b_ctrlX_finalizesComposingAndDispatchesClipboardCut() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_X, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
        )
        assertThat(consumed).isTrue()
        assertThat(effects.finalizeComposingCalls).isEqualTo(1)
        assertThat(effects.clipboardActions).containsExactly(ClipboardAction.Cut)
        assertThat(effects.resetBufferCalls).isEqualTo(1)
        assertThat(effects.commands).isEmpty()

        val pasteEffects = RecordedEffects()
        val pasteConsumed = pasteEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_V, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
        )
        assertThat(pasteConsumed).isTrue()
        assertThat(pasteEffects.finalizeComposingCalls).isEqualTo(1)
        assertThat(pasteEffects.clipboardActions).containsExactly(ClipboardAction.Paste)
        assertThat(pasteEffects.resetBufferCalls).isEqualTo(1)
        assertThat(pasteEffects.commands).isEmpty()
    }

    /**
     * C-12c — Ctrl+C(`editableFieldFocused=false`)는 `onFinalizeComposing` 0회 +
     * `onClipboardAction(Copy)` 1회 + `onResetBuffer` 0회 + 소비(true)다 — 복사는 문서를 바꾸지
     * 않으므로 composing regulation 을 건너뛴다(finalize 를 걸면 복사의 부수효과로 조합이
     * commit 되는 문서 변경이 생긴다).
     */
    @Test
    fun c12c_ctrlC_copyWithoutComposingRegulation() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_C, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
        )
        assertThat(consumed).isTrue()
        assertThat(effects.finalizeComposingCalls).isEqualTo(0)
        assertThat(effects.clipboardActions).containsExactly(ClipboardAction.Copy)
        assertThat(effects.resetBufferCalls).isEqualTo(0)
        assertThat(effects.commands).isEmpty()
    }

    /**
     * C-12d — `editableFieldFocused = true` 상태에서 Shift+DirectionRight/Ctrl+X/Ctrl+C 전건이
     * 반환 false + 5 콜백 호출 0회(부수효과 0)다 — pass-through 계약(editor Spec §18.4)이 Shift+방향키·Ctrl+X/C 신설 경로에도
     * 예외 없이 적용됨을 봉인한다.
     */
    @Test
    fun c12d_editableFieldFocused_shiftAndClipboardKeys_zeroSideEffects() {
        val cases = listOf(
            keyDown(NativeKeyEvent.KEYCODE_DPAD_RIGHT, metaState = NativeKeyEvent.META_SHIFT_ON),
            keyDown(NativeKeyEvent.KEYCODE_X, metaState = NativeKeyEvent.META_CTRL_ON),
            keyDown(NativeKeyEvent.KEYCODE_C, metaState = NativeKeyEvent.META_CTRL_ON),
        )
        for (keyEvent in cases) {
            val effects = RecordedEffects()
            val consumed = effects.invoke(keyEvent, editableFieldFocused = true)
            assertThat(consumed).isFalse()
            assertThat(effects.commands).isEmpty()
            assertThat(effects.finalizeComposingCalls).isEqualTo(0)
            assertThat(effects.resetBufferCalls).isEqualTo(0)
            assertThat(effects.clipboardActions).isEmpty()
        }
    }

    /**
     * C-12e — bare(비-Ctrl) `Key.Cut`/`Key.Copy` 전용 키는 [BareKeyRoute.Clipboard]
     * arm 을 거쳐 Ctrl 경로와 같은 `runClipboardAction` 을 관통한다(DRY). `KEYCODE_CUT` 은
     * `onFinalizeComposing` 1회 + `onClipboardAction(Cut)` 1회 + `onResetBuffer` 1회 + 소비(true),
     * `KEYCODE_COPY` 는 finalize 0회 + `onClipboardAction(Copy)` 1회 + reset 0회(복사는 문서
     * 불변이라 composing regulation 생략, C-12c 와 동형) — bare arm 을 `-> false`(pass-through)로
     * 치환해도 다른 어떤 게이트도 이 축을 잡지 못하는 회귀를 봉인한다.
     */
    @Test
    fun c12e_bareClipboardKeys_routeThroughSharedClipboardExecution() {
        val cutEffects = RecordedEffects()
        val cutConsumed = cutEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_CUT),
            editableFieldFocused = false,
        )
        assertThat(cutConsumed).isTrue()
        assertThat(cutEffects.finalizeComposingCalls).isEqualTo(1)
        assertThat(cutEffects.clipboardActions).containsExactly(ClipboardAction.Cut)
        assertThat(cutEffects.resetBufferCalls).isEqualTo(1)
        assertThat(cutEffects.commands).isEmpty()

        val copyEffects = RecordedEffects()
        val copyConsumed = copyEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_COPY),
            editableFieldFocused = false,
        )
        assertThat(copyConsumed).isTrue()
        assertThat(copyEffects.finalizeComposingCalls).isEqualTo(0)
        assertThat(copyEffects.clipboardActions).containsExactly(ClipboardAction.Copy)
        assertThat(copyEffects.resetBufferCalls).isEqualTo(0)
        assertThat(copyEffects.commands).isEmpty()
    }

    /**
     * C-12f — bare `Key.Cut` 전용 키는 element 조작 drag 진행 중(`transformActive = true`)에도
     * [BareKeyRoute.Clipboard] 로 라우팅돼 `onClipboardAction(Cut)` 을 그대로 발화한다 — bare
     * 라우팅(`resolveBareKeyRoute`)은 `transformActive` 를 인자로 받지 않으므로 이 게이트가
     * 없다. 대조로 같은 `transformActive = true` 상태의 Ctrl+X 는 `resolveCtrlShortcut` 의
     * transform 게이트로 무동작 소비(`clipboardActions` 비어있음)한다 — 게이트가 Ctrl 조합
     * 경로에만 걸리고 bare 전용 키 경로는 건드리지 않음을 한 테스트로 대비 확인한다.
     */
    @Test
    fun c12f_transformActive_bareCutBypassesGate_ctrlCutIsGated() {
        val bareEffects = RecordedEffects()
        val bareConsumed = bareEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_CUT),
            editableFieldFocused = false,
            transformActive = true,
        )
        assertThat(bareConsumed).isTrue()
        assertThat(bareEffects.clipboardActions).containsExactly(ClipboardAction.Cut)

        val ctrlEffects = RecordedEffects()
        val ctrlConsumed = ctrlEffects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_X, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
            transformActive = true,
        )
        assertThat(ctrlConsumed).isTrue()
        assertThat(ctrlEffects.clipboardActions).isEmpty()
    }

    // ================================================================================
    // C-13 — Ctrl+A 전체 선택 결선(editor Spec §24.8, 신설)
    // ================================================================================

    /**
     * C-13a — Ctrl+A(`editableFieldFocused=false`)는 `onFinalizeComposing` → `onCommand
     * (SelectPageText)` → `onResetBuffer` 순서로 각 1회 호출되고 소비(true)다 — Undo/Redo 선례와
     * 동형인 선택 생산자 규율(I-EE7).
     */
    @Test
    fun c13a_ctrlA_finalizesComposingDispatchesSelectPageTextAndResetsInOrder() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_A, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
        )
        assertThat(consumed).isTrue()
        assertThat(effects.finalizeComposingCalls).isEqualTo(1)
        assertThat(effects.commands).containsExactly(EditorCommand.SelectPageText)
        assertThat(effects.resetBufferCalls).isEqualTo(1)
        assertThat(effects.callOrder).containsExactly("finalize", "command", "reset").inOrder()
    }

    /**
     * C-13b — `editableFieldFocused = true` 의 Ctrl+A 는 pass-through 계약(editor Spec §18.4)대로 반환 false + 3
     * 콜백 호출 0회다.
     */
    @Test
    fun c13b_editableFieldFocused_ctrlA_zeroSideEffects() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyDown(NativeKeyEvent.KEYCODE_A, metaState = NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = true,
        )
        assertThat(consumed).isFalse()
        assertThat(effects.commands).isEmpty()
        assertThat(effects.finalizeComposingCalls).isEqualTo(0)
        assertThat(effects.resetBufferCalls).isEqualTo(0)
    }

    /**
     * C-13c — Ctrl+Shift+A 는 소비(true)하되 dispatch 0(no-op swallow) — 3 게이트(shift/
     * transform/repeat) 중 shift 게이트.
     */
    @Test
    fun c13c_ctrlShiftA_consumesWithoutDispatch() {
        val effects = RecordedEffects()
        val consumed = effects.invoke(
            keyDown(
                NativeKeyEvent.KEYCODE_A,
                metaState = NativeKeyEvent.META_CTRL_ON or NativeKeyEvent.META_SHIFT_ON,
            ),
            editableFieldFocused = false,
        )
        assertThat(consumed).isTrue()
        assertThat(effects.commands).isEmpty()
        assertThat(effects.finalizeComposingCalls).isEqualTo(0)
        assertThat(effects.resetBufferCalls).isEqualTo(0)
    }
}
