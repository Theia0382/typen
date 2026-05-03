package com.starpiece.docunote.domain.editor

/**
 * IME (Input Method Editor) 처리 abstraction — Editor v0.3 spec §2.3 / §9.
 *
 * **Domain Layer 순수성**:
 * Domain Layer 는 본 인터페이스만 의존합니다. Presentation Layer 가 Android `InputConnection`
 * 기반으로 구현 (예: [com.starpiece.docunote.presentation.input.AndroidInputMethodHandler]).
 * 한글 IME composing buffer 관리 / 직접 입력 / 하드웨어 키보드 입력을 통합한 경계로,
 * `android.*` / `androidx.*` 의존을 본 인터페이스에서 제거합니다.
 *
 * **Editor 와의 협력 모델 — D6 = A**:
 * Editor (ViewModel) 는 본 인터페이스를 통해 IME 상태를 받고, 그에 따라 [EditorCommand] 를
 * 생성하여 [EditorEngine.execute] 에 dispatch 합니다. Editor 는 Android `KeyEvent` /
 * `InputConnection` 에 직접 의존하지 않습니다.
 *
 * **composing 단순화 정책 — UDQ-8 = B (spec §9.1.2)**:
 * composing 갱신마다 직전 buffer 의 char 들을 [EditorCommand.DeleteBackward] 로 폐기한 뒤
 * 새 buffer 를 [EditorCommand.InsertText] 로 삽입합니다. 이는 매 갱신마다 새 [com.starpiece.docunote.domain.document.model.RunId]
 * 가 발급되는 결과를 갖되 (UDQ-8 = B), Editor 모델의 단일성 ([EditorEngine] 만 모델 변경의
 * 단일 진입점) 을 보존합니다.
 *
 * **취소 path — UDQ-7 = B (spec §9.1.3 / §11.4)**:
 * composing 시작 시점의 [DocumentSnapshot] 을 보존했다가 [cancelComposing] 호출 시
 * [EditorCommand.RollbackToSnapshot] 으로 복원합니다. UndoStack / RedoStack 변동 0 으로,
 * 사용자의 의도된 Undo/Redo 히스토리 안에 composing 노이즈가 누적되지 않습니다.
 *
 * **메서드 호출 순서 invariant**:
 * - [beginComposing] 호출 후에만 [updateComposing] / [commitComposing] / [cancelComposing] 가
 *   유효합니다 (호출 시점에 [isComposing] == true).
 * - [commitText] 는 composing 과 무관하게 직접 입력 path (영문 / 숫자 / 특수문자 / 하드웨어
 *   키보드) 의 진입점입니다.
 *
 * @see EditorCommand
 * @see DocumentSnapshot
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §2.3 / §9</a>
 */
interface IInputMethodHandler {

    /**
     * composing 시작 — 한글 IME 가 첫 자모를 입력할 때 호출.
     *
     * 구현체는 본 시점의 [DocumentSnapshot] 을 보존하여 [cancelComposing] 시 rollback 의
     * 기준점으로 사용합니다. 빈 [initialText] 는 허용되며 (빈 buffer 로 시작), 이 경우 모델
     * 변경은 발생하지 않습니다.
     *
     * @param initialText composing 진입 시점의 초기 buffer 문자열.
     */
    fun beginComposing(initialText: String)

    /**
     * composing 갱신 — 사용자가 자모 추가 / 변경 시 호출.
     *
     * 구현체는 직전 buffer 길이만큼 [EditorCommand.DeleteBackward] 를 dispatch 한 뒤
     * 새 [composingText] 를 [EditorCommand.InsertText] 로 dispatch 합니다 (UDQ-8 = B 단순화).
     *
     * **invariant**: 본 메서드는 [beginComposing] 호출 후 ([isComposing] == true) 에만 유효
     * 합니다. 위반 시 구현체는 [IllegalArgumentException] 을 throw 해야 합니다.
     *
     * @param composingText 갱신된 composing buffer 문자열.
     */
    fun updateComposing(composingText: String)

    /**
     * composing 확정 — 최종 텍스트가 모델에 commit.
     *
     * 단순화 정책 (spec §9.1.2): 갱신 단계에서 이미 buffer 내용이 모델에 반영되어 있으므로
     * [finalText] 가 직전 buffer 와 동일하면 모델 변경은 발생하지 않습니다. 다른 경우에만
     * 직전 buffer 폐기 + [finalText] 삽입을 수행합니다.
     *
     * **invariant**: 본 메서드는 [beginComposing] 호출 후 ([isComposing] == true) 에만 유효
     * 합니다. 호출 후 [composingText] 는 빈 문자열로 초기화되고 [isComposing] 은 false 가 됩니다.
     *
     * @param finalText IME 가 확정한 최종 문자열.
     */
    fun commitComposing(finalText: String)

    /**
     * composing 취소 — composing buffer 폐기 + [EditorCommand.RollbackToSnapshot] 트리거.
     *
     * [beginComposing] 시점의 [DocumentSnapshot] 으로 모델 / cursor / selection 을 복원합니다.
     * UndoStack / RedoStack 변동 0 (UDQ-7 = B). 호출 후 [composingText] 는 빈 문자열,
     * [isComposing] 은 false.
     *
     * **invariant**: 본 메서드는 [beginComposing] 호출 후 ([isComposing] == true) 에만 유효
     * 합니다.
     */
    fun cancelComposing()

    /**
     * 직접 입력 — 영문 / 숫자 / 특수문자 / 하드웨어 키보드 키.
     *
     * composing 과 무관한 path. 구현체는 [EditorCommand.InsertText] 1 회 dispatch 만
     * 수행합니다. 빈 [text] 는 no-op.
     *
     * @param text 직접 입력된 문자열.
     */
    fun commitText(text: String)

    /**
     * 현재 composing 중인 buffer 문자열 — composing 비활성 시 빈 문자열.
     */
    val composingText: String

    /**
     * composing 활성 여부 — [beginComposing] 후 [commitComposing] / [cancelComposing] 까지
     * true.
     */
    val isComposing: Boolean
}
