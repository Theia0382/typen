package com.starpiece.docunote.domain.editor

/**
 * [EditorEngine] 의 동작 정책 — Undo buffering window 등 Editor 의 사용자 입력 처리 정책을
 * 단일 데이터 클래스로 모음.
 *
 * 참고: Editor spec §13.4. 편집 엔진 조립부(DI)가 [insertBufferWindowMs] 를 [DefaultUndoStack] 의
 * buffering window 로 넘긴다 — [EditorEngine] 구현은 이 인스턴스를 직접 받지 않는다.
 *
 * # buffering window 의미
 *
 * 사용자가 짧은 시간 안에 연속 입력하는 bufferable 명령([EditorCommand.InsertText] /
 * [EditorCommand.DeleteBackward] / [EditorCommand.DeleteForward])을 단일 Undo entry 로 묶어,
 * Undo / Redo 시 한 번의 사용자 액션 단위로 rollback 되도록 합니다.
 * window 안 연속 입력은 같은 Undo snapshot 으로 합쳐지고, window 가 만료되면 새 snapshot 이
 * UndoStack 에 push 됩니다.
 *
 * # 본 데이터 클래스의 immutability
 *
 * `data class` 의 [copy] 패턴으로 일부 필드만 변경한 새 인스턴스를 생성할 수 있습니다.
 *
 * @property insertBufferWindowMs bufferable 명령([EditorCommand.InsertText] /
 *                                [EditorCommand.DeleteBackward] / [EditorCommand.DeleteForward])의
 *                                연속 입력을 단일 Undo entry 로 묶는 buffering window (ms).
 *                                default 800ms.
 *
 * @see EditorEngine
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor spec §13.4</a>
 */
data class CursorPolicy(
    val insertBufferWindowMs: Long
) {
    companion object {
        /**
         * 기본 [CursorPolicy] 인스턴스 — Editor spec §13.4 의 default 값.
         *
         *   - [insertBufferWindowMs] = 800L (ms) — Insert 입력 buffering window.
         *
         * @return 기본 정책 [CursorPolicy] 인스턴스.
         */
        fun default(): CursorPolicy = CursorPolicy(
            insertBufferWindowMs = 800L
        )
    }
}
