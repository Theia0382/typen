package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.input.KeyCode
import com.starpiece.docunote.domain.common.input.KeyInput
import com.starpiece.docunote.domain.common.logging.Logger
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
    private val layoutEngine: LayoutEngine,
    private val logger: Logger
) : TextEditorEngine {

    // 현재 커서 위치 (Phase 1.5: Paragraph 기반)
    private var cursorPosition: CursorPosition = CursorPosition(
        section = document.sections.first(),
        paragraph = document.sections.first().paragraphs.first(),
        offset = 0  // Paragraph 시작
    )

    // 다음 입력에 적용될 서식 (MVP: 선택 영역 없으므로 이것만 사용)
    private var currentFormat: SimpleTextFormat = SimpleTextFormat()

    /**
     * 문서 mutation SSoT 버전 카운터 (DOCUNOTE-138).
     *
     * 모든 텍스트 mutation 메서드는 종료 직전 [bump] 를 호출하여 본 값을 1 증가시킨다.
     * [setDocument] (load 흐름) 시 0L 로 초기화되어 load 직후 자동 저장을 회피한다.
     */
    private val _documentVersion = MutableStateFlow(0L)
    override val documentVersion: StateFlow<Long> = _documentVersion.asStateFlow()

    /**
     * [_documentVersion] 을 1 증가시키는 단축 함수.
     *
     * 모든 텍스트 mutation 경로 (insertText, deleteText, applyFormat, applyAlignment,
     * createNewParagraph, insertPageBreak, deleteRange, applyFormatToRange) 의 종료 직전에
     * 호출된다.
     */
    private fun bump() {
        _documentVersion.value = _documentVersion.value + 1
    }

    override fun markModified() {
        bump()
    }

    override fun insertText(text: String) {
        if (text.isEmpty()) return

        val paragraph = cursorPosition.paragraph
        val paragraphOffset = cursorPosition.offset

        // 1. Paragraph offset → Run 매핑 (내부 처리)
        val (targetRun, runOffset) = paragraph.mapToRun(paragraphOffset)
        val currentRun = targetRun ?: getCurrentRun()
        val desiredFormat = currentFormat.toTextFormat()

        // 2. 서식이 다르면 Run 분할 및 새 Run 생성
        if (currentRun.format != desiredFormat) {
            if (BuildConfig.DEBUG) {
                logger.debug("INSERT_TEXT", "Format mismatch detected. Current: ${currentRun.format}, Desired: $desiredFormat")
            }
            if (BuildConfig.DEBUG) {
                logger.debug("INSERT_TEXT", "Current run text: '${currentRun.text}', runOffset: $runOffset, paragraphOffset: $paragraphOffset")
            }

            // 2.1. 현재 Run을 runOffset 위치에서 분할 (중간인 경우)
            if (runOffset > 0 && runOffset < currentRun.text.length) {
                val rightRun = currentRun.split(runOffset)
                val runIndex = paragraph.elements.indexOf(currentRun)
                paragraph.addElement(rightRun, runIndex + 1)
                if (BuildConfig.DEBUG) {
                    logger.debug("INSERT_TEXT", "Run split at runOffset $runOffset. Left: '${currentRun.text}', Right: '${rightRun.text}'")
                }
            }

            // 2.2. 새 Run 생성 (원하는 서식으로)
            val newRun = Run(
                text = text,
                format = desiredFormat
            )
            if (BuildConfig.DEBUG) {
                logger.debug("INSERT_TEXT", "Created new Run with text: '$text', format: $desiredFormat")
            }

            // 2.3. 새 Run을 적절한 위치에 삽입
            val insertIndex = if (runOffset >= currentRun.text.length) {
                // 끝에 삽입: 현재 Run 다음
                paragraph.elements.indexOf(currentRun) + 1
            } else {
                // 시작이나 중간에 삽입: 현재 Run 위치
                paragraph.elements.indexOf(currentRun)
            }
            paragraph.addElement(newRun, insertIndex)
            if (BuildConfig.DEBUG) {
                logger.debug("INSERT_TEXT", "Inserted new Run at index $insertIndex")
            }

            // 2.4a. 빈 Run 정리 (서식 변경으로 인한 빈 Run 제거)
            if (currentRun.text.isEmpty()) {
                if (BuildConfig.DEBUG) {
                    logger.debug("INSERT_TEXT", "Removing empty currentRun after format change")
                }
                paragraph.removeElement(currentRun)
            }

            // 2.4b. 커서 이동 (단순! Paragraph offset만 변경)
            cursorPosition = cursorPosition.copy(
                offset = paragraphOffset + text.length
            )
            if (BuildConfig.DEBUG) {
                logger.debug("INSERT_TEXT", "Cursor moved to offset: ${cursorPosition.offset}")
            }
        } else {
            // 3. 서식이 같으면 기존 Run에 삽입
            if (BuildConfig.DEBUG) {
                logger.debug("INSERT_TEXT", "Format match. Inserting into current run at runOffset: $runOffset")
            }
            currentRun.insertText(runOffset, text)

            // 커서 위치 갱신 (단순! Paragraph offset만 변경)
            cursorPosition = cursorPosition.copy(
                offset = paragraphOffset + text.length
            )
        }

        // 4. 레이아웃 무효화
        layoutEngine.invalidate(paragraph)

        // 5. Run 자동 병합 (서식 최적화)
        mergeAdjacentRunsWithSameFormat(paragraph)

        // DOCUNOTE-90: 가설 C 검증 - paragraph.runs 상태 로그
        if (BuildConfig.DEBUG) {
            logger.debug("INSERT_TEXT", "[After insertText] paragraph.id=${paragraph.id}, runs=${paragraph.runs.map { it.text }}, runs.size=${paragraph.runs.size}")
        }

        // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
        bump()
    }

    override fun deleteText(direction: DeleteDirection) {
        when (direction) {
            DeleteDirection.BACKWARD -> deleteBackward()
            DeleteDirection.FORWARD -> deleteForward()
        }
        // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
        // (deleteBackward/deleteForward 가 분기별로 early return 가능하나, 여기서는 호출 자체를
        //  변경 의도로 간주하여 무조건 bump. 실제 변경이 없는 경계 케이스는 false-positive 1회로
        //  허용 가능 — Channel.CONFLATED + debounce 가 흡수)
        bump()
    }

    /**
     * Backspace 동작 (Paragraph 기반)
     *
     * Phase 1.5 변경:
     * - Paragraph offset 기반으로 동작
     * - Level 2 (Run 간 삭제) 로직 단순화
     *
     * 2단계 구조:
     * - Level 1: Paragraph 내부 삭제 (offset > 0)
     * - Level 2: Paragraph 간 병합 (offset == 0)
     */
    private fun deleteBackward() {
        if (cursorPosition.offset > 0) {
            // Level 1: Paragraph 내부 삭제 (단순!)
            val paragraph = cursorPosition.paragraph
            val deleteOffset = cursorPosition.offset - 1

            // Paragraph offset → Run 매핑 (내부 처리)
            val (targetRun, runOffset) = paragraph.mapToRun(deleteOffset)

            if (targetRun != null) {
                // Run에서 문자 삭제
                targetRun.deleteText(runOffset, runOffset + 1)

                // 빈 Run 제거
                if (targetRun.text.isEmpty()) {
                    paragraph.removeElement(targetRun)
                }

                // 커서 이동 (단순!)
                cursorPosition = cursorPosition.copy(offset = deleteOffset)
                layoutEngine.invalidate(paragraph)
            }
        } else {
            // Level 2: Paragraph 간 병합 (기존 로직 유지)
            val currentSection = cursorPosition.section
            val currentParagraph = cursorPosition.paragraph
            val paragraphIndex = currentSection.paragraphs.indexOf(currentParagraph)

            // 첫 번째 Paragraph이면 병합 불가
            if (paragraphIndex <= 0) return

            // 이전 Paragraph 가져오기
            val previousParagraph = currentSection.paragraphs[paragraphIndex - 1]

            // Run 병합 로직
            val previousLastRun = previousParagraph.runs.lastOrNull()
            val currentFirstRun = currentParagraph.runs.firstOrNull()

            if (BuildConfig.DEBUG) {
                logger.debug("BACKSPACE", ">>> RUN MERGE CHECK")
            }
            if (BuildConfig.DEBUG) {
                logger.debug("BACKSPACE", "Previous last run: '${previousLastRun?.text}', format=${previousLastRun?.format}")
            }
            if (BuildConfig.DEBUG) {
                logger.debug("BACKSPACE", "Current first run: '${currentFirstRun?.text}', format=${currentFirstRun?.format}")
            }

            // 같은 서식이면 Run 병합
            if (previousLastRun != null && currentFirstRun != null &&
                previousLastRun is Run && currentFirstRun is Run &&
                previousLastRun.format == currentFirstRun.format) {

                // 병합 지점 offset 계산 (병합 전 이전 Paragraph의 길이)
                val mergeOffset = previousParagraph.getTextLength()

                // Run 병합
                previousLastRun.insertText(previousLastRun.text.length, currentFirstRun.text)
                if (BuildConfig.DEBUG) {
                    logger.debug("BACKSPACE", ">>> RUNS MERGED: '${previousLastRun.text}'")
                }

                // 나머지 요소들 추가
                currentParagraph.elements.drop(1).forEach { element ->
                    previousParagraph.addElement(element)
                }

                // 커서 위치를 병합 지점으로 (단순! Run 추적 불필요)
                cursorPosition = CursorPosition(
                    section = currentSection,
                    paragraph = previousParagraph,
                    offset = mergeOffset
                )
            } else {
                // 서식이 다르면 단순 추가
                if (BuildConfig.DEBUG) {
                    logger.debug("BACKSPACE", ">>> RUNS NOT MERGED")
                }
                val mergeOffset = previousParagraph.getTextLength()

                currentParagraph.elements.forEach { element ->
                    previousParagraph.addElement(element)
                }

                cursorPosition = CursorPosition(
                    section = currentSection,
                    paragraph = previousParagraph,
                    offset = mergeOffset
                )
            }

            // 현재 Paragraph 제거
            currentSection.removeParagraphAt(paragraphIndex)
            layoutEngine.invalidate(previousParagraph)
        }
    }

    /**
     * Delete 키 동작 (Paragraph 기반)
     *
     * Phase 1.5 변경:
     * - Paragraph offset 기반으로 동작
     * - Level 2 (Run 간 삭제) 로직 단순화
     *
     * 2단계 구조:
     * - Level 1: Paragraph 내부 삭제 (offset < length)
     * - Level 2: Paragraph 간 병합 (offset == length)
     */
    private fun deleteForward() {
        val paragraph = cursorPosition.paragraph
        val paragraphOffset = cursorPosition.offset
        val maxOffset = paragraph.getTextLength()

        if (paragraphOffset < maxOffset) {
            // Level 1: Paragraph 내부 삭제 (단순!)

            // Paragraph offset → Run 매핑 (내부 처리)
            val (targetRun, runOffset) = paragraph.mapToRun(paragraphOffset)

            if (targetRun != null) {
                // Run에서 문자 삭제
                targetRun.deleteText(runOffset, runOffset + 1)

                // 빈 Run 제거
                if (targetRun.text.isEmpty()) {
                    paragraph.removeElement(targetRun)
                }

                // 커서는 현재 위치 유지
                layoutEngine.invalidate(paragraph)
            }
        } else {
            // Level 2: Paragraph 간 병합 (기존 로직 유지)
            val currentSection = cursorPosition.section
            val paragraphIndex = currentSection.paragraphs.indexOf(paragraph)

            if (BuildConfig.DEBUG) {
                logger.debug("DELETE_FWD", "=== DELETE FORWARD (PARAGRAPH MERGE) START ===")
            }

            // 마지막 Paragraph이면 병합 불가
            if (paragraphIndex >= currentSection.paragraphs.size - 1) {
                if (BuildConfig.DEBUG) {
                    logger.debug("DELETE_FWD", ">>> MERGE ABORT: Last paragraph")
                }
                return
            }

            // 다음 Paragraph 가져오기
            val nextParagraph = currentSection.paragraphs[paragraphIndex + 1]

            // 현재 Paragraph가 빈 경우 처리
            val allRunsEmpty = paragraph.elements.filterIsInstance<Run>().all { it.text.isEmpty() }

            if (allRunsEmpty) {
                // 빈 Paragraph 삭제
                if (BuildConfig.DEBUG) {
                    logger.debug("DELETE_FWD", ">>> EMPTY PARAGRAPH DELETE")
                }
                currentSection.removeParagraphAt(paragraphIndex)

                val newCurrentParagraph = currentSection.paragraphs[paragraphIndex]
                cursorPosition = CursorPosition(
                    section = currentSection,
                    paragraph = newCurrentParagraph,
                    offset = 0
                )
                layoutEngine.invalidate(newCurrentParagraph)
            } else {
                // 비어있지 않은 Paragraph: 다음 Paragraph와 병합
                if (BuildConfig.DEBUG) {
                    logger.debug("DELETE_FWD", ">>> PARAGRAPH MERGE")
                }

                // Run 병합 로직
                val currentLastRun = paragraph.runs.lastOrNull()
                val nextFirstRun = nextParagraph.runs.firstOrNull()

                // 같은 서식이면 Run 병합
                if (currentLastRun != null && nextFirstRun != null &&
                    currentLastRun is Run && nextFirstRun is Run &&
                    currentLastRun.format == nextFirstRun.format) {

                    // Run 병합
                    currentLastRun.insertText(currentLastRun.text.length, nextFirstRun.text)
                    if (BuildConfig.DEBUG) {
                        logger.debug("DELETE_FWD", ">>> RUNS MERGED: '${currentLastRun.text}'")
                    }

                    // 나머지 요소들 추가
                    nextParagraph.elements.drop(1).forEach { element ->
                        if (element is Run && element.text.isNotEmpty()) {
                            paragraph.addElement(element)
                        }
                    }
                } else {
                    // 서식이 다르면 단순 추가
                    if (BuildConfig.DEBUG) {
                        logger.debug("DELETE_FWD", ">>> RUNS NOT MERGED")
                    }
                    nextParagraph.elements.forEach { element ->
                        if (element is Run && element.text.isNotEmpty()) {
                            paragraph.addElement(element)
                        }
                    }
                }

                // 다음 Paragraph 제거
                currentSection.removeParagraphAt(paragraphIndex + 1)

                // 커서 위치 유지
                layoutEngine.invalidate(paragraph)
            }

            if (BuildConfig.DEBUG) {
                logger.debug("DELETE_FWD", "=== DELETE FORWARD (PARAGRAPH MERGE) END ===")
            }
        }
    }

    /**
     * Platform-independent key event handler.
     *
     * This method now accepts [KeyInput] instead of Android's [KeyEvent].keyCode.
     * The conversion from Android KeyEvent to domain KeyInput is done in the presentation layer.
     *
     * @param keyInput Domain-level key input (no Android Framework dependencies)
     * @return true if the event was handled, false otherwise
     */
    override fun handleKeyInput(keyInput: KeyInput): Boolean {
        return when (keyInput.keyCode) {
            KeyCode.ENTER -> {
                createNewParagraph()
                true
            }
            KeyCode.BACKSPACE -> {
                deleteText(DeleteDirection.BACKWARD)
                true
            }
            KeyCode.DELETE -> {
                deleteText(DeleteDirection.FORWARD)
                true
            }
            KeyCode.ARROW_LEFT -> {
                moveCursor(CursorDirection.LEFT)
                true
            }
            KeyCode.ARROW_RIGHT -> {
                moveCursor(CursorDirection.RIGHT)
                true
            }
            // MVP: UP/DOWN are implemented in Phase 2
            KeyCode.ARROW_UP, KeyCode.ARROW_DOWN -> false
            KeyCode.TAB, KeyCode.ESCAPE, KeyCode.SPACE, KeyCode.UNKNOWN -> false
        }
    }

    /**
     * Legacy method for backward compatibility.
     * Delegates to handleKeyInput by converting the key code.
     *
     * @deprecated Use [handleKeyInput] instead
     */
    @Deprecated(
        "Use handleKeyInput(KeyInput) instead",
        ReplaceWith("handleKeyInput(KeyInput(keyCode = KeyCode.UNKNOWN))")
    )
    override fun handleKeyEvent(keyCode: Int): Boolean {
        return false  // No direct mapping from Android keyCode to domain KeyCode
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
     * 커서 왼쪽 이동 (Paragraph 기반)
     *
     * Phase 1.5 변경:
     * - Level 2 (Run 간 이동) 로직 완전 제거
     * - Paragraph offset 기반으로 단순화
     * - Run 경계가 완전히 투명해짐
     *
     * 2단계 구조:
     * - Level 1: Paragraph 내부 이동 (offset > 0)
     * - Level 2: Paragraph 간 이동 (offset == 0)
     *
     * 코드 감소: 38줄 → 18줄 (52% 감소)
     */
    private fun moveCursorLeft() {
        if (cursorPosition.offset > 0) {
            // Level 1: Paragraph 내부 이동 (단순!)
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset - 1
            )
        } else {
            // Level 2: Paragraph 간 이동 (Run 경계 처리 불필요!)
            val section = cursorPosition.section
            val paragraphIndex = section.paragraphs.indexOf(cursorPosition.paragraph)

            if (paragraphIndex > 0) {
                val prevParagraph = section.paragraphs[paragraphIndex - 1]
                cursorPosition = CursorPosition(
                    section = section,
                    paragraph = prevParagraph,
                    offset = prevParagraph.getTextLength()  // Paragraph 끝으로
                )
            }
            // else: 문서 시작점 - 이동 불가
        }
    }

    /**
     * 커서 오른쪽 이동 (Paragraph 기반)
     *
     * Phase 1.5 변경:
     * - Level 2 (Run 간 이동) 로직 완전 제거
     * - Paragraph offset 기반으로 단순화
     * - Run 경계가 완전히 투명해짐
     *
     * 2단계 구조:
     * - Level 1: Paragraph 내부 이동 (offset < length)
     * - Level 2: Paragraph 간 이동 (offset == length)
     *
     * 코드 감소: 43줄 → 20줄 (53% 감소)
     */
    private fun moveCursorRight() {
        val maxOffset = cursorPosition.paragraph.getTextLength()

        if (cursorPosition.offset < maxOffset) {
            // Level 1: Paragraph 내부 이동 (단순!)
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset + 1
            )
        } else {
            // Level 2: Paragraph 간 이동 (Run 경계 처리 불필요!)
            val section = cursorPosition.section
            val paragraphIndex = section.paragraphs.indexOf(cursorPosition.paragraph)

            if (paragraphIndex < section.paragraphs.size - 1) {
                val nextParagraph = section.paragraphs[paragraphIndex + 1]
                cursorPosition = CursorPosition(
                    section = section,
                    paragraph = nextParagraph,
                    offset = 0  // Paragraph 시작으로
                )
            }
            // else: 문서 끝점 - 이동 불가
        }
    }

    override fun setCursorPosition(position: DocumentPosition) {
        // PositionCalculator.hitTest() 결과를 커서 위치로 설정
        // Phase 1.5: DocumentPosition (Run 기반) → CursorPosition (Paragraph 기반) 변환
        val paragraphOffset = if (position.run != null) {
            position.paragraph.mapFromRun(position.run, position.offset)
        } else {
            0
        }

        cursorPosition = CursorPosition(
            section = position.section,
            paragraph = position.paragraph,
            offset = paragraphOffset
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

        // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
        // (currentFormat 만 변경되어도 사용자가 "다음 입력 서식을 바꿈"을 인지한 것으로 간주.
        //  실제 Document mutation 은 다음 insertText 에서 발생하나, 사용자 의도 시그널은 본 시점에 발생)
        bump()
    }

    override fun applyAlignment(alignment: TextAlignment) {
        // 현재 Paragraph의 정렬 변경
        val currentParagraph = cursorPosition.paragraph

        currentParagraph.format = currentParagraph.format.copy(
            alignment = alignment
        )

        // 레이아웃 무효화
        layoutEngine.invalidate(currentParagraph)

        // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
        bump()
    }

    override fun createNewParagraph() {
        val currentParagraph = cursorPosition.paragraph
        val currentSection = cursorPosition.section
        val paragraphOffset = cursorPosition.offset

        // 1. Paragraph offset → Run 매핑
        val (currentRun, runOffset) = currentParagraph.mapToRun(paragraphOffset)
        val targetRun = currentRun ?: getCurrentRun()

        // 2. 현재 Run을 runOffset 위치에서 분할
        val (leftRun, rightRun) = when {
            runOffset > 0 && runOffset < targetRun.text.length -> {
                // 중간에서 분할
                val left = Run(
                    text = targetRun.text.substring(0, runOffset),
                    format = targetRun.format.copy()
                )
                val right = Run(
                    text = targetRun.text.substring(runOffset),
                    format = targetRun.format.copy()
                )
                Pair(left, right)
            }
            runOffset == 0 -> {
                // 시작점: 빈 왼쪽, 전체 오른쪽
                Pair(Run(text = "", format = targetRun.format.copy()), targetRun)
            }
            else -> {
                // 끝점: 전체 왼쪽, 빈 오른쪽
                Pair(targetRun, Run(text = "", format = targetRun.format.copy()))
            }
        }

        // 3. 새 Paragraph 생성 (서식 상속)
        val newParagraph = Paragraph(
            format = currentParagraph.format.copy()
        )
        newParagraph.addElement(rightRun)

        // 4. 현재 Paragraph를 leftRun으로 업데이트
        currentParagraph.removeElement(targetRun)
        currentParagraph.addElement(leftRun)

        // 5. Section에 새 Paragraph 추가
        val currentIndex = currentSection.paragraphs.indexOf(currentParagraph)
        currentSection.addParagraph(newParagraph, currentIndex + 1)

        // 6. 커서를 새 Paragraph 시작으로 이동 (단순!)
        cursorPosition = CursorPosition(
            section = currentSection,
            paragraph = newParagraph,
            offset = 0
        )

        // 7. 레이아웃 무효화 (두 Paragraph 모두)
        layoutEngine.invalidate(currentParagraph)
        layoutEngine.invalidate(newParagraph)

        // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
        bump()
    }

    override fun insertPageBreak() {
        val currentSection = cursorPosition.section
        val currentParagraph = cursorPosition.paragraph
        val paragraphOffset = cursorPosition.offset

        // === E5: 빈 문서 (단일 빈 Paragraph) ===
        if (currentSection.paragraphs.size == 1 && currentParagraph.isEmpty()) {
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "insertPageBreak() ignored: empty document")
            }
            return
        }

        // === E2: 커서가 Paragraph 맨 앞 ===
        if (paragraphOffset == 0) {
            // 분할 없이 현재 Paragraph에 pageBreakBefore 설정
            currentParagraph.format = currentParagraph.format.copy(pageBreakBefore = true)
            layoutEngine.invalidate(currentParagraph)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "insertPageBreak() toggled current paragraph (offset=0)")
            }
            // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
            bump()
            return
        }

        // === E1, E3: Paragraph 분할 후 새 Paragraph에 pageBreakBefore 설정 ===
        // createNewParagraph()는 다음을 수행한다:
        //  1. 현재 Paragraph를 커서 위치에서 분할
        //  2. 새 Paragraph 생성 (format 복사)
        //  3. Section에 삽입
        //  4. 커서를 새 Paragraph 시작으로 이동
        //  5. 양쪽 Paragraph invalidate
        //  6. bump (DOCUNOTE-138)
        createNewParagraph()

        // createNewParagraph 후 cursorPosition은 이미 새 Paragraph의 시작을 가리킴
        val newParagraph = cursorPosition.paragraph
        newParagraph.format = newParagraph.format.copy(pageBreakBefore = true)
        layoutEngine.invalidate(newParagraph)

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "insertPageBreak() split paragraph and set pageBreakBefore=true")
        }

        // DOCUNOTE-138: pageBreakBefore 추가 변경에 대한 두 번째 bump.
        // createNewParagraph 의 bump 와 합산 1 mutation 으로 보면 2회 bump 이지만
        // Channel.CONFLATED + debounce 가 흡수하므로 false-positive 영향 없음.
        bump()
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

        // 첫 Section의 첫 Paragraph으로 커서 이동 (Phase 1.5: Paragraph 기반)
        val firstSection = document.sections.firstOrNull()
            ?: throw IllegalStateException("Document has no sections")
        val firstParagraph = firstSection.paragraphs.firstOrNull()
            ?: throw IllegalStateException("Section has no paragraphs")

        cursorPosition = CursorPosition(
            section = firstSection,
            paragraph = firstParagraph,
            offset = 0  // Paragraph 시작
        )

        // DOCUNOTE-138: load 직후 자동 저장 회피 — documentVersion 0L 초기화.
        // EditorScreenHost 가 documentVersion.drop(1) 으로 0 을 무시하므로 본 reset 만으로 충분.
        _documentVersion.value = 0L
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

        if (BuildConfig.DEBUG) {
            logger.debug("RUN_MERGE", ">>> RUN MERGE START: ${runs.size} runs")
        }

        while (i < runs.size - 1) {
            val currentRun = runs[i]
            val nextRun = runs[i + 1]

            if (BuildConfig.DEBUG) {
                logger.debug("RUN_MERGE", "Comparing Run[$i] (text='${currentRun.text}', format=${currentRun.format}) with Run[${i+1}] (text='${nextRun.text}', format=${nextRun.format})")
            }

            // 서식이 같으면 병합
            if (currentRun.format == nextRun.format) {
                if (BuildConfig.DEBUG) {
                    logger.debug("RUN_MERGE", "  ✓ Formats match! Merging...")
                }

                // 병합 전 텍스트 길이 기록
                val beforeLength = currentRun.text.length

                // Run 병합: currentRun에 nextRun의 텍스트 추가
                currentRun.mergeWith(nextRun)

                // Paragraph에서 nextRun 제거
                paragraph.removeElement(nextRun)

                // runs 리스트에서도 제거 (로컬 복사본)
                runs.removeAt(i + 1)

                mergeCount++
                if (BuildConfig.DEBUG) {
                    logger.debug("RUN_MERGE", "  Merged: '${currentRun.text}' (length: $beforeLength → ${currentRun.text.length})")
                }
                if (BuildConfig.DEBUG) {
                    logger.debug("RUN_MERGE", "  Remaining runs: ${runs.size}")
                }

                // i는 증가시키지 않음 (같은 위치에서 다음 Run과도 비교)
            } else {
                if (BuildConfig.DEBUG) {
                    logger.debug("RUN_MERGE", "  ✗ Formats differ. Moving to next pair.")
                }
                i++
            }
        }

        if (BuildConfig.DEBUG) {
            logger.debug("RUN_MERGE", ">>> RUN MERGE END: ${runs.size} runs (merged $mergeCount times)")
        }
    }

    /**
     * 현재 커서 위치의 Paragraph 반환
     */
    private fun getCurrentParagraph(): Paragraph {
        return cursorPosition.paragraph
    }

    /**
     * 현재 커서 위치의 Run 반환 (Paragraph 기반)
     *
     * Phase 1.5 변경:
     * - mapToRun()을 사용하여 Run 찾기
     * - Run이 없으면 새로 생성
     *
     * @return Run 객체 (항상 non-null)
     */
    private fun getCurrentRun(): Run {
        val paragraph = cursorPosition.paragraph
        val paragraphOffset = cursorPosition.offset

        // Paragraph offset → Run 매핑
        val (targetRun, _) = paragraph.mapToRun(paragraphOffset)

        // Run이 있으면 반환
        if (targetRun != null) {
            return targetRun
        }

        // Run이 없으면 새로 생성 (빈 Paragraph)
        val newRun = Run(
            text = "",
            format = currentFormat.toTextFormat()
        )
        paragraph.addElement(newRun)

        // 커서 위치는 유지 (offset 기준)
        return newRun
    }

    // --- Phase 2: Selection Operations ---

    /**
     * 선택 영역 삭제 (Phase 2)
     *
     * Paragraph offset 기반으로 지정된 범위의 텍스트를 삭제합니다.
     * Run 분할 및 병합이 자동으로 처리됩니다.
     *
     * 알고리즘:
     * 1. Paragraph offset → (Run, Run offset) 매핑
     * 2. Run 분할 (필요 시)
     * 3. 범위 내 Run 삭제 또는 부분 텍스트 삭제
     * 4. Run 병합 (서식 동일 시)
     *
     * @param paragraph 대상 Paragraph
     * @param startOffset 시작 offset (0-based, inclusive)
     * @param endOffset 종료 offset (0-based, exclusive)
     */
    override fun deleteRange(paragraph: Paragraph, startOffset: Int, endOffset: Int) {
        require(startOffset >= 0 && endOffset <= paragraph.getTextLength()) {
            "Invalid range: [$startOffset, $endOffset) for paragraph length ${paragraph.getTextLength()}"
        }
        require(startOffset < endOffset) {
            "startOffset ($startOffset) must be < endOffset ($endOffset)"
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "deleteRange() - paragraph=${paragraph.id}, [$startOffset, $endOffset)")
        }

        // 1. Paragraph offset → Run 매핑
        val (startRun, startRunOffset) = paragraph.mapToRun(startOffset)
        val (endRun, endRunOffset) = paragraph.mapToRun(endOffset)

        if (startRun == null || endRun == null) {
            logger.warning(TAG, "Invalid range: Run not found")
            return
        }

        // 2. 같은 Run 내 삭제
        if (startRun == endRun) {
            startRun.deleteText(startRunOffset, endRunOffset)

            // 빈 Run 제거
            if (startRun.text.isEmpty()) {
                paragraph.removeElement(startRun)
            }

            layoutEngine.invalidate(paragraph)
            // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
            bump()
            return
        }

        // 3. 멀티 Run 삭제
        val runs = paragraph.runs.toList()  // 복사본으로 순회
        var inDeleteRange = false
        var deleteStarted = false

        for (run in runs) {
            when {
                run == startRun -> {
                    // 시작 Run: startRunOffset부터 끝까지 삭제
                    run.deleteText(startRunOffset, run.text.length)
                    inDeleteRange = true
                    deleteStarted = true

                    // 빈 Run 제거
                    if (run.text.isEmpty()) {
                        paragraph.removeElement(run)
                    }
                }
                run == endRun -> {
                    // 종료 Run: 처음부터 endRunOffset까지 삭제
                    run.deleteText(0, endRunOffset)
                    inDeleteRange = false

                    // 빈 Run 제거
                    if (run.text.isEmpty()) {
                        paragraph.removeElement(run)
                    }

                    break  // 종료
                }
                inDeleteRange && deleteStarted -> {
                    // 중간 Run: 전체 삭제
                    paragraph.removeElement(run)
                }
            }
        }

        // 4. Run 병합 (서식 동일 시)
        mergeAdjacentRunsWithSameFormat(paragraph)

        layoutEngine.invalidate(paragraph)

        // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
        bump()
    }

    /**
     * 선택 영역에 서식 적용 (Phase 2)
     *
     * Paragraph offset 기반으로 지정된 범위에 서식을 적용합니다.
     * Run 분할 및 병합이 자동으로 처리됩니다.
     *
     * 알고리즘:
     * 1. Paragraph offset → (Run, Run offset) 매핑
     * 2. Run 분할 (시작/종료 경계)
     * 3. 범위 내 Run에 서식 적용
     * 4. Run 병합 (서식 동일 시)
     *
     * @param paragraph 대상 Paragraph
     * @param startOffset 시작 offset (0-based, inclusive)
     * @param endOffset 종료 offset (0-based, exclusive)
     * @param format 적용할 서식
     */
    override fun applyFormatToRange(
        paragraph: Paragraph,
        startOffset: Int,
        endOffset: Int,
        format: com.starpiece.docunote.domain.document.model.TextFormat
    ) {
        require(startOffset >= 0 && endOffset <= paragraph.getTextLength()) {
            "Invalid range: [$startOffset, $endOffset) for paragraph length ${paragraph.getTextLength()}"
        }
        require(startOffset < endOffset) {
            "startOffset ($startOffset) must be < endOffset ($endOffset)"
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "applyFormatToRange() - paragraph=${paragraph.id}, [$startOffset, $endOffset), format=$format")
        }

        // 1. Paragraph offset → Run 매핑
        val (startRun, startRunOffset) = paragraph.mapToRun(startOffset)
        val (endRun, endRunOffset) = paragraph.mapToRun(endOffset)

        if (startRun == null || endRun == null) {
            logger.warning(TAG, "Invalid range: Run not found")
            return
        }

        // 2. 같은 Run 내 서식 적용
        if (startRun == endRun) {
            // 전체 Run에 적용
            if (startRunOffset == 0 && endRunOffset == startRun.text.length) {
                startRun.format = format
            } else {
                // Run 분할 필요
                splitRunAndApplyFormat(paragraph, startRun, startRunOffset, endRunOffset, format)
            }

            layoutEngine.invalidate(paragraph)
            // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
            bump()
            return
        }

        // 3. 멀티 Run 서식 적용
        // 시작 Run 분할
        if (startRunOffset > 0) {
            val splitRun = startRun.split(startRunOffset)
            val startRunIndex = paragraph.runs.indexOf(startRun)
            paragraph.addElement(splitRun, startRunIndex + 1)
            splitRun.format = format
        } else {
            startRun.format = format
        }

        // 종료 Run 분할
        if (endRunOffset < endRun.text.length && endRunOffset > 0) {
            val splitRun = endRun.split(endRunOffset)
            val endRunIndex = paragraph.runs.indexOf(endRun)
            paragraph.addElement(splitRun, endRunIndex + 1)
            endRun.format = format
        } else if (endRunOffset == endRun.text.length) {
            endRun.format = format
        }

        // 중간 Run들에 서식 적용
        val runs = paragraph.runs.toList()
        var inFormatRange = false
        var formatStarted = false

        for (run in runs) {
            when {
                run == startRun -> {
                    inFormatRange = true
                    formatStarted = true
                }
                run == endRun -> {
                    break  // 종료
                }
                inFormatRange && formatStarted -> {
                    run.format = format
                }
            }
        }

        // 4. Run 병합 (서식 동일 시)
        mergeAdjacentRunsWithSameFormat(paragraph)

        layoutEngine.invalidate(paragraph)

        // DOCUNOTE-138: documentVersion 증가 → 자동 저장 트리거
        bump()
    }

    /**
     * Run 분할 후 서식 적용
     *
     * Run 내 일부 범위에만 서식을 적용하기 위해 Run을 분할합니다.
     *
     * @param paragraph 대상 Paragraph
     * @param run 대상 Run
     * @param startOffset Run 내 시작 offset
     * @param endOffset Run 내 종료 offset
     * @param format 적용할 서식
     */
    private fun splitRunAndApplyFormat(
        paragraph: Paragraph,
        run: Run,
        startOffset: Int,
        endOffset: Int,
        format: com.starpiece.docunote.domain.document.model.TextFormat
    ) {
        val runIndex = paragraph.runs.indexOf(run)

        // 앞부분 Run (기존 서식 유지)
        if (startOffset > 0) {
            val beforeRun = Run(
                text = run.text.substring(0, startOffset),
                format = run.format.copy()
            )
            paragraph.addElement(beforeRun, runIndex)
        }

        // 중간 Run (새 서식 적용)
        val middleRun = Run(
            text = run.text.substring(startOffset, endOffset),
            format = format
        )
        val middleIndex = if (startOffset > 0) runIndex + 1 else runIndex
        paragraph.addElement(middleRun, middleIndex)

        // 뒷부분 Run (기존 서식 유지)
        if (endOffset < run.text.length) {
            val afterRun = Run(
                text = run.text.substring(endOffset),
                format = run.format.copy()
            )
            val afterIndex = if (startOffset > 0) runIndex + 2 else runIndex + 1
            paragraph.addElement(afterRun, afterIndex)
        }

        // 원본 Run 제거
        paragraph.removeElement(run)
    }

    companion object {
        private const val TAG = "TextEditorEngine"
    }
}
