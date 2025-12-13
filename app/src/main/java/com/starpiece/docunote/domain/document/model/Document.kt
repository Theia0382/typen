package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable
import java.util.UUID
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat

/**
 * Document 엔티티 (문서 최상위 객체)
 *
 * Document는 전체 문서를 표현하는 최상위 엔티티입니다.
 * .docx 표준에서 w:document에 해당합니다.
 *
 * MVP Phase 1 기능:
 * - Section 컬렉션 관리
 * - 기본 문서 검증
 * - 텍스트 전용 (메타데이터 없음)
 *
 * Phase 2 추가:
 * - 문서 메타데이터 (제목, 작성자, 생성일, 수정일)
 * - 스타일 정의
 * - .docx 완전 호환
 *
 * Phase 3 추가:
 * - 버전 히스토리
 * - 변경 추적 (Track Changes)
 * - 주석 (Comments)
 *
 * 사용 예시:
 * ```kotlin
 * // 새 문서 생성
 * val document = Document()
 * val section = Section()
 * val paragraph = Paragraph()
 * val run = Run(text = "Hello, World!")
 *
 * paragraph.addElement(run)
 * section.addParagraph(paragraph)
 * document.addSection(section)
 *
 * // 검증
 * if (document.validate()) {
 *     // 저장 가능
 * }
 * ```
 *
 * @property id 문서 고유 ID (UUID)
 *
 * @see Section
 * @see Paragraph
 * @see Run
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.document">Office Open XML w:document</a>
 */
@Serializable
data class Document(
    val id: String = UUID.randomUUID().toString(),
    private val _sections: MutableList<Section> = mutableListOf()
) {
    /**
     * 읽기 전용 섹션 목록
     *
     * 불변성 보장을 위해 복사본을 반환합니다.
     */
    val sections: List<Section>
        get() = _sections.toList()

    /**
     * 섹션 추가
     *
     * 지정된 위치에 섹션을 추가하고 양방향 참조를 설정합니다.
     *
     * @param section 추가할 섹션
     * @param index 삽입 위치 (기본값: 마지막)
     *
     * 예시:
     * ```kotlin
     * val document = Document()
     * document.addSection(Section()) // 첫 번째 섹션
     * document.addSection(Section()) // 두 번째 섹션
     * document.addSection(Section(), index = 1) // 중간에 삽입
     * ```
     */
    fun addSection(section: Section, index: Int = _sections.size) {
        require(index in 0.._sections.size) {
            "Invalid index: $index. Must be in range [0, ${_sections.size}]"
        }
        _sections.add(index, section)
        section.parentDocument = this
    }

    /**
     * 섹션 삭제
     *
     * 지정된 섹션을 삭제하고 양방향 참조를 해제합니다.
     *
     * @param section 삭제할 섹션
     * @return 삭제 성공 여부
     */
    fun removeSection(section: Section): Boolean {
        val removed = _sections.remove(section)
        if (removed) {
            section.parentDocument = null
        }
        return removed
    }

    /**
     * 인덱스로 섹션 삭제
     *
     * @param index 삭제할 섹션의 인덱스
     * @return 삭제된 섹션
     * @throws IndexOutOfBoundsException 인덱스가 범위를 벗어난 경우
     */
    fun removeSectionAt(index: Int): Section {
        require(index in _sections.indices) {
            "Invalid index: $index. Must be in range [0, ${_sections.size - 1}]"
        }
        val section = _sections.removeAt(index)
        section.parentDocument = null
        return section
    }

    /**
     * 특정 인덱스의 섹션 가져오기
     *
     * @param index 섹션 인덱스 (0-based)
     * @return Section 객체 또는 null
     */
    fun getSectionAt(index: Int): Section? {
        return _sections.getOrNull(index)
    }

    /**
     * 문서 검증
     *
     * 문서가 저장 가능한 최소 구조를 가지는지 확인합니다.
     *
     * MVP Phase 1 검증 규칙:
     * - 최소 1개 이상의 섹션 필요
     * - 모든 섹션이 유효해야 함
     *
     * Phase 2 추가 검증:
     * - 메타데이터 유효성
     * - 스타일 참조 무결성
     *
     * @return 문서가 유효하면 true
     */
    fun validate(): Boolean {
        // 최소 1개 이상의 섹션 필요
        if (_sections.isEmpty()) return false

        // 모든 섹션이 유효해야 함
        return _sections.all { it.validate() }
    }

    /**
     * 빈 문서인지 확인
     *
     * 섹션이 없거나 모든 섹션이 비어있으면 true를 반환합니다.
     *
     * @return 비어있으면 true
     */
    fun isEmpty(): Boolean {
        return _sections.isEmpty() || _sections.all { it.isEmpty() }
    }

    /**
     * 전체 텍스트 길이
     *
     * 모든 섹션의 텍스트 길이 합계를 반환합니다.
     * 디버깅 및 통계 목적으로 사용됩니다.
     *
     * @return 전체 텍스트 길이
     */
    fun getTotalTextLength(): Int {
        return _sections.sumOf { it.getTotalTextLength() }
    }

    /**
     * 전체 텍스트 추출
     *
     * 모든 섹션의 텍스트를 이중 줄바꿈으로 연결합니다.
     * 검색, 통계 등에 사용됩니다.
     *
     * @return 전체 텍스트
     */
    fun getText(): String {
        return _sections.joinToString("\n\n") { it.getText() }
    }

    /**
     * 섹션 개수 반환
     *
     * @return 섹션 개수
     */
    fun getSectionCount(): Int {
        return _sections.size
    }

    /**
     * 전체 단락 개수 반환
     *
     * 모든 섹션의 단락 개수 합계입니다.
     *
     * @return 전체 단락 개수
     */
    fun getTotalParagraphCount(): Int {
        return _sections.sumOf { it.paragraphs.size }
    }

    /**
     * 모든 단락을 순서대로 반환 (DOCUNOTE-35 Stage 7)
     *
     * 문서의 모든 섹션에서 단락을 추출하여 순서대로 반환합니다.
     * 멀티 선택에서 Paragraph 순서를 확인할 때 사용합니다.
     *
     * @return 문서의 모든 Paragraph를 순서대로 포함하는 리스트
     *
     * 예시:
     * ```kotlin
     * val allParagraphs = document.getAllParagraphs()
     * // → [section1.para1, section1.para2, section2.para1, ...]
     * ```
     */
    fun getAllParagraphs(): List<Paragraph> {
        return _sections.flatMap { it.paragraphs }
    }

    /**
     * 디버그용 문자열 표현
     */
    override fun toString(): String {
        return "Document(id=$id, sectionCount=${_sections.size}, " +
                "paragraphCount=${getTotalParagraphCount()}, " +
                "textLength=${getTotalTextLength()})"
    }

    companion object {
        /**
         * 기본 구조를 가진 새 문서 생성
         *
         * Document → Section → Paragraph → Run(빈 텍스트) 구조를 가진
         * 최소 유효 문서를 생성합니다.
         *
         * @return 기본 구조를 가진 Document 객체
         */
        fun createEmpty(): Document {
            // SimpleTextFormat().toTextFormat()으로 기본 서식 가져오기 (SSoT)
            val initialFormat = SimpleTextFormat().toTextFormat()

            val document = Document()
            val section = Section()
            val paragraph = Paragraph()
            // 빈 Run으로 시작 (사용자가 입력하기 전 초기 상태)
            val run = Run(
                text = "",
                format = initialFormat  // ✅ SimpleTextFormat 사용으로 일관성 보장
            )

            paragraph.addElement(run)
            section.addParagraph(paragraph)
            document.addSection(section)

            return document
        }
    }
}
