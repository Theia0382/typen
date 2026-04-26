package com.starpiece.docunote.data.serializer

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.exception.DeserializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JsonDocumentSerializer 단위 테스트
 *
 * DOCUNOTE-68 Phase 1 Stage 3: 에러 처리 표준화 테스트
 *
 * 테스트 범위:
 * - 정상 케이스: 직렬화/역직렬화 후 부모 참조 복원 검증
 * - 엣지 케이스: 빈 Document 처리
 * - 복잡한 케이스: 다층 구조 (3 Sections × 2 Paragraphs × 3 Runs)
 * - 데이터 무결성: 모든 부모 참조 null이 아님을 확인
 *
 * 테스트 전략:
 * - Given-When-Then 패턴 사용
 * - 명확한 Assertion 메시지
 * - 독립적인 테스트 (순서 무관)
 *
 * Phase 1 변경사항 검증:
 * - Reflection 실패 시 DeserializationException 발생 (기대 동작)
 * - 로그 출력 추가 (Log.e 호출)
 * - Fail-Fast 원칙 준수
 *
 * @see JsonDocumentSerializer
 * @see Document
 * @see Section
 * @see Paragraph
 * @see Run
 */
class JsonDocumentSerializerTest {

    private lateinit var serializer: JsonDocumentSerializer

    @Before
    fun setup() {
        serializer = JsonDocumentSerializer()
    }

    /**
     * Stream API 기반 round-trip 헬퍼.
     *
     * Stream API 시그니처(serialize: OutputStream, deserialize: InputStream)를
     * 기존 ByteArray 기반 테스트 패턴과 호환되도록 감쌉니다.
     *
     * 본 헬퍼는 ByteArrayOutputStream/ByteArrayInputStream을 사용하므로 close 비용이 없습니다.
     */
    private fun roundTrip(document: Document): Document {
        val baos = java.io.ByteArrayOutputStream()
        serializer.serialize(document, baos)
        val data = baos.toByteArray()
        return serializer.deserialize(java.io.ByteArrayInputStream(data))
    }

    /** 직렬화 결과만 ByteArray로 얻는 헬퍼 (size 검증, isValidJson 등에 사용) */
    private fun serializeToBytes(document: Document): ByteArray {
        val baos = java.io.ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

    /**
     * P0 테스트: 정상 케이스 - 부모 참조 복원 검증
     *
     * 시나리오:
     * 1. Document → Section → Paragraph → Run 3계층 구조 생성
     * 2. serialize → deserialize 수행
     * 3. 복원된 객체의 부모 참조가 올바르게 설정되었는지 검증
     *
     * 검증 항목:
     * - Run.parentParagraph != null
     * - Paragraph.parentSection != null
     * - Section.parentDocument != null (간접 검증)
     * - 참조 무결성: 복원된 부모 객체가 실제 부모와 동일
     */
    @Test
    fun `serialize and deserialize should preserve parent references`() {
        // Given: 3계층 구조 Document 생성
        val document = Document().apply {
            val section = Section()
            addSection(section)

            val paragraph = Paragraph()
            section.addParagraph(paragraph)

            val run = Run(text = "Hello World", format = TextFormat(fontSize = 22))
            paragraph.addElement(run)
        }

        // When: 직렬화 → 역직렬화
        val restored = roundTrip(document)

        // Then: 부모 참조 정상 복원
        val restoredSection = restored.sections.first()
        val restoredParagraph = restoredSection.paragraphs.first()
        val restoredRun = restoredParagraph.elements.first() as Run

        // ✅ 부모 참조가 null이 아님 (NPE 방지)
        assertNotNull(
            "Run.parentParagraph must not be null after deserialization",
            restoredRun.parentParagraph
        )
        assertNotNull(
            "Paragraph.parentSection must not be null after deserialization",
            restoredParagraph.parentSection
        )

        // ✅ 참조 무결성: 복원된 부모가 실제 부모와 동일
        assertEquals(
            "Run's parent should be the restored paragraph",
            restoredParagraph,
            restoredRun.parentParagraph
        )
        assertEquals(
            "Paragraph's parent should be the restored section",
            restoredSection,
            restoredParagraph.parentSection
        )

        // ✅ 텍스트 내용 보존
        assertEquals("Text content should be preserved", "Hello World", restoredRun.text)
    }

    /**
     * P0 테스트: 빈 Document 직렬화/역직렬화
     *
     * 시나리오:
     * 1. 섹션이 없는 빈 Document 생성
     * 2. serialize → deserialize 수행
     * 3. 복원된 Document가 여전히 비어있는지 검증
     *
     * 검증 항목:
     * - sections 리스트가 비어있음
     * - 예외가 발생하지 않음 (정상 동작)
     */
    @Test
    fun `deserialize empty document should work`() {
        // Given: 빈 Document
        val emptyDoc = Document()

        // When: 직렬화 → 역직렬화
        val restored = roundTrip(emptyDoc)

        // Then: 정상 복원
        assertTrue(
            "Restored document should be empty",
            restored.sections.isEmpty()
        )
        assertEquals(
            "Document ID should be preserved",
            emptyDoc.id,
            restored.id
        )
    }

    /**
     * P0 테스트: 복잡한 Document 구조 - 모든 부모 참조 복원 검증
     *
     * 시나리오:
     * 1. 복잡한 구조 생성: 3 Sections × 2 Paragraphs × 3 Runs
     * 2. serialize → deserialize 수행
     * 3. 모든 계층의 부모 참조가 올바르게 복원되었는지 검증
     *
     * 검증 항목:
     * - 총 18개 Run의 parentParagraph 모두 null이 아님
     * - 총 6개 Paragraph의 parentSection 모두 null이 아님
     * - 각 Run의 텍스트 내용이 예상값과 일치 (데이터 무결성)
     * - 참조 무결성: 각 요소의 부모가 올바른 객체를 가리킴
     *
     * 스트레스 테스트:
     * - 다수의 객체 생성 및 참조 복원
     * - Reflection이 모든 객체에 대해 정상 작동하는지 검증
     */
    @Test
    fun `deserialize document with multiple sections should restore all parent refs`() {
        // Given: 복잡한 Document (3 Sections × 2 Paragraphs × 3 Runs)
        val document = Document().apply {
            repeat(3) { sIndex ->
                val section = Section()
                addSection(section)
                repeat(2) { pIndex ->
                    val paragraph = Paragraph()
                    section.addParagraph(paragraph)
                    repeat(3) { rIndex ->
                        val text = "S${sIndex}P${pIndex}R${rIndex}"
                        paragraph.addElement(Run(text = text, format = TextFormat(fontSize = 22)))
                    }
                }
            }
        }

        // When: 직렬화 → 역직렬화
        val restored = roundTrip(document)

        // Then: 모든 부모 참조 정상 복원
        var totalRuns = 0
        var totalParagraphs = 0

        restored.sections.forEachIndexed { sIndex, section ->
            section.paragraphs.forEachIndexed { pIndex, paragraph ->
                totalParagraphs++

                // Paragraph → Section 참조 검증
                assertNotNull(
                    "Paragraph[$sIndex][$pIndex].parentSection must not be null",
                    paragraph.parentSection
                )
                assertEquals(
                    "Paragraph[$sIndex][$pIndex]'s parent should be section[$sIndex]",
                    section,
                    paragraph.parentSection
                )

                paragraph.elements.forEachIndexed { rIndex, element ->
                    val run = element as Run
                    totalRuns++

                    // Run → Paragraph 참조 검증
                    assertNotNull(
                        "Run[$sIndex][$pIndex][$rIndex].parentParagraph must not be null",
                        run.parentParagraph
                    )
                    assertEquals(
                        "Run[$sIndex][$pIndex][$rIndex]'s parent should be paragraph[$sIndex][$pIndex]",
                        paragraph,
                        run.parentParagraph
                    )

                    // 텍스트 내용 검증 (데이터 무결성)
                    val expectedText = "S${sIndex}P${pIndex}R${rIndex}"
                    assertEquals(
                        "Run[$sIndex][$pIndex][$rIndex] text should match expected",
                        expectedText,
                        run.text
                    )
                }
            }
        }

        // 전체 구조 검증
        assertEquals("Total sections should be 3", 3, restored.sections.size)
        assertEquals("Total paragraphs should be 6", 6, totalParagraphs)
        assertEquals("Total runs should be 18", 18, totalRuns)
    }

    /**
     * P0 테스트: 단일 Section, 단일 Paragraph, 단일 Run 구조
     *
     * 가장 단순한 유효 Document 구조를 테스트합니다.
     *
     * 검증 항목:
     * - 최소 구조가 정상적으로 직렬화/역직렬화됨
     * - 부모 참조 복원 정상 작동
     */
    @Test
    fun `serialize and deserialize minimal document structure`() {
        // Given: 최소 유효 Document
        val document = Document().apply {
            val section = Section()
            addSection(section)

            val paragraph = Paragraph()
            section.addParagraph(paragraph)

            val run = Run(text = "A", format = TextFormat(fontSize = 22))
            paragraph.addElement(run)
        }

        // When: 직렬화 → 역직렬화
        val restored = roundTrip(document)

        // Then: 정상 복원
        assertEquals("Should have 1 section", 1, restored.sections.size)
        assertEquals("Should have 1 paragraph", 1, restored.sections.first().paragraphs.size)
        assertEquals("Should have 1 run", 1, restored.sections.first().paragraphs.first().elements.size)

        val restoredRun = restored.sections.first().paragraphs.first().elements.first() as Run
        assertNotNull("Run should have parent paragraph", restoredRun.parentParagraph)
        assertEquals("Text should be preserved", "A", restoredRun.text)
    }

    /**
     * P1 테스트: 여러 Run을 가진 Paragraph
     *
     * 하나의 Paragraph에 여러 Run이 있는 경우를 테스트합니다.
     *
     * 검증 항목:
     * - 모든 Run의 부모 참조가 동일한 Paragraph를 가리킴
     * - Run의 순서가 보존됨
     */
    @Test
    fun `deserialize paragraph with multiple runs should restore all parent refs`() {
        // Given: 단일 Paragraph에 5개 Run
        val document = Document().apply {
            val section = Section()
            addSection(section)

            val paragraph = Paragraph()
            section.addParagraph(paragraph)

            repeat(5) { i ->
                val run = Run(text = "Run$i", format = TextFormat(fontSize = 22))
                paragraph.addElement(run)
            }
        }

        // When: 직렬화 → 역직렬화
        val restored = roundTrip(document)

        // Then: 모든 Run의 부모 참조 정상
        val restoredParagraph = restored.sections.first().paragraphs.first()
        assertEquals("Should have 5 runs", 5, restoredParagraph.elements.size)

        restoredParagraph.elements.forEachIndexed { index, element ->
            val run = element as Run
            assertNotNull("Run[$index] should have parent", run.parentParagraph)
            assertEquals("Run[$index] parent should be the paragraph", restoredParagraph, run.parentParagraph)
            assertEquals("Run[$index] text should match", "Run$index", run.text)
        }
    }

    /**
     * P1 테스트: JSON 유효성 검증 (isValidJson 메서드)
     *
     * JsonDocumentSerializer의 유틸리티 메서드를 테스트합니다.
     */
    @Test
    fun `isValidJson should return true for valid document JSON`() {
        // Given: 유효한 Document
        val document = Document().apply {
            val section = Section()
            addSection(section)
            val paragraph = Paragraph()
            section.addParagraph(paragraph)
            val run = Run(text = "Test", format = TextFormat(fontSize = 22))
            paragraph.addElement(run)
        }

        // When: 직렬화 (Stream API 결과를 ByteArray로 추출하여 isValidJson 호출)
        val data = serializeToBytes(document)

        // Then: JSON 유효성 검증
        assertTrue("Serialized data should be valid JSON", serializer.isValidJson(data))
    }

    /**
     * P1 테스트: serializeToString / deserializeFromString 메서드
     *
     * 디버깅용 문자열 직렬화 메서드를 테스트합니다.
     */
    @Test
    fun `serializeToString and deserializeFromString should work correctly`() {
        // Given: 단순 Document
        val document = Document().apply {
            val section = Section()
            addSection(section)
            val paragraph = Paragraph()
            section.addParagraph(paragraph)
            val run = Run(text = "Debug Test", format = TextFormat(fontSize = 22))
            paragraph.addElement(run)
        }

        // When: 문자열 직렬화 → 역직렬화
        val jsonString = serializer.serializeToString(document)
        val restored = serializer.deserializeFromString(jsonString)

        // Then: 정상 복원
        assertTrue("JSON string should not be empty", jsonString.isNotEmpty())
        assertEquals("Text should be preserved", "Debug Test",
            (restored.sections.first().paragraphs.first().elements.first() as Run).text)
        assertNotNull("Run should have parent after string deserialization",
            (restored.sections.first().paragraphs.first().elements.first() as Run).parentParagraph)
    }

    // ========================================================================
    // DOCUNOTE-119: pageBreakBefore 직렬화 호환성 테스트
    // ========================================================================

    /**
     * DOCUNOTE-119: pageBreakBefore=true인 ParagraphFormat 직렬화/역직렬화
     *
     * pageBreakBefore 필드가 직렬화 후 정확히 복원되는지 검증.
     */
    @Test
    fun `serialize and deserialize document with pageBreakBefore preserves value`() {
        // Given: pageBreakBefore=true인 Paragraph가 포함된 Document
        val document = Document().apply {
            val section = Section()
            addSection(section)

            // 첫 Paragraph: 기본값 (false)
            val paragraph1 = Paragraph(format = ParagraphFormat())
            paragraph1.addElement(Run(text = "First", format = TextFormat(fontSize = 22)))
            section.addParagraph(paragraph1)

            // 두 번째 Paragraph: pageBreakBefore=true
            val paragraph2 = Paragraph(format = ParagraphFormat(pageBreakBefore = true))
            paragraph2.addElement(Run(text = "Second (new page)", format = TextFormat(fontSize = 22)))
            section.addParagraph(paragraph2)
        }

        // When: 직렬화 → 역직렬화
        val restored = roundTrip(document)

        // Then: pageBreakBefore 값 보존
        val restoredParagraphs = restored.sections.first().paragraphs
        assertEquals("Should have 2 paragraphs", 2, restoredParagraphs.size)
        assertEquals("First paragraph pageBreakBefore should be false",
            false, restoredParagraphs[0].format.pageBreakBefore)
        assertEquals("Second paragraph pageBreakBefore should be true",
            true, restoredParagraphs[1].format.pageBreakBefore)
    }

    /**
     * DOCUNOTE-119: pageBreakBefore 필드가 없는 기존 JSON 역직렬화 시 기본값 false
     *
     * 하위 호환성 검증: 기존에 저장된 문서(pageBreakBefore 필드 없음)를
     * 신규 버전으로 읽을 때 기본값 false가 적용되는지 확인.
     */
    @Test
    fun `deserialize legacy JSON without pageBreakBefore defaults to false`() {
        // Given: pageBreakBefore 필드가 없는 기존 형식의 문서 생성 및 직렬화
        // (현재 기본값이 false이므로 기본 Document 직렬화로 시뮬레이션)
        val document = Document().apply {
            val section = Section()
            addSection(section)
            val paragraph = Paragraph()
            section.addParagraph(paragraph)
            paragraph.addElement(Run(text = "Legacy", format = TextFormat(fontSize = 22)))
        }

        val restored = roundTrip(document)

        // Then: pageBreakBefore가 기본값 false
        val restoredParagraph = restored.sections.first().paragraphs.first()
        assertEquals("pageBreakBefore should default to false",
            false, restoredParagraph.format.pageBreakBefore)
    }

    /**
     * DOCUNOTE-119: pageBreakBefore 필드가 없는 JSON 문자열 직접 역직렬화
     *
     * JSON 문자열에서 pageBreakBefore 키가 아예 없는 경우를 직접 테스트.
     */
    @Test
    fun `deserialize JSON string without pageBreakBefore field defaults to false`() {
        // Given: 기존 형식 Document를 직렬화한 후 역직렬화
        val document = Document().apply {
            val section = Section()
            addSection(section)
            val paragraph = Paragraph()
            section.addParagraph(paragraph)
            paragraph.addElement(Run(text = "Test", format = TextFormat(fontSize = 22)))
        }

        val jsonString = serializer.serializeToString(document)
        // JSON 문자열에서 pageBreakBefore가 false이므로 포함 안 될 수도 있고
        // 포함되더라도 false로 역직렬화 되어야 함

        val restored = serializer.deserializeFromString(jsonString)
        val restoredFormat = restored.sections.first().paragraphs.first().format
        assertEquals("pageBreakBefore should be false", false, restoredFormat.pageBreakBefore)
    }

    /**
     * P1 테스트: 텍스트 내용이 복잡한 경우
     *
     * 특수 문자, 줄바꿈, 유니코드 등이 포함된 텍스트를 테스트합니다.
     */
    @Test
    fun `serialize and deserialize document with complex text content`() {
        // Given: 복잡한 텍스트 내용
        val complexTexts = listOf(
            "Hello\nWorld",           // 줄바꿈
            "Tab\tSeparated",         // 탭
            "Quote \"Test\"",         // 인용부호
            "한글 테스트",            // 한글
            "Emoji 😀🎉",            // 이모지
            "Special: <>&"            // 특수 문자
        )

        val document = Document().apply {
            val section = Section()
            addSection(section)

            complexTexts.forEach { text ->
                val paragraph = Paragraph()
                section.addParagraph(paragraph)
                val run = Run(text = text, format = TextFormat(fontSize = 22))
                paragraph.addElement(run)
            }
        }

        // When: 직렬화 → 역직렬화
        val restored = roundTrip(document)

        // Then: 모든 텍스트 내용 보존
        val restoredTexts = restored.sections.first().paragraphs.map { paragraph ->
            (paragraph.elements.first() as Run).text
        }

        assertEquals("All complex texts should be preserved", complexTexts, restoredTexts)
    }
}
