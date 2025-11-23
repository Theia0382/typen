package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat

/**
 * 텍스트 서식 적용기
 *
 * Run 및 Paragraph의 서식을 변경하는 유틸리티 클래스입니다.
 * TextEditorEngine에서 서식 관련 작업을 위임받아 처리합니다.
 *
 * MVP Phase 1:
 * - Run 서식 적용 (Bold, Italic, FontSize)
 * - Paragraph 정렬 변경
 *
 * Phase 2 추가:
 * - Run 자동 분할 (서식이 다른 부분)
 * - 선택 영역에 서식 일괄 적용
 * - 고급 단락 서식 (줄 간격, 들여쓰기)
 *
 * Phase 3 추가:
 * - 글머리 기호, 번호 매기기
 * - 스타일 적용 (제목1, 제목2, 본문 등)
 *
 * 사용 예시:
 * ```kotlin
 * val formatter = TextFormatter()
 *
 * // Run 서식 변경
 * formatter.applyRunFormat(run, SimpleTextFormat(isBold = true))
 *
 * // Paragraph 정렬 변경
 * formatter.applyParagraphAlignment(paragraph, TextAlignment.CENTER)
 * ```
 */
class TextFormatter {

    /**
     * Run 서식 적용
     *
     * MVP Phase 1: 단순히 Run의 TextFormat을 변경
     * Phase 2: Run 분할 고려 (서식이 다른 부분 자동 분리)
     *
     * @param run 서식을 적용할 Run
     * @param format 적용할 서식
     */
    fun applyRunFormat(run: Run, format: SimpleTextFormat) {
        // SimpleTextFormat을 TextFormat으로 변환
        val textFormat = format.toTextFormat()

        // Run의 서식 변경
        run.format = textFormat
    }

    /**
     * 여러 Run에 서식 일괄 적용
     *
     * Phase 2: 선택 영역의 모든 Run에 서식 적용
     *
     * @param runs 서식을 적용할 Run 목록
     * @param format 적용할 서식
     */
    fun applyRunFormatBatch(runs: List<Run>, format: SimpleTextFormat) {
        val textFormat = format.toTextFormat()
        runs.forEach { run ->
            run.format = textFormat
        }
    }

    /**
     * Paragraph 정렬 변경
     *
     * @param paragraph 정렬을 변경할 Paragraph
     * @param alignment 새 정렬 방식
     */
    fun applyParagraphAlignment(paragraph: Paragraph, alignment: TextAlignment) {
        paragraph.format = paragraph.format.copy(
            alignment = alignment
        )
    }

    /**
     * 여러 Paragraph에 정렬 일괄 적용
     *
     * Phase 2: 선택 영역의 모든 Paragraph에 정렬 적용
     *
     * @param paragraphs 정렬을 변경할 Paragraph 목록
     * @param alignment 새 정렬 방식
     */
    fun applyParagraphAlignmentBatch(paragraphs: List<Paragraph>, alignment: TextAlignment) {
        paragraphs.forEach { paragraph ->
            paragraph.format = paragraph.format.copy(
                alignment = alignment
            )
        }
    }

    /**
     * Run 서식 토글
     *
     * 현재 Run의 서식을 토글합니다.
     * 예: Bold가 켜져 있으면 끄고, 꺼져 있으면 켭니다.
     *
     * MVP Phase 1: 기본 구현
     * Phase 2: 선택 영역 고려
     *
     * @param run 토글할 Run
     * @param formatType 토글할 서식 타입
     */
    fun toggleRunFormat(run: Run, formatType: FormatType) {
        when (formatType) {
            FormatType.BOLD -> {
                run.format = run.format.copy(bold = !run.format.bold)
            }
            FormatType.ITALIC -> {
                run.format = run.format.copy(italic = !run.format.italic)
            }
            FormatType.UNDERLINE -> {
                run.format = run.format.copy(underline = !run.format.underline)
            }
            FormatType.STRIKETHROUGH -> {
                run.format = run.format.copy(strikethrough = !run.format.strikethrough)
            }
        }
    }

    /**
     * Run 서식 확인
     *
     * 특정 서식이 적용되어 있는지 확인합니다.
     *
     * @param run 확인할 Run
     * @param formatType 확인할 서식 타입
     * @return 서식이 적용되어 있으면 true
     */
    fun hasFormat(run: Run, formatType: FormatType): Boolean {
        return when (formatType) {
            FormatType.BOLD -> run.format.bold
            FormatType.ITALIC -> run.format.italic
            FormatType.UNDERLINE -> run.format.underline
            FormatType.STRIKETHROUGH -> run.format.strikethrough
        }
    }

    /**
     * Run 병합 가능 여부 확인
     *
     * 두 Run이 동일한 서식을 가지면 병합 가능합니다.
     *
     * @param run1 첫 번째 Run
     * @param run2 두 번째 Run
     * @return 병합 가능하면 true
     */
    fun canMergeRuns(run1: Run, run2: Run): Boolean {
        return run1.format == run2.format
    }

    /**
     * Run 병합
     *
     * 동일한 서식을 가진 두 Run을 하나로 병합합니다.
     * run1에 run2의 텍스트를 추가합니다.
     *
     * Phase 2: 편집 후 인접한 Run 자동 병합에 사용
     *
     * @param run1 병합 대상 Run (텍스트가 추가됨)
     * @param run2 병합할 Run (제거 예정)
     * @return 병합 성공 여부
     */
    fun mergeRuns(run1: Run, run2: Run): Boolean {
        if (!canMergeRuns(run1, run2)) {
            return false
        }

        run1.mergeWith(run2)
        return true
    }

    /**
     * Run 분할
     *
     * Run을 지정된 위치에서 두 개로 분할합니다.
     * 서식이 다른 텍스트를 삽입할 때 사용합니다.
     *
     * Phase 2: 서식 변경 시 자동 분할에 사용
     *
     * @param run 분할할 Run
     * @param offset 분할 위치 (0-based)
     * @return 분할된 두 Run의 Pair (left, right)
     */
    fun splitRun(run: Run, offset: Int): Pair<Run, Run>? {
        if (offset <= 0 || offset >= run.text.length) {
            return null
        }

        val rightRun = run.split(offset)
        return Pair(run, rightRun)
    }

    /**
     * 서식 타입 열거형
     *
     * 토글 가능한 서식 타입을 정의합니다.
     */
    enum class FormatType {
        BOLD,
        ITALIC,
        UNDERLINE,
        STRIKETHROUGH
    }
}
