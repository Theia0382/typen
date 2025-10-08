package com.starpiece.docunote.domain.editor

import android.util.Log
import android.view.KeyEvent
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition

/**
 * TextEditorEngine 기본 구현 (MVP Phase 1)
 *
 * 텍스트 편집의 핵심 로직을 구현합니다.
 * Document 구조를 직접 수정하며, 변경 사항을 LayoutEngine에 알립니다.
 *
 * MVP 간소화:
 * - 선택 영역 없음 (커서만)
 * - 좌/우 이동만 (위/아래 미구현)
 * - Paragraph 경계에서 병합 미구현
 *
 * Phase 2 확장:
 * - 선택 영역 지원
 * - Run 자동 분할
 * - Paragraph 병합
 * - 위/아래 커서 이동
 *
 * @property document 편집 대상 문서
 * @property positionCalculator 좌표 변환기
 * @property layoutEngine 레이아웃 엔진
 */
class TextEditorEngineImpl(
    private val document: Document,
    private val positionCalculator: PositionCalculator,
    private val layoutEngine: LayoutEngine
) : TextEditorEngine {

    // 현재 커서 위치
    private var cursorPosition: CursorPosition = CursorPosition(
        section = document.sections.first(),
        paragraph = document.sections.first().paragraphs.first(),
        run = document.sections.first().paragraphs.first().runs.firstOrNull(),
        offset = 0
    )

    // 다음 입력에 적용될 서식 (MVP: 선택 영역 없으므로 이것만 사용)
    private var currentFormat: SimpleTextFormat = SimpleTextFormat()

    override fun insertText(text: String) {
        if (text.isEmpty()) return

        // 1. 현재 Run 가져오기 (없으면 생성)
        val currentRun = getCurrentRun()

        // 2. Run에 텍스트 삽입
        currentRun.insertText(cursorPosition.offset, text)

        // 3. 커서 위치 갱신 (삽입된 텍스트 뒤로)
        cursorPosition = cursorPosition.copy(
            offset = cursorPosition.offset + text.length
        )

        // 4. 레이아웃 무효화
        layoutEngine.invalidate(cursorPosition.paragraph)
    }

    override fun deleteText(direction: DeleteDirection) {
        when (direction) {
            DeleteDirection.BACKWARD -> deleteBackward()
            DeleteDirection.FORWARD -> deleteForward()
        }
    }

    /**
     * Backspace 동작 (이전 문자 삭제)
     *
     * MVP 간소화:
     * - Paragraph 시작에서 이전 Paragraph와 병합 미구현
     * - 단순히 아무 동작 안 함
     *
     * Phase 2: Paragraph 병합 구현
     */
    private fun deleteBackward() {
        if (cursorPosition.offset == 0) {
            // MVP: Paragraph 시작에서는 아무 동작 안 함
            // Phase 2: 이전 Paragraph와 병합
            return
        }

        val currentRun = getCurrentRun()

        // 1문자 삭제 (cursorPosition.offset - 1 부터 cursorPosition.offset 까지)
        currentRun.deleteText(cursorPosition.offset - 1, cursorPosition.offset)

        // 커서 위치 갱신 (한 칸 왼쪽)
        cursorPosition = cursorPosition.copy(
            offset = cursorPosition.offset - 1
        )

        // 레이아웃 무효화
        layoutEngine.invalidate(cursorPosition.paragraph)
    }

    /**
     * Delete 키 동작 (다음 문자 삭제)
     *
     * MVP 간소화:
     * - Paragraph 끝에서 다음 Paragraph와 병합 미구현
     *
     * Phase 2: Paragraph 병합 구현
     */
    private fun deleteForward() {
        val currentRun = getCurrentRun()

        if (cursorPosition.offset >= currentRun.text.length) {
            // MVP: Paragraph 끝에서는 아무 동작 안 함
            // Phase 2: 다음 Paragraph와 병합
            return
        }

        // 1문자 삭제 (cursorPosition.offset 부터 cursorPosition.offset + 1 까지)
        currentRun.deleteText(cursorPosition.offset, cursorPosition.offset + 1)

        // 커서 위치는 그대로 유지 (offset 변경 없음)

        // 레이아웃 무효화
        layoutEngine.invalidate(cursorPosition.paragraph)
    }

    override fun handleKeyEvent(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_ENTER -> {
                createNewParagraph()
                true
            }
            KeyEvent.KEYCODE_DEL -> {
                deleteText(DeleteDirection.BACKWARD)
                true
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                deleteText(DeleteDirection.FORWARD)
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                moveCursor(CursorDirection.LEFT)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                moveCursor(CursorDirection.RIGHT)
                true
            }
            // MVP: UP/DOWN은 Phase 2에서 구현
            else -> false
        }
    }

    override fun moveCursor(direction: CursorDirection) {
        when (direction) {
            CursorDirection.LEFT -> moveCursorLeft()
            CursorDirection.RIGHT -> moveCursorRight()
            // MVP: UP/DOWN은 Phase 2에서 구현
            else -> { /* 미구현 */ }
        }
    }

    /**
     * 커서 왼쪽 이동
     *
     * MVP 간소화:
     * - Run 경계에서 이전 Run으로 이동 미구현
     * - 단순히 현재 Run 내에서만 이동
     *
     * Phase 2: Run 경계, Paragraph 경계 넘어가는 이동 구현
     */
    private fun moveCursorLeft() {
        if (cursorPosition.offset > 0) {
            // 현재 Run 내에서 왼쪽으로
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset - 1
            )
        } else {
            // MVP: Run 시작에서는 아무 동작 안 함
            // Phase 2: 이전 Run으로 이동
        }
    }

    /**
     * 커서 오른쪽 이동
     *
     * MVP 간소화:
     * - Run 경계에서 다음 Run으로 이동 미구현
     * - 단순히 현재 Run 내에서만 이동
     *
     * Phase 2: Run 경계, Paragraph 경계 넘어가는 이동 구현
     */
    private fun moveCursorRight() {
        val currentRun = getCurrentRun()

        if (cursorPosition.offset < currentRun.text.length) {
            // 현재 Run 내에서 오른쪽으로
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset + 1
            )
        } else {
            // MVP: Run 끝에서는 아무 동작 안 함
            // Phase 2: 다음 Run으로 이동
        }
    }

    override fun setCursorPosition(position: DocumentPosition) {
        // PositionCalculator.hitTest() 결과를 커서 위치로 설정
        cursorPosition = CursorPosition(
            section = position.section,
            paragraph = position.paragraph,
            run = position.run,
            offset = position.offset
        )
    }

    override fun getCursorPosition(): CursorPosition {
        return cursorPosition
    }

    override fun applyFormat(format: SimpleTextFormat) {
        // MVP: 다음 입력에 적용될 서식만 변경
        currentFormat = format

        // Phase 2: 선택 영역이 있으면 해당 Run들의 서식 변경
        //   - Run 분할 (서식이 다른 부분)
        //   - 새 Run 생성 또는 기존 Run 서식 수정
    }

    override fun applyAlignment(alignment: TextAlignment) {
        // 현재 Paragraph의 정렬 변경
        val currentParagraph = cursorPosition.paragraph

        currentParagraph.format = currentParagraph.format.copy(
            alignment = alignment
        )

        // 레이아웃 무효화
        layoutEngine.invalidate(currentParagraph)
    }

    override fun createNewParagraph() {
        val currentParagraph = cursorPosition.paragraph
        val currentRun = getCurrentRun()
        val currentSection = cursorPosition.section

        // 1. 현재 Run을 커서 위치에서 분할
        val (leftRun, rightRun) = when {
            cursorPosition.offset > 0 && cursorPosition.offset < currentRun.text.length -> {
                // 중간에서 분할
                val left = Run(
                    text = currentRun.text.substring(0, cursorPosition.offset),
                    format = currentRun.format.copy()
                )
                val right = Run(
                    text = currentRun.text.substring(cursorPosition.offset),
                    format = currentRun.format.copy()
                )
                Pair(left, right)
            }
            cursorPosition.offset == 0 -> {
                // 시작점: 빈 왼쪽, 전체 오른쪽
                Pair(Run(text = "", format = currentRun.format.copy()), currentRun)
            }
            else -> {
                // 끝점: 전체 왼쪽, 빈 오른쪽
                Pair(currentRun, Run(text = "", format = currentRun.format.copy()))
            }
        }

        // 2. 새 Paragraph 생성 (서식 상속)
        val newParagraph = Paragraph(
            format = currentParagraph.format.copy()
        )
        newParagraph.addElement(rightRun)

        // 3. 현재 Paragraph를 leftRun으로 업데이트
        currentParagraph.removeElement(currentRun)
        currentParagraph.addElement(leftRun)

        // 4. Section에 새 Paragraph 추가
        val currentIndex = currentSection.paragraphs.indexOf(currentParagraph)
        currentSection.addParagraph(newParagraph, currentIndex + 1)

        // 5. 커서를 새 Paragraph 시작으로 이동
        cursorPosition = CursorPosition(
            section = currentSection,
            paragraph = newParagraph,
            run = rightRun,
            offset = 0
        )

        // 6. 레이아웃 무효화 (두 Paragraph 모두)
        layoutEngine.invalidate(currentParagraph)
        layoutEngine.invalidate(newParagraph)
    }

    override fun getDocument(): Document {
        return document
    }

    // --- Private Helper Methods ---

    /**
     * 현재 커서 위치의 Paragraph 반환
     */
    private fun getCurrentParagraph(): Paragraph {
        return cursorPosition.paragraph
    }

    /**
     * 현재 커서 위치의 Run 반환
     *
     * Run이 없으면 새로 생성합니다 (빈 Paragraph인 경우).
     *
     * @return Run 객체 (항상 non-null)
     */
    private fun getCurrentRun(): Run {
        return cursorPosition.run ?: run {
            // Run이 없으면 새로 생성 (빈 Paragraph)
            val newRun = Run(
                text = "",
                format = currentFormat.toTextFormat()
            )
            cursorPosition.paragraph.addElement(newRun)
            cursorPosition = cursorPosition.copy(run = newRun)
            newRun
        }
    }
}
