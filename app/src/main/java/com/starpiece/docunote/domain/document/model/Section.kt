package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.util.UUID

/**
 * Section 엔티티 (섹션)
 *
 * Section은 페이지 설정 단위이며, 여러 Paragraph를 포함합니다.
 * .docx 표준에서 섹션은 페이지 레이아웃 속성(크기, 여백, 방향)을 정의합니다.
 *
 * MVP Phase 1 기능:
 * - 기본 페이지 설정 (A4 크기, 여백)
 * - Paragraph 관리 (추가, 삭제, 순서 변경)
 * - 단일 컬럼만 지원
 *
 * Phase 2 추가:
 * - 다단 레이아웃
 * - 머리글/바닥글
 * - 페이지 번호 매기기
 *
 * 사용 예시:
 * ```kotlin
 * val section = Section(
 *     pageSettings = PageSettings(
 *         pageWidth = 7_560_000,   // A4 가로 (210mm) — ISO 216
 *         pageHeight = 10_692_000  // A4 세로 (297mm) — ISO 216
 *     )
 * )
 * val paragraph = Paragraph()
 * paragraph.addElement(Run(text = "첫 번째 단락"))
 * section.addParagraph(paragraph)
 * ```
 *
 * @property id 고유 ID (UUID)
 * @property pageSettings 페이지 레이아웃 설정
 *
 * @see PageSettings
 * @see Paragraph
 * @see Document
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.sectionproperties">Office Open XML w:sectPr</a>
 */
@Serializable
data class Section(
    val id: String = UUID.randomUUID().toString(),
    var pageSettings: PageSettings = PageSettings(),
    private val _paragraphs: MutableList<Paragraph> = mutableListOf()
) {
    /**
     * 부모 Document 참조
     *
     * 양방향 참조를 위한 속성입니다.
     * Serialization에서 제외하여 순환 참조를 방지합니다.
     */
    @Transient
    var parentDocument: Document? = null

    /**
     * 읽기 전용 단락 목록
     *
     * 불변성 보장을 위해 복사본을 반환합니다.
     */
    val paragraphs: List<Paragraph>
        get() = _paragraphs.toList()

    /**
     * 단락 추가
     *
     * 지정된 위치에 단락을 추가하고 양방향 참조를 설정합니다.
     *
     * @param paragraph 추가할 단락
     * @param index 삽입 위치 (기본값: 마지막)
     *
     * 예시:
     * ```kotlin
     * val section = Section()
     * section.addParagraph(Paragraph()) // 첫 번째 단락
     * section.addParagraph(Paragraph()) // 두 번째 단락
     * section.addParagraph(Paragraph(), index = 1) // 중간에 삽입
     * ```
     */
    fun addParagraph(paragraph: Paragraph, index: Int = _paragraphs.size) {
        require(index in 0.._paragraphs.size) {
            "Invalid index: $index. Must be in range [0, ${_paragraphs.size}]"
        }
        _paragraphs.add(index, paragraph)
        paragraph.parentSection = this
    }

    /**
     * 단락 삭제
     *
     * 지정된 단락을 삭제하고 양방향 참조를 해제합니다.
     *
     * @param paragraph 삭제할 단락
     * @return 삭제 성공 여부
     */
    fun removeParagraph(paragraph: Paragraph): Boolean {
        val removed = _paragraphs.remove(paragraph)
        if (removed) {
            paragraph.parentSection = null
        }
        return removed
    }

    /**
     * 인덱스로 단락 삭제
     *
     * @param index 삭제할 단락의 인덱스
     * @return 삭제된 단락
     * @throws IndexOutOfBoundsException 인덱스가 범위를 벗어난 경우
     */
    fun removeParagraphAt(index: Int): Paragraph {
        require(index in _paragraphs.indices) {
            "Invalid index: $index. Must be in range [0, ${_paragraphs.size - 1}]"
        }
        val paragraph = _paragraphs.removeAt(index)
        paragraph.parentSection = null
        return paragraph
    }

    /**
     * 특정 인덱스의 단락 가져오기
     *
     * @param index 단락 인덱스 (0-based)
     * @return Paragraph 객체 또는 null
     */
    fun getParagraphAt(index: Int): Paragraph? {
        return _paragraphs.getOrNull(index)
    }

    /**
     * 섹션 검증
     *
     * MVP Phase 1: 최소 1개 이상의 단락 필요, 모든 단락 유효성 확인
     * Phase 2: 페이지 설정 유효성 검증 추가
     *
     * @return 섹션이 유효하면 true
     */
    fun validate(): Boolean {
        // 최소 1개 이상의 단락 필요
        if (_paragraphs.isEmpty()) return false

        // 모든 단락이 유효해야 함
        return _paragraphs.all { it.validate() }
    }

    /**
     * 빈 섹션인지 확인
     *
     * 단락이 없거나 모든 단락이 비어있으면 true를 반환합니다.
     *
     * @return 비어있으면 true
     */
    fun isEmpty(): Boolean {
        return _paragraphs.isEmpty() || _paragraphs.all { it.isEmpty() }
    }

    /**
     * 섹션 내 전체 텍스트 길이
     *
     * 모든 단락의 텍스트 길이 합계를 반환합니다.
     *
     * @return 전체 텍스트 길이
     */
    fun getTotalTextLength(): Int {
        return _paragraphs.sumOf { it.getTextLength() }
    }

    /**
     * 섹션 내 전체 텍스트 추출
     *
     * 모든 단락의 텍스트를 줄바꿈으로 연결합니다.
     *
     * @return 전체 텍스트
     */
    fun getText(): String {
        return _paragraphs.joinToString("\n") { it.getText() }
    }

    /**
     * 디버그용 문자열 표현
     */
    override fun toString(): String {
        return "Section(id=$id, paragraphCount=${_paragraphs.size}, textLength=${getTotalTextLength()})"
    }
}
