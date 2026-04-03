package com.starpiece.docunote.domain.document.model

/**
 * Document 순회 확장 함수 모음
 *
 * Document 구조(Section -> Paragraph -> Element)를 순회하여
 * 특정 타입의 ParagraphElement를 검색하는 공통 패턴을 공유합니다.
 *
 * ShapeEngineImpl, ImageEngineImpl 등 여러 모듈에서 동일한 순회 패턴이
 * 반복되므로, 확장 함수로 추출하여 DRY 원칙을 적용합니다.
 *
 * Paragraph.findElementIndex()도 동일한 패턴 공유 대상입니다.
 * data class 교체 패턴(copy + remove + add)에서 원본 인덱스 조회가 필요합니다.
 *
 * @see Document
 * @see Paragraph
 * @see ParagraphElement
 */

/**
 * Document 전체에서 특정 타입의 ParagraphElement를 lazy 순회합니다.
 *
 * Section -> Paragraph -> Element 순서로 순회하며,
 * 지정한 타입 T인 요소만 yield합니다.
 *
 * Sequence를 사용하여 lazy 순회하므로, find/firstOrNull 등에서
 * 조건을 만족하는 첫 요소를 찾으면 즉시 순회를 중단합니다.
 *
 * 사용 예시:
 * ```kotlin
 * // Document에서 모든 ShapeElement 순회
 * val shapes = document.iterateElements<ShapeElement>().toList()
 *
 * // 특정 ID의 ImageElement 검색 (첫 매칭에서 중단)
 * val image = document.iterateElements<ImageElement>().find { it.id == targetId }
 * ```
 *
 * @param T 검색할 ParagraphElement 하위 타입 (reified)
 * @return 해당 타입의 요소를 순서대로 yield하는 Sequence
 */
inline fun <reified T : ParagraphElement> Document.iterateElements(): Sequence<T> = sequence {
    sections.forEach { section ->
        section.paragraphs.forEach { paragraph ->
            paragraph.elements.forEach { element ->
                if (element is T) {
                    yield(element)
                }
            }
        }
    }
}

/**
 * Paragraph 내에서 특정 ID를 가진 요소의 인덱스를 찾습니다.
 *
 * data class 교체 패턴에서 원본 요소를 제거하고 같은 위치에
 * 새 요소를 삽입하기 위해 인덱스가 필요합니다.
 *
 * 사용 예시:
 * ```kotlin
 * val index = paragraph.findElementIndex(shapeId) ?: return false
 * parent.removeElement(original)
 * parent.addElement(updated, index)
 * ```
 *
 * @param elementId 검색할 요소 ID
 * @return 요소 인덱스, 찾지 못하면 null
 */
fun Paragraph.findElementIndex(elementId: String): Int? {
    val index = elements.indexOfFirst { it.id == elementId }
    return if (index >= 0) index else null
}
