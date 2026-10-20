package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity

/**
 * 조상 Box.onPreviewKeyEvent 결선 본문 — 부수효과가 전부 콜백 인자로 노출되는 production 소유
 * 순수 함수.
 *
 * IME 세션이 비활성이고 [editableFieldFocused] 도 false 인 KeyDown 은 조상 Box 의 선행 블록
 * ([resolveInactiveSessionKeyDisposition], editor Spec §18.8)이 이 함수보다 먼저 판정해
 * 커서 의존 키(Handle/Clipboard/Cut/Copy/Paste/SelectAll)를 이 함수에 도달하기 전에 이미
 * 소비(consume)한다 — 이 함수는 그 필터를 통과한 나머지(위임 5종 + 세션 활성 + 편집형 필드
 * focus)만 받으므로 세션 상태 자체는 인자로 받지 않는다.
 *
 * [editableFieldFocused] 가 true 면(편집형 양보 claim 보유자가 IME 기본 focus 소유자 대신
 * focus 를 쥔 상태 — [isEditableFieldFocused]) **전 키를 pass-through**한다: [onCommand] /
 * [onFinalizeComposing] / [onResetBuffer] / [onPageNavigate] / [onClipboardAction] 어느 콜백도
 * 호출되지 않고(부수효과 0) `false` 를 반환해 focus 를 쥔 편집형 필드 자신의 InputConnection·내장
 * KeyMapping 이 편집을 처리하게 한다. false 면 현행 문서 편집 라우팅을 그대로 수행한다 —
 * composing commit guard (navigation/control 키 입력 시 composing 강제 commit) → Ctrl 조합
 * ([resolveCtrlShortcut] — Ctrl+Z/Y 는 Undo/Redo, Ctrl+X/C/V 는 클립보드 잘라내기/복사/붙여넣기,
 * Ctrl+A 는 전체 선택(editor Spec §24.8), Ctrl+Home/End 는 페이지 전환, 그 외는 no-op
 * swallow) → bare-key 라우팅([resolveBareKeyRoute] —
 * 방향키/Home/End 는 shift 여부로 MoveCursor/ExtendSelection, Backspace/Delete/Enter 는
 * dispatch+consume, `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키는 클립보드 위임, Page Up/Down 은
 * 페이지 전환, 문자 키는 focus 자손 BasicTextField 로 위임). 페이지 전환은 뷰포트 전용 조작이라
 * (참고: editor Spec §9.4) [onPageNavigate] 발화 시 [onFinalizeComposing]/[onResetBuffer] 는 호출하지 않는다(문서
 * 불변 조작 — bare Page Up/Down 은 [navigationOrControlKeys] 무조건 원소가 아니고, Ctrl+Home/End
 * 는 Ctrl 눌림 상태라 bare 전용 집합([bareOnlyComposingGuardKeys]) 조건도 만족하지 않아 composing
 * guard 두 조건 어느 쪽에도 걸리지 않는다). 클립보드 액션(Cut/Copy/Paste)은 [runClipboardAction]
 * 이 직접 finalize/reset 을 수행한다(Copy 는 문서 불변이라 둘 다 건너뛴다).
 *
 * @param keyEvent 조상 Box 가 수신한 원시 [KeyEvent].
 * @param editableFieldFocused 편집형 양보 claim 보유자가 focus 를 쥔 상태인가.
 * @param transformActive element 조작 drag 진행 중 여부 (Ctrl 단축키 게이트 — [resolveCtrlShortcut]).
 * @param onCommand [EditorCommand] dispatch 콜백.
 * @param onFinalizeComposing composing buffer 강제 commit 콜백.
 * @param onResetBuffer composing buffer reset 콜백.
 * @param onPageNavigate 뷰포트 전용 페이지 전환 콜백(Page Up/Down·Ctrl+Home/End) — command 를
 *   생성하지 않는다. 기본값 없는 필수 인자다 — no-op 기본값은 결선 누락을 침묵시킨다.
 * @param onClipboardAction Ctrl+X/C/V 및 `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키로 산출된
 *   [ClipboardAction] 을 host 로 위임하는 콜백. 기본값 없는 필수 인자다.
 * @return 이 결선이 키를 소비했는가 (`true` = consume, `false` = pass-through).
 */
internal fun handleEditorPreviewKey(
    keyEvent: KeyEvent,
    editableFieldFocused: Boolean,
    transformActive: Boolean,
    onCommand: (EditorCommand) -> Unit,
    onFinalizeComposing: () -> Unit,
    onResetBuffer: () -> Unit,
    onPageNavigate: (PageNavRequest) -> Unit,
    onClipboardAction: (ClipboardAction) -> Unit,
): Boolean {
    if (keyEvent.type != KeyEventType.KeyDown) return false

    // Composing commit guard — 편집형 양보 claim 보유자가 focus 를 쥔 상태에서는 건너뛴다
    //   (문서 편집 상태가 아니므로 문서 composing buffer 를 건드릴 이유가 없다 — 부수효과 0
    //   원칙). composing 중 MoveCursor 가 EditorEngine 커서를 이동시키면, 이후 IME 의 composing
    //   갱신이 ImeTextDiff.Replace(커서 앞 대체)를 산출할 때 composing buffer 가 아닌 다른
    //   char 를 대체하여 데이터 손상이 발생할 수 있다. bare Home/End 는 두 번째 조건
    //   ([bareOnlyComposingGuardKeys])으로만 확정한다 — Ctrl+Home/End(뷰포트 페이지 전환)는
    //   조합을 건드리지 않는다(Home/End 는 8 원소 [navigationOrControlKeys] 에 들지 않는다).
    if (!editableFieldFocused &&
        (
            keyEvent.key in navigationOrControlKeys ||
                (!keyEvent.isCtrlPressed && keyEvent.key in bareOnlyComposingGuardKeys)
            )
    ) {
        onFinalizeComposing()
    }

    if (keyEvent.isCtrlPressed) {
        return when (
            resolveCtrlShortcut(
                key = keyEvent.key,
                shiftPressed = keyEvent.isShiftPressed,
                transformActive = transformActive,
                isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0,
                editableFieldFocused = editableFieldFocused,
            )
        ) {
            CtrlShortcutAction.Undo -> {
                onFinalizeComposing()
                onCommand(EditorCommand.Undo)
                onResetBuffer()
                true
            }
            CtrlShortcutAction.Redo -> {
                onFinalizeComposing()
                onCommand(EditorCommand.Redo)
                onResetBuffer()
                true
            }
            CtrlShortcutAction.Cut ->
                runClipboardAction(ClipboardAction.Cut, onFinalizeComposing, onClipboardAction, onResetBuffer)
            CtrlShortcutAction.Copy ->
                runClipboardAction(ClipboardAction.Copy, onFinalizeComposing, onClipboardAction, onResetBuffer)
            CtrlShortcutAction.Paste ->
                runClipboardAction(ClipboardAction.Paste, onFinalizeComposing, onClipboardAction, onResetBuffer)
            // Ctrl+A — 전체 선택(editor Spec §24.8). 선택 생산자(I-EE7)라 Undo/Redo 와 동형인
            //   직전 finalize · 직후 reset 규율을 여기서 직접 수행한다.
            CtrlShortcutAction.SelectAll -> {
                onFinalizeComposing()
                onCommand(EditorCommand.SelectPageText)
                onResetBuffer()
                true
            }
            // Ctrl+Home/End — 뷰포트 전용 페이지 전환(command 비생성). onFinalizeComposing/
            //   onResetBuffer 미호출(문서 불변 조작).
            CtrlShortcutAction.JumpFirstPage -> {
                onPageNavigate(PageNavRequest.FIRST_PAGE)
                true
            }
            CtrlShortcutAction.JumpLastPage -> {
                onPageNavigate(PageNavRequest.LAST_PAGE)
                true
            }
            // Undo/Redo/Cut/Copy/Paste/SelectAll/JumpFirstPage/JumpLastPage 로 귀착하지 않는
            //   문서 편집 상태의 모든 Ctrl 조합 — 소비만(no-op swallow).
            CtrlShortcutAction.Consume -> true
            // 편집형 양보 claim 보유자가 focus 를 쥔 상태 — 부수효과 0 으로 pass-through.
            CtrlShortcutAction.PassThrough -> false
        }
    }

    // bare-key 라우팅 판정 SSoT — 결정(consume) + command 매핑을 [resolveBareKeyRoute] 가 함께
    //   반환하고, 본 when-block 은 재사상 없이 그대로 dispatch / consume 한다.
    return when (
        val route = resolveBareKeyRoute(
            keyEvent.key,
            keyEvent.utf16CodePoint,
            editableFieldFocused,
            shiftPressed = keyEvent.isShiftPressed,
        )
    ) {
        is BareKeyRoute.Handle -> {
            onCommand(route.command)
            onResetBuffer()
            true
        }
        // Page Up/Down — 뷰포트 전용 페이지 전환(command 비생성). onResetBuffer 미호출
        //   (문서 불변 조작).
        is BareKeyRoute.PageNavigate -> {
            onPageNavigate(route.request)
            true
        }
        // Key.Cut/Key.Copy/Key.Paste 전용 키 — Ctrl 조합과 동일한 클립보드 실행 경로(DRY).
        is BareKeyRoute.Clipboard ->
            runClipboardAction(route.action, onFinalizeComposing, onClipboardAction, onResetBuffer)
        // 문자 키(편집형 미focus) 또는 편집형 양보 claim 보유자 focus 중 전 키 — 조상 Box 미소비.
        //   focus 를 쥔 자손의 InputConnection/내장 KeyMapping 으로 위임된다.
        BareKeyRoute.PassThrough -> false
    }
}

/**
 * 클립보드 액션([ClipboardAction.Cut]/[ClipboardAction.Copy]/[ClipboardAction.Paste]) 공용
 * 실행부 — Ctrl+X/C/V 분기와 [BareKeyRoute.Clipboard] 분기가 함께 호출한다(DRY).
 *
 * [action] 이 [ClipboardAction.Copy] 가 아니면 dispatch 직전 [onFinalizeComposing], 직후
 * [onResetBuffer] 를 호출한다 — Undo/Redo 선례와 동형인 선택 생산자·문서 변이 규율이다. Copy 는
 * 문서를 바꾸지 않으므로 finalize/reset 어느 쪽도 호출하지 않는다 — finalize 를 걸면 복사의
 * 부수효과로 조합이 commit 되는 문서 변경이 생긴다. 항상 소비(true)한다.
 */
private fun runClipboardAction(
    action: ClipboardAction,
    onFinalizeComposing: () -> Unit,
    onClipboardAction: (ClipboardAction) -> Unit,
    onResetBuffer: () -> Unit,
): Boolean {
    if (action != ClipboardAction.Copy) onFinalizeComposing()
    onClipboardAction(action)
    if (action != ClipboardAction.Copy) onResetBuffer()
    return true
}

// ====================================================================================
// helper — bare-key 라우팅 판정 (조상 Box.onPreviewKeyEvent SSoT)
// ====================================================================================

/**
 * 뷰포트 전용 페이지 전환 요청 — [EditorCommand] 를 생성하지 않는다(ADR-0012
 * 비관여). [BareKeyRoute.PageNavigate] / [CtrlShortcutAction.JumpFirstPage] /
 * [CtrlShortcutAction.JumpLastPage] 가 산출해 EditorScreen 의 `navigatePage` 결선(사이드바
 * 페이지 이동과 동일 채널 재사용)으로 소비된다. 사이드바 점프와 배치 정책·clamp 를 완전 공용한다.
 */
internal enum class PageNavRequest { PREVIOUS_PAGE, NEXT_PAGE, FIRST_PAGE, LAST_PAGE }

/**
 * 클립보드 조작 어휘(editor Spec §24.4) — Ctrl+X/C/V 와 `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키가 공통으로
 * 산출한다. [BareKeyRoute.Clipboard] / [CtrlShortcutAction.Cut] / [CtrlShortcutAction.Copy] /
 * [CtrlShortcutAction.Paste] 가 이 값으로 귀착하고, `EditorScreen` 은 `onClipboardAction` 콜백에서
 * host 콜백(`onCutAction`/`onCopyAction`/`onPasteAction`)으로 위임한다.
 */
internal enum class ClipboardAction { Cut, Copy, Paste }

/**
 * bare-key(Ctrl 미눌림) 라우팅 판정 결과.
 *
 * [resolveBareKeyRoute] 가 산출하며, 조상 Box.onPreviewKeyEvent when-block 은 이 결과를
 * **재사상 없이** 그대로 사용하여 dispatch / consume 한다 — 라우팅 결정(consume)과 command 매핑을
 * 단일 소유(SSoT)한다.
 */
internal sealed interface BareKeyRoute {
    /**
     * bare 방향키 / Home / End / Backspace / Delete / Enter — [command] 를 dispatch 하고 조상
     * Box 에서 소비(consume=true)한다. focus 자손 BasicTextField 의 InputConnection 도달 0.
     * 방향키/Home/End 는 shift 눌림 여부에 따라 [EditorCommand.MoveCursor] 또는
     * [EditorCommand.ExtendSelection] 으로 갈린다(참고: editor Spec §9.4·§23.5 — [resolveBareKeyRoute] 참조).
     */
    data class Handle(val command: EditorCommand) : BareKeyRoute

    /**
     * bare Page Up/Down — 뷰포트 전용 페이지 전환 [request] 를 소비(consume=true)한다.
     * command 를 생성하지 않으며(ADR-0012 비관여), focus 자손 BasicTextField 의 InputConnection
     * 도달 0.
     */
    data class PageNavigate(val request: PageNavRequest) : BareKeyRoute

    /**
     * `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키(Android `KEYCODE_CUT`/`KEYCODE_COPY`/
     * `KEYCODE_PASTE`) — 문자 입력이 아니므로 [PassThrough] 의 IME 위임 원칙과 충돌하지 않는다.
     * [action] 을 [runClipboardAction] 이 host 콜백으로 위임한다.
     */
    data class Clipboard(val action: ClipboardAction) : BareKeyRoute

    /**
     * **소비하지 않는다**(consume=false) — 위임처는 현재 focus 를 쥔 편집 주체다. 문서 편집
     * 상태(편집형 미focus)의 문자 키는 focus 자손 invisible BasicTextField 의 InputConnection
     * 으로 위임되어 한글 IME 조합/commit 및 라틴/숫자/기호 입력이 onValueChange path 로
     * 흡수된다(문자 InsertText 의 단일 경로, SSoT). 편집형 양보 claim 보유자가 focus 를 쥔
     * 상태([isEditableFieldFocused])의 **전 키**도 같은 변이로 그 필드에 위임된다.
     */
    data object PassThrough : BareKeyRoute
}

/**
 * bare-key(Ctrl 미눌림) 라우팅 판정.
 *
 * [editableFieldFocused] 가 true 면(편집형 양보 claim 보유자가 focus 를 쥔 상태) **전 키**를
 * [BareKeyRoute.PassThrough] 한다. false 면(문서 편집 상태) 방향키/Home/End 는 [shiftPressed] 에
 * 따라 [EditorCommand.MoveCursor](false) 또는 [EditorCommand.ExtendSelection](true, 참고: editor Spec §9.4·§23.5 — 같은
 * [CursorTarget.Direction])으로 [BareKeyRoute.Handle], Backspace/Delete/Enter 는 shift 무관
 * [BareKeyRoute.Handle], Page Up/Down 은 [BareKeyRoute.PageNavigate](참고: editor Spec §9.4 — 뷰포트 전용
 * 페이지 전환, command 비생성), `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키는
 * [BareKeyRoute.Clipboard](editor Spec §24.4 · 참고: §9.4), 그 외 모든 키(문자 포함)는 [BareKeyRoute.PassThrough] 다 — 문자
 * 키는 codePoint 값과 무관하게 항상 위임한다(ASCII 라틴/숫자/기호도 IME onValueChange
 * (`commitText`) path 로, 한글은 composing path 로 흡수된다). 이로써 하드웨어 키보드 한글 조합이
 * 조상 Box 에서 raw ASCII 로 가로채이는 회귀가 원천 제거된다.
 *
 * bare `Home`/`End` 는 시각 라인 시작/끝 커서 명령이다 — [MoveDirection.LineStart]/
 * [MoveDirection.LineEnd] 를 [MoveGranularity.Line] 으로 [BareKeyRoute.Handle] 한다. 페이지
 * 전환 방향의 Home/End 는 [resolveCtrlShortcut] 의 **Ctrl**+Home/End 조합에서만 성립한다(별개
 * 배선 — 이 함수는 Ctrl 미눌림 상태에서만 호출된다).
 *
 * bare PageUp/PageDown 에는 `isRepeat` 게이트를 두지 않는다(Ctrl+Home/End 와의 비대칭 —
 * 의도적) — First/Last 는 멱등이라 hold 반복이 무의미하지만, Prev/Next 는 연속 전진이 사용자
 * 의도 그 자체다. 연타·hold 시 통지 왕복 지연 문제는 소비 측(EditorScreen `navigatePage`)의
 * pending-aware 기준 인덱스가 닫는다.
 *
 * `Key.Cut`/`Key.Copy`/`Key.Paste` 는 Android `KEYCODE_CUT`/`KEYCODE_COPY`/`KEYCODE_PASTE`
 * 전용 키로 문자 입력이 아니므로 bare 경로에서 [BareKeyRoute.Clipboard] 로 라우팅해도 IME
 * 위임(문자 키 원칙)과 충돌하지 않는다 — [runClipboardAction] 이 결선을 Ctrl+X/C/V 와 공유한다.
 *
 * @param key 입력된 키 (Ctrl 미눌림 상태에서만 호출됨 — Ctrl 조합은 상위 Ctrl-guard 가 전담).
 * @param utf16CodePoint [androidx.compose.ui.input.key.KeyEvent.utf16CodePoint] 의 Int 값.
 *   라우팅 결정은 `key` 만으로 이루어지며 codePoint 값에 무관하다(문자 키는 codePoint 와 무관하게
 *   항상 위임하므로 GREEN 판정에서 codePoint 는 결과에 영향을 주지 않는다). 시그니처에 유지하는
 *   것은 판정 SSoT 함수의 입력 계약을 명시하고, 회귀 게이트 단위 테스트가 pre-fix RED 재구성
 *   (codePoint 로 분기하던 버그 형상)을 codePoint 주입으로 falsifiable 하게 재현할 수 있도록 하기
 *   위함이다.
 * @param editableFieldFocused 편집형 양보 claim 보유자가 focus 를 쥔 상태인가 — 참이면 전 키
 *   pass-through 한다.
 * @param shiftPressed Shift modifier 동시 눌림 여부 — 방향키/Home/End 를 [EditorCommand.MoveCursor]
 *   대신 [EditorCommand.ExtendSelection] 으로 갈리게 하는 게이트(참고: editor Spec §9.4·§23.5).
 * @return 라우팅 결정 + command 매핑을 담은 [BareKeyRoute].
 */
@Suppress("UNUSED_PARAMETER")
internal fun resolveBareKeyRoute(
    key: Key,
    utf16CodePoint: Int,
    editableFieldFocused: Boolean,
    shiftPressed: Boolean,
): BareKeyRoute {
    if (editableFieldFocused) return BareKeyRoute.PassThrough
    return when (key) {
        Key.DirectionLeft -> directionRoute(MoveDirection.Left, MoveGranularity.Character, shiftPressed)
        Key.DirectionRight -> directionRoute(MoveDirection.Right, MoveGranularity.Character, shiftPressed)
        Key.DirectionUp -> directionRoute(MoveDirection.Up, MoveGranularity.Line, shiftPressed)
        Key.DirectionDown -> directionRoute(MoveDirection.Down, MoveGranularity.Line, shiftPressed)
        Key.Backspace -> BareKeyRoute.Handle(EditorCommand.DeleteBackward)
        Key.Delete -> BareKeyRoute.Handle(EditorCommand.DeleteForward)
        Key.Enter, Key.NumPadEnter -> BareKeyRoute.Handle(EditorCommand.InsertParagraphBreak)
        Key.PageUp -> BareKeyRoute.PageNavigate(PageNavRequest.PREVIOUS_PAGE)
        Key.PageDown -> BareKeyRoute.PageNavigate(PageNavRequest.NEXT_PAGE)
        Key.MoveHome -> directionRoute(MoveDirection.LineStart, MoveGranularity.Line, shiftPressed)
        Key.MoveEnd -> directionRoute(MoveDirection.LineEnd, MoveGranularity.Line, shiftPressed)
        Key.Cut -> BareKeyRoute.Clipboard(ClipboardAction.Cut)
        Key.Copy -> BareKeyRoute.Clipboard(ClipboardAction.Copy)
        Key.Paste -> BareKeyRoute.Clipboard(ClipboardAction.Paste)
        else -> BareKeyRoute.PassThrough
    }
}

/**
 * bare 방향키/Home/End 공용 라우팅 — [shiftPressed] 가 false 면 [EditorCommand.MoveCursor],
 * true 면 같은 [CursorTarget.Direction] 으로 [EditorCommand.ExtendSelection] 을 [BareKeyRoute.Handle]
 * 한다(참고: editor Spec §9.4·§23.5). anchor 보존·focus 이동은 [EditorCommand.ExtendSelection] 실행부(도메인)의 책임이다.
 */
private fun directionRoute(
    direction: MoveDirection,
    granularity: MoveGranularity,
    shiftPressed: Boolean,
): BareKeyRoute.Handle {
    val target = CursorTarget.Direction(direction, granularity)
    return BareKeyRoute.Handle(
        if (shiftPressed) EditorCommand.ExtendSelection(target) else EditorCommand.MoveCursor(target)
    )
}

/**
 * composing commit guard 대상 키 집합.
 *
 * composing 활성 상태에서 이 키들이 입력되면 composing 을 강제 commit 한 후
 * 원래 키 처리를 수행한다. composing 중 커서 이동 / 삭제 / 문단 분리가 발생하면
 * composing buffer 와 EditorEngine 커서 위치가 불일치하여 데이터 손상이 발생할 수 있다.
 */
private val navigationOrControlKeys = setOf(
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.DirectionUp,
    Key.DirectionDown,
    Key.Backspace,
    Key.Delete,
    Key.Enter,
    Key.NumPadEnter,
)

/**
 * bare 상태(`isCtrlPressed` 가 거짓)에서만 composing 을 확정하는 키 집합.
 *
 * [navigationOrControlKeys] 와 달리 Ctrl 눌림 여부를 함께 판정해야 한다 — Ctrl+Home/End 는
 * 뷰포트 전용 페이지 전환([CtrlShortcutAction.JumpFirstPage]/[CtrlShortcutAction.JumpLastPage])
 * 이라 문서 composing buffer 를 건드릴 이유가 없고, 그 조합을 이 집합에 넣으면 페이지 점프가
 * 조합을 확정시키는 회귀가 된다. bare Home/End 는 [MoveDirection.LineStart]/[MoveDirection.LineEnd]
 * 커서 이동이라 [navigationOrControlKeys] 의 다른 원소들과 동일하게 composing 을 확정해야 한다.
 */
private val bareOnlyComposingGuardKeys = setOf(
    Key.MoveHome,
    Key.MoveEnd,
)

/**
 * Ctrl 조합 단축키의 판정 결과.
 *
 * [resolveCtrlShortcut] 가 키 + Shift/transform/repeat 상태로부터 산출한다.
 */
internal enum class CtrlShortcutAction {
    /** Ctrl+Z — Undo dispatch 후 소비. */
    Undo,

    /** Ctrl+Y — Redo dispatch 후 소비. */
    Redo,

    /** Ctrl+Home — 뷰포트 전용 첫 페이지 전환(command 비생성) 후 소비. */
    JumpFirstPage,

    /** Ctrl+End — 뷰포트 전용 마지막 페이지 전환(command 비생성) 후 소비. */
    JumpLastPage,

    /** Ctrl+X — 클립보드 잘라내기(editor Spec §24.4) [ClipboardAction.Cut] 위임 후 소비. */
    Cut,

    /** Ctrl+C — 클립보드 복사(editor Spec §24.4) [ClipboardAction.Copy] 위임 후 소비. */
    Copy,

    /** Ctrl+V — 클립보드 붙여넣기(editor Spec §24.4) [ClipboardAction.Paste] 위임 후 소비. */
    Paste,

    /** Ctrl+A — 전체 선택(editor Spec §24.8) [EditorCommand.SelectPageText] dispatch 후 소비. */
    SelectAll,

    /**
     * 문서 편집 상태에서 Undo/Redo/JumpFirstPage/JumpLastPage/Cut/Copy/Paste/SelectAll 로
     * 귀착하지 않는 **모든** Ctrl 조합 — 소비만 하고 dispatch 0(no-op swallow).
     *
     * transform 활성 / Ctrl+Shift+Z / held repeat 뿐 아니라, 그 외 비단축키 Ctrl 조합
     * (Ctrl+편집 Backspace/Delete/방향키 등)의 no-op swallow 를 포함한다. 소비(true)로 focus
     * 자손 BasicTextField 의 InputConnection 도달을 차단하여 진짜 no-op 을 보장한다.
     */
    Consume,

    /**
     * 편집형 양보 claim 보유자가 focus 를 쥔 상태의 **모든** Ctrl 조합 — 소비하지 않는다
     * (consume=false). 부수효과 0 으로 그 필드에 pass-through 된다 — mm 필드 focus 중 Ctrl+Z/Y
     * 도 문서 Undo/Redo 로 귀착하지 않고 필드로 통과한다.
     */
    PassThrough
}

/**
 * Ctrl 조합 단축키 판정 — Ctrl+Z = Undo / Ctrl+Y = Redo(단일 Redo 바인딩) / Ctrl+X = 잘라내기 /
 * Ctrl+C = 복사 / Ctrl+V = 붙여넣기(editor Spec §24.4) / Ctrl+A = 전체 선택
 * (editor Spec §24.8) / Ctrl+Home = 첫 페이지 전환 / Ctrl+End = 마지막 페이지 전환
 * (참고: editor Spec §9.4 — 뷰포트 전용, command 비생성).
 *
 * [editableFieldFocused] 가 true 면(편집형 양보 claim 보유자가 focus 를 쥔 상태) **모든** Ctrl
 * 조합을 [CtrlShortcutAction.PassThrough] 한다(다른 게이트보다 우선). false(문서 편집 상태)
 * 인 한 이 함수는 결코 pass-through 를 반환하지 않으며, 다음 세 게이트는 Undo/Redo/
 * JumpFirstPage/JumpLastPage/Cut/Copy/Paste/SelectAll 대신 [CtrlShortcutAction.Consume] 을
 * 반환하여 단축키를 소비만 하고 dispatch 하지 않는다. 소비(true) 는 focus 를 쥔 invisible
 * BasicTextField 의 내장 undo/redo/cut/copy/paste/select-all KeyMapping 이 유령 버퍼로 새는
 * 것을 함께 차단한다.
 *
 * - **transform 활성**: element transform(MOVING/RESIZING/ROTATING) drag 중 document 를 교체하면
 *   release 시 stale ephemeral 이 잘못 커밋될 수 있으므로 소비만 한다.
 * - **Ctrl+Shift+Z/X/C/V/A/Home/End (shiftPressed)**: Redo 단축키는 Ctrl+Y 단일 바인딩이므로
 *   Ctrl+Shift+Z 는 Undo/Redo 어느 쪽으로도 귀착시키지 않고 무동작 소비한다. Ctrl+Shift+X/C/V/A
 *   는 비표준 조합이라 동형으로 무동작 소비한다. bare Shift+Home/End 는 [resolveBareKeyRoute] 가
 *   [EditorCommand.ExtendSelection] 으로 결선했으나(참고: editor Spec §9.4·§23.5), Ctrl+Shift+Home/End 는 페이지 전환
 *   관례 밖이라 동형으로 무동작 소비한다.
 * - **held repeat (isRepeat)**: key-repeat 로 반복 도달하는 KeyDown 은 hold 당 단일
 *   undo/redo/잘라내기/복사/붙여넣기/전체 선택/페이지 전환을 위해 첫 누름(repeatCount==0)
 *   이후를 소비만 한다 — First/Last 는 멱등이라 hold 반복이 무의미하다.
 *
 * Z/Y/X/C/V/A/Home/End 가 아닌 **모든** Ctrl 조합(Ctrl+편집 Backspace/Delete/방향키 등)은 문서
 * 편집 상태에서 [CtrlShortcutAction.Consume] 로 no-op swallow 한다 — `editableFieldFocused =
 * false` 인 한 이 함수는 결코 미처리(pass-through)를 반환하지 않으므로, 소비하는 조상 Box 아래
 * focus 자손 BasicTextField 로 Ctrl 조합이 새어 하위 편집을 유발하지 않는다. Ctrl 누수 방지
 * 계약은 문서 편집 상태로 한정된다.
 *
 * @param key 입력된 키 (Ctrl 이 눌린 상태에서만 호출됨).
 * @param shiftPressed Shift modifier 동시 눌림 여부 (Ctrl+Shift+Z/X/C/V/A/Home/End 무동작 게이트 입력).
 * @param transformActive element 조작 drag 진행 중 여부.
 * @param isRepeat key-repeat 로 반복 발화된 KeyDown 여부 (repeatCount>0).
 * @param editableFieldFocused 편집형 양보 claim 보유자가 focus 를 쥔 상태인가 — 참이면 전 Ctrl
 *   조합 pass-through(다른 게이트보다 우선).
 */
internal fun resolveCtrlShortcut(
    key: Key,
    shiftPressed: Boolean,
    transformActive: Boolean,
    isRepeat: Boolean,
    editableFieldFocused: Boolean,
): CtrlShortcutAction {
    if (editableFieldFocused) return CtrlShortcutAction.PassThrough
    return when (key) {
        Key.Z -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Undo
        }
        Key.Y -> when {
            // Shift 는 Key.Y 판정에 게이트하지 않는다 — Redo 는 Ctrl+Y 단일 바인딩(Ctrl+Shift+Y 별도 매핑 없음).
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Redo
        }
        // Ctrl+X/C/V — 클립보드 잘라내기/복사/붙여넣기(editor Spec §24.4). Z/Y 와 동일 보수 정책: Shift/
        //   transform/repeat 게이트는 Consume(무동작 소비).
        Key.X -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Cut
        }
        Key.C -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Copy
        }
        Key.V -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Paste
        }
        // Ctrl+A — 전체 선택(editor Spec §24.8). Z/Y 와 동일 보수 정책:
        //   Shift/transform/repeat 게이트는 Consume(무동작 소비).
        Key.A -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.SelectAll
        }
        // Ctrl+Home/End — 뷰포트 전용 첫/마지막 페이지 전환. Z/Y 와 동일 보수 정책:
        //   Shift/transform/repeat 게이트는 Consume(무동작 소비), First/Last 는 hold 반복이
        //   무의미하므로 isRepeat 도 Consume 한다.
        Key.MoveHome -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.JumpFirstPage
        }
        Key.MoveEnd -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.JumpLastPage
        }
        // Z/Y/X/C/V/A/Home/End 를 제외한 모든 Ctrl 조합(Ctrl+편집 Backspace/Delete/방향키 등)은
        // no-op swallow — 조상 Box 가 소비하여 focus 자손 BasicTextField 에 도달 0 → 진짜 no-op.
        else -> CtrlShortcutAction.Consume
    }
}

// ====================================================================================
// helper — 비활성 IME 세션 키 처분 판정 (조상 Box.onPreviewKeyEvent 선행 블록 SSoT)
// ====================================================================================

/** 비활성 세션에서 도달한 KeyDown 의 처분 — 키 표를 갖지 않고 라우팅 결과만 분류한다(editor Spec §18.8). */
internal enum class InactiveSessionKeyDisposition { Delegate, Swallow, Untouched }

/**
 * [ctrl] 은 Ctrl 눌림일 때 [resolveCtrlShortcut] 결과, [bare] 는 그 밖일 때 [resolveBareKeyRoute] 결과 —
 * 호출부가 정확히 하나만 non-null 로 넘긴다. 둘 다 null 이면 [InactiveSessionKeyDisposition.Untouched].
 */
internal fun resolveInactiveSessionKeyDisposition(
    ctrl: CtrlShortcutAction?,
    bare: BareKeyRoute?,
): InactiveSessionKeyDisposition = when {
    ctrl != null -> when (ctrl) {
        CtrlShortcutAction.Undo, CtrlShortcutAction.Redo,
        CtrlShortcutAction.JumpFirstPage, CtrlShortcutAction.JumpLastPage -> InactiveSessionKeyDisposition.Delegate
        CtrlShortcutAction.Cut, CtrlShortcutAction.Copy, CtrlShortcutAction.Paste,
        CtrlShortcutAction.SelectAll -> InactiveSessionKeyDisposition.Swallow
        CtrlShortcutAction.Consume, CtrlShortcutAction.PassThrough -> InactiveSessionKeyDisposition.Untouched
    }
    bare != null -> when (bare) {
        is BareKeyRoute.PageNavigate -> InactiveSessionKeyDisposition.Delegate
        is BareKeyRoute.Handle, is BareKeyRoute.Clipboard -> InactiveSessionKeyDisposition.Swallow
        BareKeyRoute.PassThrough -> InactiveSessionKeyDisposition.Untouched
    }
    else -> InactiveSessionKeyDisposition.Untouched
}

// ====================================================================================
// helper — element 선택 · element 클립 키 처분 (조상 Box.onPreviewKeyEvent 맨 앞)
// ====================================================================================

/** element 경로로 가는 키 동작(editor Spec §38). */
internal enum class ElementKeyAction { Cut, Copy, Paste, Delete }

/**
 * KeyDown 이 element 경로로 가는지 — 텍스트 경로 · 비활성 세션 처분보다 먼저 판정한다(세션이 꺼져 있어도 element 선택의 키가
 * 삼켜지지 않게).
 *
 * - 잘라내기 · 복사(Ctrl+X/C, `Key.Cut`/`Key.Copy`) · Delete · Backspace: element 선택(묶음 또는 단일)이 있을 때.
 * - 붙여넣기(Ctrl+V, `Key.Paste`): element 클립이 시스템 클립보드의 최신일 때 — 선택 유무와 무관하고 세션이 켜져 있어도 텍스트
 *   붙여넣기보다 먼저다. [latestClip] 은 붙여넣기 키일 때만 부른다(시스템 클립보드 조회).
 * - element 조작 중([transformActive])에는 element 경로로 보내지 않는다(Ctrl 단축키의 소비만 처분과 같다).
 *
 * Ctrl 조합은 [ctrl]([resolveCtrlShortcut] 결과), 그 밖은 [bare]([resolveBareKeyRoute] 결과)로 받는다 — 호출부가 정확히 하나를
 * non-null 로 넘긴다. Delete · Backspace 는 bare 라우팅이 문서 명령으로 사상하는 키 그대로([key])를 본다.
 *
 * @return element 경로 동작, 아니면 null(기존 처분으로 간다).
 */
internal fun resolveElementKeyAction(
    ctrl: CtrlShortcutAction?,
    bare: BareKeyRoute?,
    key: Key,
    transformActive: Boolean,
    elementSelected: Boolean,
    latestClip: () -> Boolean,
): ElementKeyAction? {
    if (transformActive) return null
    val clipboardAction = when {
        ctrl == CtrlShortcutAction.Cut -> ClipboardAction.Cut
        ctrl == CtrlShortcutAction.Copy -> ClipboardAction.Copy
        ctrl == CtrlShortcutAction.Paste -> ClipboardAction.Paste
        bare is BareKeyRoute.Clipboard -> bare.action
        else -> null
    }
    return when {
        clipboardAction == ClipboardAction.Cut -> if (elementSelected) ElementKeyAction.Cut else null
        clipboardAction == ClipboardAction.Copy -> if (elementSelected) ElementKeyAction.Copy else null
        clipboardAction == ClipboardAction.Paste -> if (latestClip()) ElementKeyAction.Paste else null
        bare is BareKeyRoute.Handle && (key == Key.Delete || key == Key.Backspace) ->
            if (elementSelected) ElementKeyAction.Delete else null
        else -> null
    }
}
