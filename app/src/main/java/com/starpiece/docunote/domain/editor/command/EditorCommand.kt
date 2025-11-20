package com.starpiece.docunote.domain.editor.command

/**
 * 편집기 명령 인터페이스 (Command 패턴)
 *
 * Undo/Redo 기능을 위한 명령 패턴 구현입니다.
 * 모든 편집 작업(삽입, 삭제, 서식 변경 등)을 Command 객체로 캡슐화합니다.
 *
 * MVP Phase 1: 기본 구조만 정의 (실제 Undo/Redo는 미구현)
 * Phase 2: 완전한 Undo/Redo 구현
 *
 * Command 패턴의 이점:
 * - 편집 작업을 객체로 캡슐화
 * - 실행 취소(Undo) 가능
 * - 다시 실행(Redo) 가능
 * - 히스토리 관리 용이
 *
 * 사용 예시:
 * ```kotlin
 * // Phase 2에서 사용
 * val command = InsertTextCommand(cursorPosition, "Hello")
 * commandManager.execute(command)
 *
 * // Undo
 * commandManager.undo() // "Hello" 삭제
 *
 * // Redo
 * commandManager.redo() // "Hello" 다시 삽입
 * ```
 *
 * @see InsertTextCommand
 * @see DeleteTextCommand
 * @see FormatCommand
 */
interface EditorCommand {
    /**
     * 명령 실행
     *
     * Document를 수정하여 명령의 효과를 적용합니다.
     */
    fun execute()

    /**
     * 명령 취소 (Undo)
     *
     * Document를 명령 실행 이전 상태로 되돌립니다.
     */
    fun undo()

    /**
     * 명령 다시 실행 (Redo)
     *
     * undo()로 취소된 명령을 다시 실행합니다.
     * 기본 구현은 execute()와 동일합니다.
     */
    fun redo() {
        execute()
    }

    /**
     * 명령 설명 (디버깅 및 UI 표시용)
     *
     * @return 명령의 간단한 설명 (예: "텍스트 삽입: Hello")
     */
    fun getDescription(): String
}

/**
 * 명령 관리자
 *
 * 편집 명령의 실행, Undo, Redo를 관리합니다.
 * 히스토리 스택을 유지하여 여러 단계의 Undo/Redo를 지원합니다.
 *
 * MVP Phase 1: 기본 구조만 정의 (실제로는 사용 안 함)
 * Phase 2: 완전한 구현
 *
 * @property maxHistorySize 최대 히스토리 크기 (기본값: 100)
 */
class CommandManager(
    private val maxHistorySize: Int = 100
) {
    // Undo 스택 (실행된 명령들)
    private val undoStack = mutableListOf<EditorCommand>()

    // Redo 스택 (취소된 명령들)
    private val redoStack = mutableListOf<EditorCommand>()

    /**
     * 명령 실행 및 히스토리 추가
     *
     * @param command 실행할 명령
     */
    fun execute(command: EditorCommand) {
        command.execute()
        undoStack.add(command)

        // Redo 스택 클리어 (새 명령 실행 시 Redo 불가)
        redoStack.clear()

        // 히스토리 크기 제한
        if (undoStack.size > maxHistorySize) {
            undoStack.removeAt(0)
        }
    }

    /**
     * 마지막 명령 취소 (Undo)
     *
     * @return 취소 성공 여부
     */
    fun undo(): Boolean {
        if (!canUndo()) return false

        val command = undoStack.removeAt(undoStack.lastIndex)
        command.undo()
        redoStack.add(command)

        return true
    }

    /**
     * 마지막으로 취소된 명령 다시 실행 (Redo)
     *
     * @return Redo 성공 여부
     */
    fun redo(): Boolean {
        if (!canRedo()) return false

        val command = redoStack.removeAt(redoStack.lastIndex)
        command.redo()
        undoStack.add(command)

        return true
    }

    /**
     * Undo 가능 여부
     *
     * @return Undo 스택이 비어있지 않으면 true
     */
    fun canUndo(): Boolean {
        return undoStack.isNotEmpty()
    }

    /**
     * Redo 가능 여부
     *
     * @return Redo 스택이 비어있지 않으면 true
     */
    fun canRedo(): Boolean {
        return redoStack.isNotEmpty()
    }

    /**
     * 히스토리 클리어
     *
     * 모든 Undo/Redo 히스토리를 삭제합니다.
     */
    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    /**
     * 현재 히스토리 크기
     *
     * @return Undo 스택의 크기
     */
    fun getHistorySize(): Int {
        return undoStack.size
    }
}
