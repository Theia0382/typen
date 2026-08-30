package com.starpiece.docunote.domain.editor

/**
 * [EditorEngine] 의 동작 정책 — Undo buffering window / cross-PermanentPage selection 허용
 * 여부 등 Editor 의 사용자 입력 처리 정책을 단일 데이터 클래스로 모음.
 *
 * Editor v0.3 spec §13.4 정합. EditorEngineImpl 의 생성자 인자로 주입되어 동작을 결정합니다.
 *
 * # buffering window 의미
 *
 * 사용자가 짧은 시간 안에 연속 입력하는 [EditorCommand.InsertText] / [EditorCommand.DeleteBackward]
 * 등을 단일 Undo entry 로 묶어, Undo / Redo 시 한 번의 사용자 액션 단위로 rollback 되도록 합니다.
 * window 안 연속 입력은 같은 Undo snapshot 으로 합쳐지고, window 가 만료되면 새 snapshot 이
 * UndoStack 에 push 됩니다.
 *
 * # cross-PermanentPage selection 정책
 *
 * Editor v0.3 spec §6.3 의 cross-PermanentPage selection 차단 정책입니다.
 *   - false (default): 사용자가 다른 PermanentPage 의 영역으로 selection 을 확장하려 하면
 *     Editor 가 selection 을 owner PermanentPage 안으로 clamp 하고
 *     [ExecutionOutcome.SelectionClamped] 로 ViewModel 에 보고합니다.
 *   - true: cross-PermanentPage selection 을 허용 (현 단계 미지원, 후속 정책 변경 대비 옵션).
 *
 * # 본 데이터 클래스의 immutability
 *
 * `data class` 의 [copy] 패턴으로 일부 필드만 변경한 새 인스턴스를 생성할 수 있습니다.
 * EditorEngineImpl 은 본 인스턴스를 read-only 로만 사용합니다.
 *
 * @property insertBufferWindowMs Insert 입력 buffering window — 연속 [EditorCommand.InsertText]
 *                                명령을 단일 Undo entry 로 묶는 시간 (ms). default 800ms.
 * @property deleteBufferWindowMs Delete / Backspace buffering window — 연속 삭제 명령을 단일 Undo
 *                                entry 로 묶는 시간 (ms). default 400ms.
 * @property crossPermanentSelectionAllowed cross-PermanentPage selection 허용 여부 — false 면
 *                                §6.3 의 차단 정책 적용. default false.
 *
 * @see EditorEngine
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §13.4</a>
 */
data class CursorPolicy(
    val insertBufferWindowMs: Long,
    val deleteBufferWindowMs: Long,
    val crossPermanentSelectionAllowed: Boolean
) {
    companion object {
        /**
         * 기본 [CursorPolicy] 인스턴스 — Editor v0.3 spec §13.4 의 default 값.
         *
         *   - [insertBufferWindowMs] = 800L (ms) — Insert 입력 buffering window.
         *   - [deleteBufferWindowMs] = 400L (ms) — Delete / Backspace buffering window.
         *   - [crossPermanentSelectionAllowed] = false — §6.3 cross-PermanentPage selection 차단.
         *
         * @return 기본 정책 [CursorPolicy] 인스턴스.
         */
        fun default(): CursorPolicy = CursorPolicy(
            insertBufferWindowMs = 800L,
            deleteBufferWindowMs = 400L,
            crossPermanentSelectionAllowed = false
        )
    }
}
