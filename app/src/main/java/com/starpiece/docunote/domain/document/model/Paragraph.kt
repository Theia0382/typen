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

        // 양방향 참조 설정
        when (element) {
            is Run -> element.parentParagraph = this
            is ShapeElement -> element.parentParagraph = this
            is ImageElement -> element.parentParagraph = this
            else -> { /* DrawingElement 등은 양방향 참조 미사용 */ }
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

        if (removed) {
            when (element) {
                is Run -> element.parentParagraph = null
                is ShapeElement -> element.parentParagraph = null
                is ImageElement -> element.parentParagraph = null
                else -> { /* DrawingElement 등은 양방향 참조 미사용 */ }
            }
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

        when (element) {
            is Run -> element.parentParagraph = null
            is ShapeElement -> element.parentParagraph = null
            is ImageElement -> element.parentParagraph = null
            else -> { /* DrawingElement 등은 양방향 참조 미사용 */ }
        }

        return element
    }

    /**
     * 인덱스 위치의 요소를 새 요소로 교체합니다.
     *
     * 양방향 참조를 자동으로 갱신합니다:
     * - 기존 요소의 parentParagraph = null
     * - 새 요소의 parentParagraph = this
     *
     * 사용 시점:
     * - 직렬화/역직렬화 후 ImageElement.imageData 복원 (referenceKey → Base64)
     * - 향후 Run 서식 적용으로 새 Run 생성 (불변 패턴)
     *
     * 기존 [addElement] / [removeElementAt] 와 동일한 양방향 참조 처리 규칙을 따릅니다.
     *
     * @param index 교체할 요소의 인덱스 (0-based)
     * @param newElement 교체할 새 요소
     * @throws IllegalArgumentException 인덱스가 범위를 벗어난 경우
     *
     * 예시:
     * ```kotlin
     * val old = paragraph.getElementAt(2) as ImageElement
     * val new = old.copy(imageData = restoredBase64)
     * paragraph.replaceElement(2, new)
     * ```
     */
    fun replaceElement(index: Int, newElement: ParagraphElement) {
        require(index in _elements.indices) {
            "Invalid index: $index. Must be in range [0, ${_elements.size - 1}]"
        }

        // 기존 요소의 양방향 참조 해제
        val oldElement = _elements[index]
        when (oldElement) {
            is Run -> oldElement.parentParagraph = null
            is ShapeElement -> oldElement.parentParagraph = null
            is ImageElement -> oldElement.parentParagraph = null
            else -> { /* DrawingElement 등은 양방향 참조 미사용 */ }
        }

        // 교체
        _elements[index] = newElement

        // 새 요소의 양방향 참조 설정
        when (newElement) {
            is Run -> newElement.parentParagraph = this
            is ShapeElement -> newElement.parentParagraph = this
            is ImageElement -> newElement.parentParagraph = this
            else -> { /* DrawingElement 등은 양방향 참조 미사용 */ }
        }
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
     * Paragraph 전체 텍스트 길이 반환
     *
     * 모든 Run의 텍스트 길이를 합산합니다.
     * 빈 Paragraph인 경우 0을 반환합니다.
     *
     * Phase 1.5 변경: 성능 최적화 (getText().length → sumOf)
     *
     * 성능: O(n), n = Run 개수 (일반적으로 5~20)
     * 실행 시간: < 0.01ms (무시 가능)
     *
     * @return Paragraph의 총 텍스트 길이
     */
    fun getTextLength(): Int {
        return runs.sumOf { it.text.length }
    }

    /**
     * Paragraph offset → (Run, Run offset) 매핑
     *
     * 사용자 관점의 Paragraph offset을
     * 내부 구현인 (Run, Run offset)으로 변환합니다.
     *
     * 사용 시점:
     * - 텍스트 삽입: 사용자가 입력한 위치의 Run 찾기
     * - 텍스트 삭제: 삭제할 문자가 속한 Run 찾기
     * - 서식 적용: 서식을 적용할 Run 찾기
     *
     * 알고리즘:
     * 1. runs를 순회하며 각 Run의 길이를 누적
     * 2. 누적 길이가 paragraphOffset을 포함하는 Run 찾기
     * 3. Run 내 offset = paragraphOffset - 해당 Run 이전 누적 길이
     *
     * 엣지 케이스:
     * - paragraphOffset == 0: 첫 번째 Run의 offset 0
     * - paragraphOffset == getTextLength(): 마지막 Run의 끝
     * - 빈 Paragraph: (null, 0) 반환
     *
     * 성능: O(n), n = Run 개수
     * 실행 시간: < 0.1ms (일반적 시나리오)
     *
     * 최적화 옵션 (Phase 2+):
     * - 캐싱: 마지막 매핑 결과 저장 (지역성 활용)
     * - 이진 탐색: Run offset 누적 배열 활용
     *
     * @param paragraphOffset Paragraph 전체 기준 오프셋 (0-based)
     * @return Pair<Run?, Int> - (대상 Run, Run 내 offset)
     *         Run이 null이면 빈 Paragraph 또는 범위 초과
     * @throws IllegalArgumentException paragraphOffset이 범위를 벗어난 경우
     */
    fun mapToRun(paragraphOffset: Int): Pair<Run?, Int> {
        // 1. 입력 검증
        require(paragraphOffset >= 0) {
            "Paragraph offset must be non-negative: $paragraphOffset"
        }
        require(paragraphOffset <= getTextLength()) {
            "Paragraph offset $paragraphOffset exceeds text length ${getTextLength()}"
        }

        // 2. 빈 Paragraph 처리
        if (runs.isEmpty()) {
            return Pair(null, 0)
        }

        // 3. 순회하며 매핑
        var accumulated = 0  // 현재까지 누적된 텍스트 길이

        for (run in runs) {
            val runLength = run.text.length

            // 이 Run 범위 내에 offset이 있는가?
            // [accumulated, accumulated + runLength) 구간 확인
            // 끝점(accumulated + runLength)은 다음 Run의 시작이므로 제외
            if (paragraphOffset < accumulated + runLength) {
                val runOffset = paragraphOffset - accumulated
                return Pair(run, runOffset)
            }

            // 정확히 경계에 있고, 이것이 마지막 Run인 경우
            // 마지막 Run의 끝점으로 처리
            if (paragraphOffset == accumulated + runLength && run == runs.lastOrNull()) {
                return Pair(run, runLength)
            }

            accumulated += runLength
        }

        // 4. 끝점: 마지막 Run의 끝
        // (루프에서 처리되지 않은 경우 - 빈 Run들만 있는 경우)
        val lastRun = runs.lastOrNull()
        return Pair(lastRun, lastRun?.text?.length ?: 0)
    }

    /**
     * (Run, Run offset) → Paragraph offset 매핑
     *
     * 내부 구현인 (Run, Run offset)을
     * 사용자 관점의 Paragraph offset으로 변환합니다.
     *
     * 사용 시점:
     * - 렌더링: Run 기반 위치를 Paragraph offset으로 변환하여 커서 표시
     * - 히트 테스트: 클릭 위치(Run, offset)를 CursorPosition으로 변환
     * - 디버깅: Run 기반 정보를 사용자 친화적 offset으로 변환
     *
     * 알고리즘:
     * 1. runs를 순회하며 각 Run의 길이를 누적
     * 2. 대상 Run을 찾으면 누적 길이 + runOffset 반환
     * 3. 대상 Run을 찾지 못하면 Paragraph 끝(getTextLength()) 반환
     *
     * 엣지 케이스:
     * - runOffset이 run.text.length를 초과: coerceIn으로 안전하게 보정
     * - run이 Paragraph에 없음: Paragraph 끝으로 안전하게 처리
     *
     * 성능: O(n), n = Run 개수
     * 실행 시간: < 0.1ms
     *
     * @param run 대상 Run
     * @param runOffset Run 내 오프셋
     * @return Paragraph 전체 기준 오프셋
     */
    fun mapFromRun(run: Run, runOffset: Int): Int {
        var accumulated = 0

        for (r in runs) {
            if (r == run) {
                // runOffset을 안전하게 보정 (범위 초과 방지)
                val safeOffset = runOffset.coerceIn(0, r.text.length)
                return accumulated + safeOffset
            }
            accumulated += r.text.length
        }

        // Run을 찾지 못한 경우: Paragraph 끝으로
        // (Run이 이미 제거되었거나 다른 Paragraph의 Run인 경우)
        return getTextLength()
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
