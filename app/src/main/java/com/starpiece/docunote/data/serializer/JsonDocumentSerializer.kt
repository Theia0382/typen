package com.starpiece.docunote.data.serializer

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * JSON 기반 Document 직렬화기
 *
 * Kotlinx Serialization을 사용하여 Document 객체를 JSON 형식으로 직렬화/역직렬화합니다.
 *
 * MVP Phase 1 특징:
 * - 단순하고 빠른 JSON 형식
 * - 사람이 읽을 수 있는 구조 (pretty print)
 * - 디버깅 용이성
 * - UTF-8 인코딩
 *
 * JSON 구조:
 * ```json
 * {
 *   "id": "uuid",
 *   "_sections": [
 *     {
 *       "id": "uuid",
 *       "pageSettings": {...},
 *       "_paragraphs": [
 *         {
 *           "id": "uuid",
 *           "format": {...},
 *           "_elements": [
 *             {
 *               "type": "com.starpiece.docunote.domain.document.model.Run",
 *               "id": "uuid",
 *               "text": "...",
 *               "format": {...}
 *             }
 *           ]
 *         }
 *       ]
 *     }
 *   ]
 * }
 * ```
 *
 * Phase 2 변경사항:
 * - .docx 형식 지원 (ZIP + XML)
 * - DrawingElement 직렬화
 *
 * @see DocumentSerializer
 * @see Document
 */
class JsonDocumentSerializer : DocumentSerializer {

    /**
     * JSON 설정
     *
     * MVP Phase 1: Pretty print 활성화 (디버깅 용이)
     * Phase 2: 옵션으로 변경 가능 (파일 크기 vs 가독성)
     */
    private val json = Json {
        prettyPrint = true // 들여쓰기 및 줄바꿈 (가독성)
        ignoreUnknownKeys = true // 하위 호환성 (필드 추가 시)
        encodeDefaults = true // 기본값도 명시적으로 인코딩
    }

    override fun serialize(document: Document): ByteArray {
        return try {
            val jsonString = json.encodeToString(document)
            jsonString.toByteArray(Charsets.UTF_8)
        } catch (e: Exception) {
            throw SerializationException(
                "Failed to serialize document: ${document.id}",
                e
            )
        }
    }

    override fun deserialize(data: ByteArray): Document {
        return try {
            val jsonString = String(data, Charsets.UTF_8)
            val document = json.decodeFromString<Document>(jsonString)

            // 양방향 참조 복원
            restoreParentReferences(document)

            document
        } catch (e: SerializationException) {
            // 이미 SerializationException이면 재throw
            throw e
        } catch (e: Exception) {
            throw DeserializationException(
                "Failed to deserialize document",
                e
            )
        }
    }

    /**
     * 양방향 참조 복원
     *
     * Kotlinx Serialization은 @Transient 필드를 직렬화하지 않으므로,
     * 역직렬화 후 수동으로 부모 참조를 복원해야 합니다.
     *
     * 복원 순서:
     * 1. Section.parentDocument = Document
     * 2. Paragraph.parentSection = Section
     * 3. Run.parentParagraph = Paragraph
     *
     * @param document 역직렬화된 Document 객체
     */
    private fun restoreParentReferences(document: Document) {
        // Section → Document 참조 복원
        document.sections.forEach { section ->
            (section as? Section)?.let { s ->
                // Section의 private 필드인 parentDocument를 설정하기 위해
                // Document.addSection()을 사용하지 않고 직접 설정할 수 없으므로
                // reflection을 사용하거나 public setter를 제공해야 함
                // MVP 간소화: 이미 document.addSection()을 통해 추가되었다고 가정
                // 실제로는 역직렬화 시 리스트가 직접 생성되므로 참조가 null임

                // Reflection을 피하기 위해 재구성 방식 사용
                // 실제 구현에서는 Section의 parentDocument를 직접 설정
                setParentDocument(s, document)

                // Paragraph → Section 참조 복원
                s.paragraphs.forEach { paragraph ->
                    (paragraph as? Paragraph)?.let { p ->
                        setParentSection(p, s)

                        // Run → Paragraph 참조 복원
                        p.elements.forEach { element ->
                            (element as? Run)?.let { run ->
                                setParentParagraph(run, p)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Section의 parentDocument 설정
     *
     * Reflection을 사용하여 @Transient 필드를 설정합니다.
     * MVP 간소화: public var로 변경 가능하지만 API 안전성을 위해 private 유지
     */
    private fun setParentDocument(section: Section, document: Document) {
        try {
            val field = Section::class.java.getDeclaredField("parentDocument")
            field.isAccessible = true
            field.set(section, document)
        } catch (e: Exception) {
            // Reflection 실패 시 무시 (MVP에서는 치명적이지 않음)
            // Phase 2: 로깅 추가
        }
    }

    /**
     * Paragraph의 parentSection 설정
     */
    private fun setParentSection(paragraph: Paragraph, section: Section) {
        try {
            val field = Paragraph::class.java.getDeclaredField("parentSection")
            field.isAccessible = true
            field.set(paragraph, section)
        } catch (e: Exception) {
            // Reflection 실패 시 무시
        }
    }

    /**
     * Run의 parentParagraph 설정
     */
    private fun setParentParagraph(run: Run, paragraph: Paragraph) {
        try {
            val field = Run::class.java.getDeclaredField("parentParagraph")
            field.isAccessible = true
            field.set(run, paragraph)
        } catch (e: Exception) {
            // Reflection 실패 시 무시
        }
    }

    /**
     * JSON 포맷 확인 (디버깅용)
     *
     * 바이트 배열이 유효한 JSON인지 확인합니다.
     *
     * @param data JSON 바이트 배열
     * @return 유효한 JSON이면 true
     */
    fun isValidJson(data: ByteArray): Boolean {
        return try {
            val jsonString = String(data, Charsets.UTF_8)
            json.parseToJsonElement(jsonString)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * JSON 문자열로 직렬화 (디버깅용)
     *
     * 파일이 아닌 문자열로 직렬화합니다.
     * 로그 출력이나 디버깅 시 사용합니다.
     *
     * @param document 직렬화할 Document
     * @return JSON 문자열
     */
    fun serializeToString(document: Document): String {
        return try {
            json.encodeToString(document)
        } catch (e: Exception) {
            throw SerializationException("Failed to serialize document to string", e)
        }
    }

    /**
     * JSON 문자열에서 역직렬화 (디버깅용)
     *
     * @param jsonString JSON 문자열
     * @return Document 객체
     */
    fun deserializeFromString(jsonString: String): Document {
        return try {
            val document = json.decodeFromString<Document>(jsonString)
            restoreParentReferences(document)
            document
        } catch (e: Exception) {
            throw DeserializationException("Failed to deserialize document from string", e)
        }
    }
}
