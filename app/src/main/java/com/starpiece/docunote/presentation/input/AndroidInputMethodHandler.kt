package com.starpiece.docunote.presentation.input

import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.IInputMethodHandler

/**
 * Android `InputConnection` 기반 [IInputMethodHandler] 구현 — Editor v0.3 spec §9.
 *
 * **D6 = A 정합 — Presentation Layer 위치**:
 * Domain Layer 의 [IInputMethodHandler] 인터페이스를 구현. Android `InputConnection` /
 * `KeyEvent` 의 callback 을 받는 Presentation 어댑터에서 본 클래스의 메서드를 호출합니다.
 * 본 클래스 자체는 `commitDispatcher` / `snapshotProvider` closure 만 보유하므로
 * `android.*` 의존이 직접 필요하지 않으며, JVM 단위 테스트가 가능합니다.
 *
 * **composing 단순화 정책 — UDQ-8 = B (spec §9.1.2)**:
 * composing 갱신마다 직전 buffer 의 char 들을 [EditorCommand.DeleteBackward] 로 폐기한 뒤
 * 새 buffer 를 [EditorCommand.InsertText] 로 dispatch 합니다. 매 갱신마다 새 RunId 가
 * 발급되는 결과를 가지나, 이는 EditorEngine 내부의 자연스러운 결과로 본 구현체가 RunId 를
 * 직접 발급하지는 않습니다.
 *
 * **취소 path — UDQ-7 = B (spec §9.1.3 / §11.4)**:
 * [beginComposing] 시점의 [DocumentSnapshot] 을 [snapshotProvider] 로 산출하여 보존했다가
 * [cancelComposing] 호출 시 [EditorCommand.RollbackToSnapshot] 으로 dispatch 합니다.
 * UndoStack / RedoStack 변동 0.
 *
 * **closure 설계 의도**:
 * - [commitDispatcher]: ViewModel 의 dispatch 메서드 (Presentation 진입점) 의 closure 참조.
 *   `(EditorCommand) -> Unit` 시그니처로 본 핸들러가 ViewModel 의 구체 타입에 의존하지 않게
 *   합니다.
 * - [snapshotProvider]: composing 시작 시점의 (Document, Cursor, Selection) snapshot 을 산출
 *   하는 closure. ViewModel 이 현재 state 를 [DocumentSnapshot] 으로 capture 하는 책임을
 *   보유하므로, 본 핸들러가 Document / Cursor / Selection state 에 직접 접근하지 않습니다.
 *
 * **상태 invariant**:
 * - [beginComposing] 호출 전: [bufferText] = "", [composingActive] = false, [composingStartSnapshot] = null.
 * - [beginComposing] 호출 후 [commitComposing] / [cancelComposing] 호출 전: [composingActive] = true.
 * - [commitComposing] / [cancelComposing] 호출 후: [bufferText] = "", [composingActive] = false,
 *   [composingStartSnapshot] = null.
 *
 * @property commitDispatcher [EditorCommand] 1 개를 ViewModel 의 dispatch 메서드로 전달하는 closure.
 * @property snapshotProvider 호출 시점의 [DocumentSnapshot] 을 산출하는 closure (composing 시작 시 보존용).
 *
 * @see IInputMethodHandler
 * @see DocumentSnapshot
 * @see EditorCommand.RollbackToSnapshot
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §9</a>
 */
class AndroidInputMethodHandler(
    private val commitDispatcher: (EditorCommand) -> Unit,
    private val snapshotProvider: () -> DocumentSnapshot
) : IInputMethodHandler {

    private var bufferText: String = ""
    private var composingActive: Boolean = false
    private var composingStartSnapshot: DocumentSnapshot? = null

    override val composingText: String get() = bufferText
    override val isComposing: Boolean get() = composingActive

    override fun beginComposing(initialText: String) {
        // composing 시작 시점의 snapshot 을 보존 — cancel path 의 rollback 기준점.
        composingStartSnapshot = snapshotProvider()
        bufferText = initialText
        composingActive = true

        // 단순화: 빈 initialText 는 모델 변경 없이 buffer 만 활성화. 빈 InsertText 는
        // EditorEngine 의 ExecutionOutcome.NoOp 로 처리되지만, 불필요한 dispatch 를 사전에 차단.
        if (initialText.isNotEmpty()) {
            commitDispatcher(EditorCommand.InsertText(initialText))
        }
    }

    override fun updateComposing(composingText: String) {
        require(composingActive) {
            "AndroidInputMethodHandler.updateComposing called without preceding beginComposing"
        }

        // 단순화 (UDQ-8 = B): 직전 buffer 길이만큼 DeleteBackward 후 새 buffer InsertText.
        // 매 갱신마다 새 RunId 가 EditorEngine 내부에서 발급됨.
        repeat(bufferText.length) { commitDispatcher(EditorCommand.DeleteBackward) }
        bufferText = composingText
        if (composingText.isNotEmpty()) {
            commitDispatcher(EditorCommand.InsertText(composingText))
        }
    }

    override fun commitComposing(finalText: String) {
        require(composingActive) {
            "AndroidInputMethodHandler.commitComposing called without preceding beginComposing"
        }

        // 단순화: 갱신 단계에서 이미 finalText 가 모델에 반영되어 있으면 추가 변경 0.
        // finalText 가 직전 buffer 와 다른 드문 케이스 (IME 의 commit 단계 변환 등) 만 보정.
        if (finalText != bufferText) {
            repeat(bufferText.length) { commitDispatcher(EditorCommand.DeleteBackward) }
            if (finalText.isNotEmpty()) {
                commitDispatcher(EditorCommand.InsertText(finalText))
            }
        }

        bufferText = ""
        composingActive = false
        composingStartSnapshot = null
    }

    override fun cancelComposing() {
        require(composingActive) {
            "AndroidInputMethodHandler.cancelComposing called without preceding beginComposing"
        }

        // composing 시작 시점 snapshot 으로 rollback — UDQ-7 = B (UndoStack 외부 동작).
        // snapshot 이 null 인 경우는 invariant 위반 (beginComposing 가 항상 snapshot 을 보존)
        // 이지만 안전하게 no-op 처리.
        composingStartSnapshot?.let { snapshot ->
            commitDispatcher(EditorCommand.RollbackToSnapshot(snapshot))
        }

        bufferText = ""
        composingActive = false
        composingStartSnapshot = null
    }

    override fun commitText(text: String) {
        // 직접 입력 path — composing 과 무관. 빈 문자열은 dispatch 차단.
        if (text.isEmpty()) return
        commitDispatcher(EditorCommand.InsertText(text))
    }
}
