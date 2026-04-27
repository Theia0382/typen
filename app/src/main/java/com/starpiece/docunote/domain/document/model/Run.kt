package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.util.UUID

/**
 * Run 엔티티 (텍스트 조각 + 서식)
 *
 * Run은 동일한 서식을 가진 텍스트 조각을 표현합니다.
 * Paragraph는 여러 Run을 포함하며, 각 Run은 독립적인 서식을 가집니다.
 *
 * MVP Phase 1 기능:
 * - 기본 텍스트 서식 (굵게, 기울임, 폰트, 크기, 색상)
 * - 텍스트 삽입/삭제
 * - Run 분할/병합 (서식 변경 시 사용)
 *
 * Phase 2 추가:
 * - 고급 서식 (취소선, 위첨자/아래첨자)
 * - .docx w:r (Run) 완전 호환
 *
 * 사용 예시:
 * ```kotlin
 * val run = Run(text = "Hello, World!", format = TextFormat(bold = true))
 * run.insertText(5, ", Beautiful") // "Hello, Beautiful, World!"
 * val newRun = run.split(5) // "Hello" / ", Beautiful, World!"
 * ```
 *
 * @property id 고유 ID (UUID)
 * @property text 텍스트 내용
 * @property format 텍스트 서식
 *
 * @see TextFormat
 * @see ParagraphElement
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.run">Office Open XML w:r</a>
 */
@Serializable
@SerialName("run")
data class Run(
    override val id: String = UUID.randomUUID().toString(),
    var text: String = "",
    var format: TextFormat = TextFormat()
) : ParagraphElement {

    /**
     * 부모 Paragraph 참조
     *
     * 양방향 참조를 위한 속성입니다.
     * Serialization에서 제외하여 순환 참조를 방지합니다.
     *
     * MVP 간소화: null 허용, Phase 2에서 강제 참조로 변경 고려
     */
    @Transient
    var parentParagraph: Paragraph? = null

    /**
     * 텍스트 삽입
     *
     * 지정된 위치에 텍스트를 삽입합니다.
     * 0-based 인덱스를 사용합니다.
     *
     * @param offset 삽입 위치 (0 ~ text.length)
     * @param newText 삽입할 텍스트
     * @throws IllegalArgumentException offset이 범위를 벗어나는 경우
     *
     * 예시:
     * ```kotlin
     * val run = Run(text = "Hello World")
     * run.insertText(5, ", Beautiful") // "Hello, Beautiful World"
     * ```
     */
    fun insertText(offset: Int, newText: String) {
        require(offset in 0..text.length) {
            "Invalid offset: $offset. Must be in range [0, ${text.length}]"
        }
        text = text.substring(0, offset) + newText + text.substring(offset)
    }

    /**
     * 텍스트 삭제
     *
     * 지정된 범위의 텍스트를 삭제합니다.
     *
     * @param start 시작 위치 (inclusive, 0-based)
     * @param end 종료 위치 (exclusive, 0-based)
     * @throws IllegalArgumentException 범위가 유효하지 않은 경우
     *
     * 예시:
     * ```kotlin
     * val run = Run(text = "Hello, Beautiful World")
     * run.deleteText(5, 17) // "Hello World" (", Beautiful" 삭제)
     * ```
     */
    fun deleteText(start: Int, end: Int) {
        require(start >= 0 && end <= text.length && start < end) {
            "Invalid range: start=$start, end=$end. Must satisfy 0 <= start < end <= ${text.length}"
        }
        text = text.removeRange(start, end)
    }

    /**
     * Run 분할
     *
     * 현재 Run을 지정된 위치에서 두 개로 분할합니다.
     * 원본 Run은 앞부분을 유지하고, 새 Run은 뒷부분을 포함합니다.
     * 서식은 복사됩니다.
     *
     * 용도: 텍스트 중간에 다른 서식을 적용할 때 사용
     *
     * @param offset 분할 위치 (1 ~ text.length - 1)
     * @return 분할된 뒷부분 Run (새 객체)
     * @throws IllegalArgumentException offset이 범위를 벗어나는 경우
     *
     * 예시:
     * ```kotlin
     * val run1 = Run(text = "HelloWorld", format = TextFormat(bold = true))
     * val run2 = run1.split(5)
     * // run1: text="Hello", format=TextFormat(bold=true)
     * // run2: text="World", format=TextFormat(bold=true)
     * ```
     */
    fun split(offset: Int): Run {
        require(offset in 1 until text.length) {
            "Invalid split offset: $offset. Must be in range [1, ${text.length - 1}]"
        }

        val newRun = Run(
            text = text.substring(offset),
            format = format.copy() // 서식 복사
        )
        text = text.substring(0, offset)

        return newRun
    }

    /**
     * 다른 Run과 병합 가능 여부 확인
     *
     * 동일한 서식을 가진 Run만 병합 가능합니다.
     *
     * @param other 병합 대상 Run
     * @return 병합 가능하면 true
     */
    fun canMergeWith(other: Run): Boolean {
        return format == other.format
    }

    /**
     * 다른 Run과 병합
     *
     * 동일한 서식을 가진 Run을 현재 Run 뒤에 병합합니다.
     * 텍스트만 연결되며, 서식은 변경되지 않습니다.
     *
     * @param other 병합할 Run
     * @throws IllegalArgumentException 서식이 다른 경우
     *
     * 예시:
     * ```kotlin
     * val run1 = Run(text = "Hello", format = TextFormat(bold = true))
     * val run2 = Run(text = " World", format = TextFormat(bold = true))
     * run1.mergeWith(run2) // run1.text = "Hello World"
     * ```
     */
    fun mergeWith(other: Run) {
        require(canMergeWith(other)) {
            "Cannot merge runs with different formats. This: $format, Other: ${other.format}"
        }
        text += other.text
    }

    /**
     * Run 검증
     *
     * MVP Phase 1에서는 Run은 항상 유효합니다.
     * 빈 텍스트도 허용됩니다 (문서 편집 중 임시 상태).
     *
     * Phase 2: 서식 유효성 검증 추가
     *
     * @return 항상 true (MVP)
     */
    override fun validate(): Boolean {
        // MVP: 빈 텍스트도 유효함 (편집 중 허용)
        return true
    }

    /**
     * 디버그용 문자열 표현
     *
     * 긴 텍스트는 20자로 제한하여 표시합니다.
     */
    override fun toString(): String {
        val displayText = if (text.length > 20) {
            text.take(20) + "..."
        } else {
            text
        }
        return "Run(id=$id, text='$displayText', format=$format)"
    }
}
