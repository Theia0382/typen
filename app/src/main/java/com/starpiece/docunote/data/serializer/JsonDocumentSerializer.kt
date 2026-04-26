package com.starpiece.docunote.data.serializer

import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.SerializationException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.InputStream
import java.io.OutputStream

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
 * - Stream API 기반 (kotlinx.serialization 1.7.3 `encodeToStream`/`decodeFromStream` 사용,
 *   `@ExperimentalSerializationApi` 메서드 단위 opt-in)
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

    companion object {
        private const val TAG = "JsonDocumentSerializer"

        /**
         * Reflection Field 캐싱 (P1 최적화)
         *
         * getDeclaredField() 반복 호출을 방지하여 성능 최적화합니다.
         * - Field 조회 횟수: 45회 → 5회 (최초 1회만)
         * - Reflection 오버헤드: 90% 감소
         *
         * lazy initialization을 사용하여 최초 사용 시점에 초기화합니다.
         *
         * DOCUNOTE-22 Stage 4: ShapeElement, ImageElement parentParagraph 필드 캐싱 추가
         */
        private val SECTION_PARENT_FIELD by lazy {
            Section::class.java.getDeclaredField("parentDocument").apply {
                isAccessible = true
            }
        }

        private val PARAGRAPH_PARENT_FIELD by lazy {
            Paragraph::class.java.getDeclaredField("parentSection").apply {
                isAccessible = true
            }
        }

        private val RUN_PARENT_FIELD by lazy {
            Run::class.java.getDeclaredField("parentParagraph").apply {
                isAccessible = true
            }
        }

        /**
         * ShapeElement.parentParagraph Reflection 필드 캐시
         *
         * DOCUNOTE-22 Stage 4: 역직렬화 시 ShapeElement의 parentParagraph 복원을 위해 추가
         * 기존에는 Run만 복원하고 있었으나, ShapeElement도 parentParagraph를 가지므로 복원 필요
         */
        private val SHAPE_PARENT_FIELD by lazy {
            ShapeElement::class.java.getDeclaredField("parentParagraph").apply {
                isAccessible = true
            }
        }

        /**
         * ImageElement.parentParagraph Reflection 필드 캐시
         *
         * DOCUNOTE-22 Stage 4: 역직렬화 시 ImageElement의 parentParagraph 복원을 위해 추가
         */
        private val IMAGE_PARENT_FIELD by lazy {
            ImageElement::class.java.getDeclaredField("parentParagraph").apply {
                isAccessible = true
            }
        }
    }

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

    /**
     * Document를 JSON으로 직렬화하여 [output] 스트림에 기록합니다.
     *
     * 내부적으로 [kotlinx.serialization.json.Json.encodeToStream]을 사용해 UTF-8로
     * 인코딩하며, 중간 ByteArray를 생성하지 않아 큰 문서도 메모리 효율적으로 처리합니다.
     *
     * 자원 관리:
     * - [output] 스트림을 close 하지 않습니다 (인터페이스 계약).
     *
     * @param document 직렬화할 Document
     * @param output 직렬화 결과를 받을 OutputStream
     * @throws SerializationException kotlinx.serialization 실패 또는 도메인 무결성 오류
     * @throws java.io.IOException 스트림 쓰기 실패
     */
    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(document: Document, output: OutputStream) {
        try {
            json.encodeToStream(document, output)
        } catch (e: kotlinx.serialization.SerializationException) {
            throw SerializationException(
                "Failed to serialize document: ${document.id}",
                e
            )
        }
        // IOException은 그대로 전파 (인터페이스 계약)
    }

    /**
     * [input] 스트림에서 JSON을 읽어 Document로 역직렬화합니다.
     *
     * 내부적으로 [kotlinx.serialization.json.Json.decodeFromStream]을 사용해 UTF-8로
     * 디코딩한 뒤, [restoreParentReferences]로 양방향 부모 참조를 복원합니다.
     *
     * 자원 관리:
     * - [input] 스트림을 close 하지 않습니다 (인터페이스 계약).
     *
     * @param input JSON 데이터를 제공하는 InputStream
     * @return 복원된 Document
     * @throws DeserializationException JSON 파싱 실패, 무결성 손상, Reflection 실패 등
     * @throws java.io.IOException 스트림 읽기 실패
     */
    @OptIn(ExperimentalSerializationApi::class)
    override fun deserialize(input: InputStream): Document {
        return try {
            val document = json.decodeFromStream<Document>(input)

            // 양방향 참조 복원
            restoreParentReferences(document)

            document
        } catch (e: SerializationException) {
            // 도메인 SerializationException(restoreParentReferences 내부 등)은 그대로
            throw e
        } catch (e: DeserializationException) {
            // restoreParentReferences가 던진 예외는 그대로
            throw e
        } catch (e: kotlinx.serialization.SerializationException) {
            throw DeserializationException(
                "Failed to deserialize document",
                e
            )
        }
        // IOException은 그대로 전파 (인터페이스 계약)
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
     * 4. ShapeElement.parentParagraph = Paragraph (DOCUNOTE-22 Stage 4)
     * 5. ImageElement.parentParagraph = Paragraph (DOCUNOTE-22 Stage 4)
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

                        // ParagraphElement → Paragraph 참조 복원
                        // DOCUNOTE-22 Stage 4: Run뿐 아니라 ShapeElement, ImageElement도 복원
                        p.elements.forEach { element ->
                            when (element) {
                                is Run -> setParentParagraph(element, p)
                                is ShapeElement -> setShapeParentParagraph(element, p)
                                is ImageElement -> setImageParentParagraph(element, p)
                                else -> {
                                    // DrawingElement 등 parentParagraph가 없는 요소는 스킵
                                }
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
     * Reflection을 사용하여 private 필드에 부모 참조를 복원합니다.
     *
     * P1 최적화: 캐싱된 SECTION_PARENT_FIELD 사용
     * - Field 조회 제거 (companion object에서 캐싱됨)
     * - isAccessible 설정 제거 (이미 캐싱 시 설정됨)
     *
     * Phase 1 변경사항:
     * - Reflection 실패 시 로그 출력 및 예외 전파
     * - 데이터 무결성 보장 (Fail-Fast 원칙)
     *
     * Phase 4 계획:
     * - Reflection 제거, Section.setParentDocument() 공개 메서드 사용
     *
     * @throws DeserializationException Reflection 실패 시 (데이터 무결성 손상)
     */
    private fun setParentDocument(section: Section, document: Document) {
        try {
            SECTION_PARENT_FIELD.set(section, document)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore parent document reference for section ${section.id}. " +
                       "Document structure may be corrupted.", e)
            throw DeserializationException(
                "Failed to restore parent document reference for section ${section.id}. " +
                "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    /**
     * Paragraph의 parentSection 설정
     *
     * Reflection을 사용하여 private 필드에 부모 참조를 복원합니다.
     *
     * P1 최적화: 캐싱된 PARAGRAPH_PARENT_FIELD 사용
     *
     * Phase 1 변경사항:
     * - Reflection 실패 시 로그 출력 및 예외 전파
     *
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setParentSection(paragraph: Paragraph, section: Section) {
        try {
            PARAGRAPH_PARENT_FIELD.set(paragraph, section)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore parent section reference for paragraph ${paragraph.id}. " +
                       "Document structure may be corrupted.", e)
            throw DeserializationException(
                "Failed to restore parent section reference for paragraph ${paragraph.id}. " +
                "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    /**
     * Run의 parentParagraph 설정
     *
     * Reflection을 사용하여 private 필드에 부모 참조를 복원합니다.
     *
     * P1 최적화: 캐싱된 RUN_PARENT_FIELD 사용
     *
     * Phase 1 변경사항:
     * - Reflection 실패 시 로그 출력 및 예외 전파
     *
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setParentParagraph(run: Run, paragraph: Paragraph) {
        try {
            RUN_PARENT_FIELD.set(run, paragraph)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore parent paragraph reference for run ${run.id}. " +
                       "Document structure may be corrupted.", e)
            throw DeserializationException(
                "Failed to restore parent paragraph reference for run ${run.id}. " +
                "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    /**
     * ShapeElement의 parentParagraph 설정 (DOCUNOTE-22 Stage 4)
     *
     * Reflection을 사용하여 ShapeElement의 @Transient parentParagraph 필드를 복원합니다.
     * 캐싱된 SHAPE_PARENT_FIELD 사용하여 성능 최적화.
     *
     * @param shape 대상 ShapeElement
     * @param paragraph 부모 Paragraph
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setShapeParentParagraph(shape: ShapeElement, paragraph: Paragraph) {
        try {
            SHAPE_PARENT_FIELD.set(shape, paragraph)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore parent paragraph reference for shape ${shape.id}. " +
                       "Document structure may be corrupted.", e)
            throw DeserializationException(
                "Failed to restore parent paragraph reference for shape ${shape.id}. " +
                "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    /**
     * ImageElement의 parentParagraph 설정 (DOCUNOTE-22 Stage 4)
     *
     * Reflection을 사용하여 ImageElement의 @Transient parentParagraph 필드를 복원합니다.
     * 캐싱된 IMAGE_PARENT_FIELD 사용하여 성능 최적화.
     *
     * @param image 대상 ImageElement
     * @param paragraph 부모 Paragraph
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setImageParentParagraph(image: ImageElement, paragraph: Paragraph) {
        try {
            IMAGE_PARENT_FIELD.set(image, paragraph)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore parent paragraph reference for image ${image.id}. " +
                       "Document structure may be corrupted.", e)
            throw DeserializationException(
                "Failed to restore parent paragraph reference for image ${image.id}. " +
                "This may indicate class structure changes or security policy restrictions.",
                e
            )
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
