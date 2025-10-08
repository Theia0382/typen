package com.starpiece.docunote.domain.editor.command

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat

/**
 * 텍스트 삽입 명령
 *
 * MVP Phase 1: 기본 구조만 정의 (실제 Undo/Redo는 미구현)
 * Phase 2: 완전한 구현
 *
 * @property cursorPosition 삽입 위치
 * @property text 삽입할 텍스트
 */
class InsertTextCommand(
    private val cursorPosition: CursorPosition,
    private val text: String
) : EditorCommand {

    override fun execute() {
        // Phase 2 구현:
        // 1. cursorPosition의 Run에 text 삽입
        // 2. 레이아웃 무효화
        // MVP: 미구현 (TextEditorEngine이 직접 처리)
    }

    override fun undo() {
        // Phase 2 구현:
        // 1. 삽입된 텍스트 삭제
        // 2. 커서 위치 복원
        // 3. 레이아웃 무효화
    }

    override fun getDescription(): String {
        val preview = if (text.length > 20) {
            text.take(20) + "..."
        } else {
            text
        }
        return "텍스트 삽입: $preview"
    }
}

/**
 * 텍스트 삭제 명령
 *
 * MVP Phase 1: 기본 구조만 정의
 * Phase 2: 완전한 구현
 *
 * @property startPosition 삭제 시작 위치
 * @property endPosition 삭제 끝 위치
 */
class DeleteTextCommand(
    private val startPosition: CursorPosition,
    private val endPosition: CursorPosition
) : EditorCommand {

    // Undo를 위해 삭제된 텍스트 저장
    private var deletedText: String = ""

    // Undo를 위해 삭제된 Run 저장
    private var deletedRuns: List<Run> = emptyList()

    override fun execute() {
        // Phase 2 구현:
        // 1. startPosition ~ endPosition 범위의 텍스트 저장 (Undo용)
        // 2. 해당 범위 삭제
        // 3. 레이아웃 무효화
    }

    override fun undo() {
        // Phase 2 구현:
        // 1. 저장된 텍스트 복원
        // 2. 저장된 Run 복원
        // 3. 커서 위치 복원
        // 4. 레이아웃 무효화
    }

    override fun getDescription(): String {
        val preview = if (deletedText.length > 20) {
            deletedText.take(20) + "..."
        } else {
            deletedText
        }
        return "텍스트 삭제: $preview"
    }
}

/**
 * 서식 변경 명령
 *
 * MVP Phase 1: 기본 구조만 정의
 * Phase 2: 완전한 구현
 *
 * @property startPosition 서식 변경 시작 위치
 * @property endPosition 서식 변경 끝 위치
 * @property newFormat 새 서식
 */
class FormatCommand(
    private val startPosition: CursorPosition,
    private val endPosition: CursorPosition,
    private val newFormat: SimpleTextFormat
) : EditorCommand {

    // Undo를 위해 이전 서식 저장
    private var oldFormats: List<Pair<Run, SimpleTextFormat>> = emptyList()

    override fun execute() {
        // Phase 2 구현:
        // 1. startPosition ~ endPosition 범위의 Run들의 이전 서식 저장
        // 2. 새 서식 적용
        // 3. 필요 시 Run 분할
        // 4. 레이아웃 무효화
    }

    override fun undo() {
        // Phase 2 구현:
        // 1. 저장된 이전 서식 복원
        // 2. Run 병합 (분할되었던 Run 복원)
        // 3. 레이아웃 무효화
    }

    override fun getDescription(): String {
        return "서식 변경: ${newFormat}"
    }
}

/**
 * 단락 생성 명령
 *
 * MVP Phase 1: 기본 구조만 정의
 * Phase 2: 완전한 구현
 *
 * @property cursorPosition 단락 분할 위치
 */
class CreateParagraphCommand(
    private val cursorPosition: CursorPosition
) : EditorCommand {

    // Undo를 위해 생성된 Paragraph 저장
    private var createdParagraph: Paragraph? = null

    // Undo를 위해 원래 Paragraph 상태 저장
    private var originalParagraphState: Paragraph? = null

    override fun execute() {
        // Phase 2 구현:
        // 1. 현재 Paragraph를 커서 위치에서 분할
        // 2. 새 Paragraph 생성 및 Section에 추가
        // 3. 원래 Paragraph와 새 Paragraph 저장 (Undo용)
        // 4. 레이아웃 무효화
    }

    override fun undo() {
        // Phase 2 구현:
        // 1. 생성된 Paragraph 삭제
        // 2. 원래 Paragraph 복원 (분할 이전 상태)
        // 3. 커서 위치 복원
        // 4. 레이아웃 무효화
    }

    override fun getDescription(): String {
        return "새 단락 생성"
    }
}

/**
 * 복합 명령
 *
 * 여러 명령을 하나로 묶어서 실행합니다.
 * Undo 시 모든 하위 명령을 역순으로 취소합니다.
 *
 * Phase 2 사용 예:
 * - 서식이 적용된 텍스트 붙여넣기 (텍스트 삽입 + 서식 변경)
 * - 글머리 기호 추가 (단락 서식 변경 + 텍스트 삽입)
 *
 * @property commands 하위 명령 목록
 * @property description 명령 설명
 */
class CompositeCommand(
    private val commands: List<EditorCommand>,
    private val description: String
) : EditorCommand {

    override fun execute() {
        commands.forEach { it.execute() }
    }

    override fun undo() {
        // 역순으로 취소
        commands.reversed().forEach { it.undo() }
    }

    override fun getDescription(): String {
        return description
    }
}
