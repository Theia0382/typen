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
    private var document: Document,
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
        val desiredFormat = currentFormat.toTextFormat()

        // 2. 서식이 다르면 Run 분할 및 새 Run 생성
        if (currentRun.format != desiredFormat) {
            val paragraph = cursorPosition.paragraph
            val offset = cursorPosition.offset

            Log.d("INSERT_TEXT", "Format mismatch detected. Current: ${currentRun.format}, Desired: $desiredFormat")
            Log.d("INSERT_TEXT", "Current run text: '${currentRun.text}', offset: $offset")

            // 2.1. 현재 Run을 offset 위치에서 분할 (중간인 경우)
            if (offset > 0 && offset < currentRun.text.length) {
                val rightRun = currentRun.split(offset)
                val runIndex = paragraph.elements.indexOf(currentRun)
                paragraph.addElement(rightRun, runIndex + 1)
                Log.d("INSERT_TEXT", "Run split at offset $offset. Left: '${currentRun.text}', Right: '${rightRun.text}'")
            }

            // 2.2. 새 Run 생성 (원하는 서식으로)
            val newRun = Run(
                text = text,
                format = desiredFormat
            )
            Log.d("INSERT_TEXT", "Created new Run with text: '$text', format: $desiredFormat")

            // 2.3. 새 Run을 적절한 위치에 삽입
            val insertIndex = if (offset >= currentRun.text.length) {
                // 끝에 삽입: 현재 Run 다음
                paragraph.elements.indexOf(currentRun) + 1
            } else {
                // 시작이나 중간에 삽입: 현재 Run 위치
                paragraph.elements.indexOf(currentRun)
            }
            paragraph.addElement(newRun, insertIndex)
            Log.d("INSERT_TEXT", "Inserted new Run at index $insertIndex")

            // 2.4a. 빈 Run 정리 (서식 변경으로 인한 빈 Run 제거)
            if (currentRun.text.isEmpty()) {
                Log.d("INSERT_TEXT", "Removing empty currentRun after format change")
                paragraph.removeElement(currentRun)
            }

            // 2.4b. 커서를 새 Run 끝으로 이동
            cursorPosition = cursorPosition.copy(
                run = newRun,
                offset = text.length
            )
            Log.d("INSERT_TEXT", "Cursor moved to new Run, offset: ${text.length}")
        } else {
            // 3. 서식이 같으면 기존 Run에 삽입
            Log.d("INSERT_TEXT", "Format match. Inserting into current run.")
            currentRun.insertText(cursorPosition.offset, text)

            // 커서 위치 갱신 (삽입된 텍스트 뒤로)
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset + text.length
            )
        }

        // 4. 레이아웃 무효화
        layoutEngine.invalidate(cursorPosition.paragraph)

        // 5. Run 자동 병합 (서식 최적화)
        mergeAdjacentRunsWithSameFormat(cursorPosition.paragraph)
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
     * 3계층 삭제 구조:
     * - Level 1: Run 내부 삭제 (offset > 0)
     * - Level 2: Run 간 삭제 (같은 Paragraph 내, 이전 Run의 마지막 문자 삭제)
     * - Level 3: Paragraph 간 병합 (Paragraph 시작점)
     *
     * Run 경계 문제 수정 (2025-10-12):
     * - Level 2 로직 추가하여 Run 간 삭제 지원
     */
    private fun deleteBackward() {
        if (cursorPosition.offset > 0) {
            // Level 1: Run 내부 삭제
            val currentRun = getCurrentRun()
            currentRun.deleteText(cursorPosition.offset - 1, cursorPosition.offset)
            cursorPosition = cursorPosition.copy(offset = cursorPosition.offset - 1)
            layoutEngine.invalidate(cursorPosition.paragraph)
        } else {
            // Level 2: Run 간 삭제 (같은 Paragraph 내)
            val currentParagraph = cursorPosition.paragraph
            val currentRun = cursorPosition.run ?: return
            val currentRunIndex = currentParagraph.runs.indexOf(currentRun)

            if (currentRunIndex > 0) {
                // 이전 Run의 마지막 문자 삭제
                val previousRun = currentParagraph.runs[currentRunIndex - 1]

                if (previousRun.text.isNotEmpty()) {
                    val deleteOffset = previousRun.text.length - 1
                    previousRun.deleteText(deleteOffset, deleteOffset + 1)

                    // 커서를 이전 Run의 (원래 길이 - 1) 위치로
                    cursorPosition = CursorPosition(
                        section = cursorPosition.section,
                        paragraph = currentParagraph,
                        run = previousRun,
                        offset = deleteOffset
                    )

                    // 이전 Run이 비면 제거
                    if (previousRun.text.isEmpty()) {
                        currentParagraph.removeElement(previousRun)
                    }

                    layoutEngine.invalidate(currentParagraph)
                }
            } else {
                // Level 3: Paragraph 간 병합
                val currentSection = cursorPosition.section
                val paragraphIndex = currentSection.paragraphs.indexOf(currentParagraph)

                // 첫 번째 Paragraph이면 병합 불가 (문서 시작점)
                if (paragraphIndex <= 0) {
                    return
                }

                // 이전 Paragraph 가져오기
                val previousParagraph = currentSection.paragraphs[paragraphIndex - 1]

                // Run 병합 로직: 이전 Paragraph의 마지막 Run과 현재 Paragraph의 첫 Run을 비교
                val previousLastRun = previousParagraph.runs.lastOrNull()
                val currentFirstRun = currentParagraph.runs.firstOrNull()

                Log.d("BACKSPACE", ">>> RUN MERGE CHECK")
                Log.d("BACKSPACE", "Previous last run: '${previousLastRun?.text}', format=${previousLastRun?.format}")
                Log.d("BACKSPACE", "Current first run: '${currentFirstRun?.text}', format=${currentFirstRun?.format}")
                Log.d("BACKSPACE", "Formats match: ${previousLastRun?.format == currentFirstRun?.format}")

                // 같은 서식이면 Run 병합
                if (previousLastRun != null && currentFirstRun != null &&
                    previousLastRun is Run && currentFirstRun is Run &&
                    previousLastRun.format == currentFirstRun.format) {

                    // 병합 지점 offset 계산 (병합 전 이전 Run의 길이)
                    val mergeOffset = previousLastRun.text.length

                    // Run 병합: 이전 Run에 현재 Run의 텍스트 추가
                    previousLastRun.insertText(previousLastRun.text.length, currentFirstRun.text)

                    Log.d("BACKSPACE", ">>> RUNS MERGED: '${previousLastRun.text}' (length=${previousLastRun.text.length})")

                    // 현재 Paragraph의 나머지 요소들 추가 (첫 Run은 이미 병합했으므로 제외)
                    currentParagraph.elements.drop(1).forEach { element ->
                        previousParagraph.addElement(element)
                    }

                    // 커서 위치를 병합 지점으로
                    cursorPosition = CursorPosition(
                        section = currentSection,
                        paragraph = previousParagraph,
                        run = previousLastRun,
                        offset = mergeOffset
                    )
                } else {
                    // 서식이 다르거나 Run이 null이면 기존 로직 (단순 추가)
                    Log.d("BACKSPACE", ">>> RUNS NOT MERGED: Different formats or null")

                    val mergeOffset = previousParagraph.runs.sumOf { it.text.length }
                    val targetRun = previousParagraph.runs.lastOrNull()

                    currentParagraph.elements.forEach { element ->
                        previousParagraph.addElement(element)
                    }

                    cursorPosition = CursorPosition(
                        section = currentSection,
                        paragraph = previousParagraph,
                        run = targetRun,
                        offset = mergeOffset
                    )
                }

                // 현재 Paragraph를 Section에서 제거
                currentSection.removeParagraphAt(paragraphIndex)

                // 레이아웃 무효화
                layoutEngine.invalidate(previousParagraph)
            }
        }
    }

    /**
     * Delete 키 동작 (다음 문자 삭제)
     *
     * 3계층 삭제 구조:
     * - Level 1: Run 내부 삭제 (offset < length)
     * - Level 2: Run 간 삭제 (같은 Paragraph 내, 다음 Run의 첫 문자 삭제)
     * - Level 3: Paragraph 간 병합 (Paragraph 끝점)
     *
     * Run 경계 문제 수정 (2025-10-12):
     * - Level 2 로직 추가하여 Run 간 삭제 지원
     */
    private fun deleteForward() {
        val currentRun = getCurrentRun()

        if (cursorPosition.offset < currentRun.text.length) {
            // Level 1: Run 내부 삭제
            currentRun.deleteText(cursorPosition.offset, cursorPosition.offset + 1)
            layoutEngine.invalidate(cursorPosition.paragraph)
        } else {
            // Level 2: Run 간 삭제 (같은 Paragraph 내)
            val currentParagraph = cursorPosition.paragraph
            val currentRunIndex = currentParagraph.runs.indexOf(currentRun)

            if (currentRunIndex < currentParagraph.runs.size - 1) {
                // 다음 Run의 첫 문자 삭제
                val nextRun = currentParagraph.runs[currentRunIndex + 1]

                if (nextRun.text.isNotEmpty()) {
                    nextRun.deleteText(0, 1)

                    // 커서는 현재 위치 유지

                    // 다음 Run이 비면 제거
                    if (nextRun.text.isEmpty()) {
                        currentParagraph.removeElement(nextRun)
                        // 커서의 run 참조가 제거된 Run을 가리키면 갱신 필요
                        if (cursorPosition.run == nextRun) {
                            cursorPosition = cursorPosition.copy(run = currentRun)
                        }
                    }

                    layoutEngine.invalidate(currentParagraph)
                }
            } else {
                // Level 3: Paragraph 간 병합
                val currentSection = cursorPosition.section
                val paragraphIndex = currentSection.paragraphs.indexOf(currentParagraph)

                Log.d("DELETE_FWD", "=== DELETE FORWARD (PARAGRAPH MERGE) START ===")
                Log.d("DELETE_FWD", "Paragraphs: ${currentSection.paragraphs.size}")
                Log.d("DELETE_FWD", "Current paragraph elements: ${currentParagraph.elements.size}")
                Log.d("DELETE_FWD", "Current paragraph index: $paragraphIndex")

                // 마지막 Paragraph이면 병합 불가 (문서 끝)
                if (paragraphIndex >= currentSection.paragraphs.size - 1) {
                    Log.d("DELETE_FWD", ">>> MERGE ABORT: Last paragraph, no merge possible")
                    return
                }

                // 다음 Paragraph 가져오기
                val nextParagraph = currentSection.paragraphs[paragraphIndex + 1]
                Log.d("DELETE_FWD", "Next paragraph elements: ${nextParagraph.elements.size}")
                nextParagraph.elements.forEachIndexed { index, element ->
                    if (element is Run) {
                        Log.d("DELETE_FWD", "  Element[$index]: Run(text='${element.text}', length=${element.text.length})")
                    } else {
                        Log.d("DELETE_FWD", "  Element[$index]: ${element::class.simpleName}")
                    }
                }

                // 1. 현재 Paragraph가 빈 Run만 가지고 있는지 확인
                val allRunsEmpty = currentParagraph.elements.filterIsInstance<Run>().all { it.text.isEmpty() }

                if (allRunsEmpty) {
                    // 빈 Paragraph에서 DELETE: 현재 Paragraph 삭제, 커서를 다음 Paragraph로 이동
                    Log.d("DELETE_FWD", ">>> EMPTY PARAGRAPH DELETE: Removing current paragraph, moving to next")

                    // 현재 Paragraph 삭제
                    currentSection.removeParagraphAt(paragraphIndex)
                    Log.d("DELETE_FWD", "After removal, total paragraphs: ${currentSection.paragraphs.size}")

                    // 다음 Paragraph는 이제 같은 인덱스에 위치
                    val newCurrentParagraph = currentSection.paragraphs[paragraphIndex]
                    Log.d("DELETE_FWD", "New current paragraph elements: ${newCurrentParagraph.elements.size}")

                    // 커서를 다음 Paragraph(이제 현재 위치)의 시작으로 이동
                    val firstRun = newCurrentParagraph.runs.firstOrNull()
                    cursorPosition = CursorPosition(
                        section = currentSection,
                        paragraph = newCurrentParagraph,
                        run = firstRun,
                        offset = 0
                    )
                    Log.d("DELETE_FWD", "Cursor moved to start of next paragraph")

                    // 레이아웃 무효화
                    layoutEngine.invalidate(newCurrentParagraph)
                } else {
                    // 비어있지 않은 Paragraph: 다음 Paragraph와 병합
                    Log.d("DELETE_FWD", ">>> PARAGRAPH MERGE: Merging next paragraph into current")

                    // Run 병합 로직: 현재 Paragraph의 마지막 Run과 다음 Paragraph의 첫 Run을 비교
                    val currentLastRun = currentParagraph.runs.lastOrNull()
                    val nextFirstRun = nextParagraph.runs.firstOrNull()

                    Log.d("DELETE_FWD", ">>> RUN MERGE CHECK")
                    Log.d("DELETE_FWD", "Current last run: '${currentLastRun?.text}', format=${currentLastRun?.format}")
                    Log.d("DELETE_FWD", "Next first run: '${nextFirstRun?.text}', format=${nextFirstRun?.format}")
                    Log.d("DELETE_FWD", "Formats match: ${currentLastRun?.format == nextFirstRun?.format}")

                    // 같은 서식이면 Run 병합
                    if (currentLastRun != null && nextFirstRun != null &&
                        currentLastRun is Run && nextFirstRun is Run &&
                        currentLastRun.format == nextFirstRun.format) {

                        // Run 병합: 현재 Run에 다음 Run의 텍스트 추가
                        currentLastRun.insertText(currentLastRun.text.length, nextFirstRun.text)

                        Log.d("DELETE_FWD", ">>> RUNS MERGED: '${currentLastRun.text}' (length=${currentLastRun.text.length})")

                        // 다음 Paragraph의 나머지 요소들 추가 (첫 Run은 이미 병합했으므로 제외)
                        nextParagraph.elements.drop(1).forEach { element ->
                            if (element is Run && element.text.isEmpty()) {
                                Log.d("DELETE_FWD", "  Skipping empty Run")
                            } else {
                                currentParagraph.addElement(element)
                                Log.d("DELETE_FWD", "  Added element: ${element::class.simpleName}")
                            }
                        }
                    } else {
                        // 서식이 다르거나 Run이 null이면 기존 로직 (단순 추가)
                        Log.d("DELETE_FWD", ">>> RUNS NOT MERGED: Different formats or null")

                        var mergedCount = 0
                        var skippedCount = 0
                        nextParagraph.elements.forEach { element ->
                            if (element is Run && element.text.isEmpty()) {
                                skippedCount++
                                Log.d("DELETE_FWD", "  Skipping empty Run")
                            } else {
                                currentParagraph.addElement(element)
                                mergedCount++
                                Log.d("DELETE_FWD", "  Merged element: ${element::class.simpleName}")
                            }
                        }
                        Log.d("DELETE_FWD", "After merge: ${currentParagraph.elements.size} elements (merged=$mergedCount, skipped=$skippedCount)")
                    }

                    // 3. 다음 Paragraph를 Section에서 제거
                    currentSection.removeParagraphAt(paragraphIndex + 1)
                    Log.d("DELETE_FWD", "After removal, total paragraphs: ${currentSection.paragraphs.size}")

                    // 4. 커서 위치는 그대로 유지 (현재 Run의 끝)
                    Log.d("DELETE_FWD", "Cursor position maintained at end of current run")

                    // 레이아웃 무효화
                    layoutEngine.invalidate(currentParagraph)
                }

                Log.d("DELETE_FWD", "=== DELETE FORWARD (PARAGRAPH MERGE) END ===")
            }
        }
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
     * 3계층 커서 이동 구조:
     * - Level 1: Run 내부 이동 (offset > 0)
     * - Level 2: Run 간 이동 (같은 Paragraph 내)
     * - Level 3: Paragraph 간 이동 (같은 Section 내)
     *
     * Run 경계 문제 수정 (2025-10-12):
     * - Level 2 로직 추가하여 Run 간 이동 지원
     */
    private fun moveCursorLeft() {
        if (cursorPosition.offset > 0) {
            // Level 1: Run 내부 이동
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset - 1
            )
        } else {
            // Level 2: Run 간 이동 (같은 Paragraph 내)
            val currentParagraph = cursorPosition.paragraph
            val currentRun = cursorPosition.run ?: return
            val currentRunIndex = currentParagraph.runs.indexOf(currentRun)

            if (currentRunIndex > 0) {
                // 이전 Run으로 이동
                val previousRun = currentParagraph.runs[currentRunIndex - 1]
                // Run 경계 건너뛰기: length-1로 설정 (length 대신)
                val newOffset = maxOf(previousRun.text.length - 1, 0)
                cursorPosition = CursorPosition(
                    section = cursorPosition.section,
                    paragraph = currentParagraph,
                    run = previousRun,
                    offset = newOffset
                )
            } else {
                // Level 3: Paragraph 간 이동
                val currentSection = cursorPosition.section
                val paragraphIndex = currentSection.paragraphs.indexOf(currentParagraph)

                if (paragraphIndex > 0) {
                    val previousParagraph = currentSection.paragraphs[paragraphIndex - 1]
                    val lastRun = previousParagraph.runs.lastOrNull()

                    cursorPosition = CursorPosition(
                        section = currentSection,
                        paragraph = previousParagraph,
                        run = lastRun,
                        offset = lastRun?.text?.length ?: 0
                    )
                }
                // else: 문서 시작점 - 이동 불가
            }
        }
    }

    /**
     * 커서 오른쪽 이동
     *
     * 3계층 커서 이동 구조:
     * - Level 1: Run 내부 이동 (offset < length)
     * - Level 2: Run 간 이동 (같은 Paragraph 내)
     * - Level 3: Paragraph 간 이동 (같은 Section 내)
     *
     * Run 경계 문제 수정 (2025-10-12):
     * - Level 2 로직 추가하여 Run 간 이동 지원
     */
    private fun moveCursorRight() {
        val currentRun = getCurrentRun()

        if (cursorPosition.offset < currentRun.text.length) {
            // Level 1: Run 내부 이동
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset + 1
            )
        } else {
            // Level 2: Run 간 이동 (같은 Paragraph 내)
            val currentParagraph = cursorPosition.paragraph
            val currentRunIndex = currentParagraph.runs.indexOf(currentRun)

            if (currentRunIndex < currentParagraph.runs.size - 1) {
                // 다음 Run으로 이동
                val nextRun = currentParagraph.runs[currentRunIndex + 1]
                // Run 경계 건너뛰기: offset=1로 설정 (0 대신)
                val newOffset = if (nextRun.text.isNotEmpty()) 1 else 0
                cursorPosition = CursorPosition(
                    section = cursorPosition.section,
                    paragraph = currentParagraph,
                    run = nextRun,
                    offset = newOffset
                )
            } else {
                // Level 3: Paragraph 간 이동
                val currentSection = cursorPosition.section
                val paragraphIndex = currentSection.paragraphs.indexOf(currentParagraph)

                if (paragraphIndex < currentSection.paragraphs.size - 1) {
                    val nextParagraph = currentSection.paragraphs[paragraphIndex + 1]
                    val firstRun = nextParagraph.runs.firstOrNull()

                    cursorPosition = CursorPosition(
                        section = currentSection,
                        paragraph = nextParagraph,
                        run = firstRun,
                        offset = 0
                    )
                }
                // else: 문서 끝점 - 이동 불가
            }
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

    /**
     * 문서 교체 (불러오기용)
     *
     * 새로 로드된 문서로 교체하고 커서를 첫 위치로 이동합니다.
     * 문서 불러오기 후 호출되어야 합니다.
     *
     * MVP Phase 1:
     * - 커서를 첫 Section의 첫 Paragraph의 첫 Run의 offset=0으로 이동
     * - 레이아웃 재계산은 ViewModel에서 수행
     *
     * Phase 2:
     * - 문서 교체 전 메타데이터 저장
     * - 이전 커서 위치 복원 옵션
     *
     * @param newDocument 새로 로드된 문서
     * @throws IllegalStateException 문서에 Section이나 Paragraph가 없는 경우
     */
    fun setDocument(newDocument: Document) {
        document = newDocument

        // 첫 Section의 첫 Paragraph의 첫 Run으로 커서 이동
        val firstSection = document.sections.firstOrNull()
            ?: throw IllegalStateException("Document has no sections")
        val firstParagraph = firstSection.paragraphs.firstOrNull()
            ?: throw IllegalStateException("Section has no paragraphs")
        val firstRun = firstParagraph.runs.firstOrNull()

        cursorPosition = CursorPosition(
            section = firstSection,
            paragraph = firstParagraph,
            run = firstRun,
            offset = 0
        )
    }

    // --- Private Helper Methods ---

    /**
     * 동일한 서식을 가진 인접한 Run들을 자동으로 병합
     *
     * 텍스트 입력 시 서식이 같은 Run이 여러 개 생성될 수 있습니다.
     * 이 메서드는 인접한 Run들을 순회하며 서식이 동일하면 자동으로 병합하여
     * 메모리 효율성과 렌더링 성능을 향상시킵니다.
     *
     * MVP Phase 1 (보고서 섹션 7.2):
     * - Paragraph 내 모든 Run 순회
     * - 인접한 두 Run의 서식 비교 (format == nextFormat)
     * - 서식이 같으면 Run.mergeWith() 호출하여 병합
     * - 병합된 Run을 Paragraph에서 제거
     * - 연속 병합 지원 (같은 인덱스에서 다음 Run 재비교)
     *
     * Phase 2 확장:
     * - 빈 Run 제거 최적화
     * - 병합 통계 수집 (성능 분석용)
     *
     * 사용 예시:
     * ```kotlin
     * // Bold 서식으로 "Hello" 입력 → Run1(bold, "Hello")
     * // Bold 서식으로 " " 입력 → Run2(bold, " ")
     * // Bold 서식으로 "World" 입력 → Run3(bold, "World")
     * mergeAdjacentRunsWithSameFormat(paragraph)
     * // 결과: Run1(bold, "Hello World") - 3개가 1개로 병합
     * ```
     *
     * @param paragraph 병합 대상 Paragraph
     */
    private fun mergeAdjacentRunsWithSameFormat(paragraph: Paragraph) {
        val runs = paragraph.runs.toMutableList()
        var i = 0
        var mergeCount = 0 // 병합 횟수 추적 (디버깅용)

        Log.d("RUN_MERGE", ">>> RUN MERGE START: ${runs.size} runs")

        while (i < runs.size - 1) {
            val currentRun = runs[i]
            val nextRun = runs[i + 1]

            Log.d("RUN_MERGE", "Comparing Run[$i] (text='${currentRun.text}', format=${currentRun.format}) with Run[${i+1}] (text='${nextRun.text}', format=${nextRun.format})")

            // 서식이 같으면 병합
            if (currentRun.format == nextRun.format) {
                Log.d("RUN_MERGE", "  ✓ Formats match! Merging...")

                // 병합 전 텍스트 길이 기록
                val beforeLength = currentRun.text.length

                // Run 병합: currentRun에 nextRun의 텍스트 추가
                currentRun.mergeWith(nextRun)

                // Paragraph에서 nextRun 제거
                paragraph.removeElement(nextRun)

                // runs 리스트에서도 제거 (로컬 복사본)
                runs.removeAt(i + 1)

                mergeCount++
                Log.d("RUN_MERGE", "  Merged: '${currentRun.text}' (length: $beforeLength → ${currentRun.text.length})")
                Log.d("RUN_MERGE", "  Remaining runs: ${runs.size}")

                // i는 증가시키지 않음 (같은 위치에서 다음 Run과도 비교)
            } else {
                Log.d("RUN_MERGE", "  ✗ Formats differ. Moving to next pair.")
                i++
            }
        }

        Log.d("RUN_MERGE", ">>> RUN MERGE END: ${runs.size} runs (merged $mergeCount times)")
    }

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
