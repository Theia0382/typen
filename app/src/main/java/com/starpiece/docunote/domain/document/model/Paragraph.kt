package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.util.UUID

/**
 * Paragraph 엔티티 (단락)
 *
 * Paragraph는 문서의 단락을 표현하며, 여러 ParagraphElement를 포함합니다.
 * MVP Phase 1에서는 Run(텍스트) 요소만 포함합니다.
 *
 * MVP Phase 1 기능:
 * - Run 요소 관리 (추가, 삭제, 순서 변경)
 * - 기본 단락 서식 (정렬, 들여쓰기, 줄 간격)
 * - 전체 텍스트 추출
 *
 * Phase 2 추가:
 * - DrawingElement (손글씨, 도형) 지원
 * - 복잡한 단락 서식 (테두리, 음영, 탭)
 *
 * Phase 3 추가:
 * - MathElement, ImageElement 지원
 * - 번호 매기기/글머리 기호
 *
 * 사용 예시:
 * ```kotlin
 * val paragraph = Paragraph(format = ParagraphFormat(alignment = TextAlignment.CENTER))
 * val run1 = Run(text = "Hello", format = TextFormat(bold = true))
 * val run2 = Run(text = " World")
 * paragraph.addElement(run1)
 * paragraph.addElement(run2)
 * println(paragraph.getText()) // "Hello World"
 * ```
 *
 * @property id 고유 ID (UUID)
 * @property format 단락 서식
 *
 * @see ParagraphElement
 * @see Run
 * @see ParagraphFormat
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.paragraph">Office Open XML w:p</a>
 */
@Serializable
data class Paragraph(
    val id: String = UUID.randomUUID().toString(),
    var format: ParagraphFormat = ParagraphFormat(),
    private val _elements: MutableList<ParagraphElement> = mutableListOf()
) {
    /**
     * 부모 Section 참조
     *
     * 양방향 참조를 위한 속성입니다.
     * Serialization에서 제외하여 순환 참조를 방지합니다.
     */
    @Transient
    var parentSection: Section? = null

    /**
     * 읽기 전용 요소 목록
     *
     * 불변성 보장을 위해 복사본을 반환합니다.
     */
    val elements: List<ParagraphElement>
        get() = _elements.toList()

    /**
     * Run(텍스트) 목록만 필터링
     *
     * MVP Phase 1에서는 모든 요소가 Run이지만,
     * Phase 2+에서 DrawingElement 등이 추가되면 텍스트만 추출할 때 사용합니다.
     */
    val runs: List<Run>
        get() = _elements.filterIsInstance<Run>()

    /**
     * 요소 추가
     *
     * 지정된 위치에 요소를 추가하고 양방향 참조를 설정합니다.
     *
     * @param element 추가할 요소 (Run, DrawingElement 등)
     * @param index 삽입 위치 (기본값: 마지막)
     *
     * 예시:
     * ```kotlin
     * val paragraph = Paragraph()
     * paragraph.addElement(Run(text = "First"))
     * paragraph.addElement(Run(text = "Second"))
     * paragraph.addElement(Run(text = "Insert"), index = 1) // First, Insert, Second
     * ```
     */
    fun addElement(element: ParagraphElement, index: Int = _elements.size) {
        require(index in 0.._elements.size) {
            "Invalid index: $index. Must be in range [0, ${_elements.size}]"
        }
        _elements.add(index, element)

        // 양방향 참조 설정 (Run의 경우)
        if (element is Run) {
            element.parentParagraph = this
        }
    }

    /**
     * 요소 삭제
     *
     * 지정된 요소를 삭제하고 양방향 참조를 해제합니다.
     *
     * @param element 삭제할 요소
     * @return 삭제 성공 여부
     *
     * 예시:
     * ```kotlin
     * val run = Run(text = "Delete me")
     * paragraph.addElement(run)
     * paragraph.removeElement(run) // true
     * ```
     */
    fun removeElement(element: ParagraphElement): Boolean {
        val removed = _elements.remove(element)

        if (removed && element is Run) {
            element.parentParagraph = null
        }

        return removed
    }

    /**
     * 인덱스로 요소 삭제
     *
     * @param index 삭제할 요소의 인덱스
     * @return 삭제된 요소
     * @throws IndexOutOfBoundsException 인덱스가 범위를 벗어난 경우
     */
    fun removeElementAt(index: Int): ParagraphElement {
        require(index in _elements.indices) {
            "Invalid index: $index. Must be in range [0, ${_elements.size - 1}]"
        }
        val element = _elements.removeAt(index)

        if (element is Run) {
            element.parentParagraph = null
        }

        return element
    }

    /**
     * 특정 인덱스의 Run 가져오기
     *
     * Run만 필터링한 목록에서 인덱스로 접근합니다.
     * Phase 2+에서 DrawingElement 등이 추가되어도 텍스트만 접근할 때 사용합니다.
     *
     * @param index Run 인덱스 (0-based)
     * @return Run 객체 또는 null
     */
    fun getRunAt(index: Int): Run? {
        return runs.getOrNull(index)
    }

    /**
     * 특정 인덱스의 요소 가져오기
     *
     * @param index 요소 인덱스 (0-based)
     * @return ParagraphElement 객체 또는 null
     */
    fun getElementAt(index: Int): ParagraphElement? {
        return _elements.getOrNull(index)
    }

    /**
     * 단락의 전체 텍스트 반환
     *
     * 모든 Run의 텍스트를 순서대로 연결합니다.
     * DrawingElement 등은 무시됩니다.
     *
     * @return 연결된 텍스트 문자열
     *
     * 예시:
     * ```kotlin
     * val para = Paragraph()
     * para.addElement(Run(text = "Hello"))
     * para.addElement(Run(text = " "))
     * para.addElement(Run(text = "World"))
     * println(para.getText()) // "Hello World"
     * ```
     */
    fun getText(): String {
        return runs.joinToString("") { it.text }
    }

    /**
     * 단락이 비어있는지 확인
     *
     * 요소가 없거나 모든 Run의 텍스트가 비어있으면 true를 반환합니다.
     *
     * @return 비어있으면 true
     */
    fun isEmpty(): Boolean {
        return _elements.isEmpty() || runs.all { it.text.isEmpty() }
    }

    /**
     * 단락 검증
     *
     * 모든 요소가 유효한지 확인합니다.
     *
     * MVP Phase 1: 기본 검증
     * Phase 2: 서식 유효성, 요소 타입별 검증 추가
     *
     * @return 모든 요소가 유효하면 true
     */
    fun validate(): Boolean {
        return _elements.all { it.validate() }
    }

    /**
     * 텍스트 길이 반환
     *
     * 전체 텍스트의 문자 수를 반환합니다.
     *
     * @return 텍스트 길이
     */
    fun getTextLength(): Int {
        return getText().length
    }

    /**
     * 디버그용 문자열 표현
     *
     * 긴 텍스트는 30자로 제한하여 표시합니다.
     */
    override fun toString(): String {
        val text = getText()
        val displayText = if (text.length > 30) {
            text.take(30) + "..."
        } else {
            text
        }
        return "Paragraph(id=$id, text='$displayText', elementCount=${_elements.size})"
    }
}
