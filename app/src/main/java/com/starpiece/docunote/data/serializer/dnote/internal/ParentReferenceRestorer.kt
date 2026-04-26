package com.starpiece.docunote.data.serializer.dnote.internal

import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.exception.DeserializationException

/**
 * Document 양방향 부모 참조 복원기 (역직렬화 후 호출).
 *
 * Kotlinx Serialization 은 `@Transient` 필드를 직렬화하지 않으므로,
 * 역직렬화 후 다음 5개 참조를 Reflection 으로 복원합니다:
 *
 * 1. [Section.parentDocument]
 * 2. [Paragraph.parentSection]
 * 3. [Run.parentParagraph]
 * 4. [ShapeElement.parentParagraph]
 * 5. [ImageElement.parentParagraph]
 *
 * 성능 최적화:
 * - Reflection [java.lang.reflect.Field] 는 lazy 캐싱 (반복 호출 시 오버헤드 최소화)
 * - 본 클래스는 stateless (instance state 없음) 이므로 단일 인스턴스 재사용 안전
 *
 * 본 이슈에서는 [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer]
 * 에서만 사용하며, [com.starpiece.docunote.data.serializer.JsonDocumentSerializer]
 * 의 동일 로직 통합은 DOCUNOTE-126에서 처리합니다.
 *
 * Phase 4 계획: 도메인에 setter 추가하여 Reflection 제거.
 *
 * @see com.starpiece.docunote.data.serializer.JsonDocumentSerializer Reflection 패턴 원본
 */
internal class ParentReferenceRestorer {

    /**
     * Document 의 모든 양방향 부모 참조를 복원합니다.
     *
     * 복원 순서 (계층 하향):
     * 1. Section → Document
     * 2. Paragraph → Section
     * 3. Run / ShapeElement / ImageElement → Paragraph
     *
     * @param document 역직렬화된 Document 객체
     * @throws DeserializationException Reflection 실패 시 (클래스 구조 변경, 보안 정책 등)
     */
    fun restore(document: Document) {
        document.sections.forEach { section ->
            setParentDocument(section, document)

            section.paragraphs.forEach { paragraph ->
                setParentSection(paragraph, section)

                paragraph.elements.forEach { element ->
                    when (element) {
                        is Run -> setParentParagraph(element, paragraph)
                        is ShapeElement -> setShapeParentParagraph(element, paragraph)
                        is ImageElement -> setImageParentParagraph(element, paragraph)
                        else -> {
                            // DrawingElement 등 parentParagraph가 없는 요소는 스킵
                        }
                    }
                }
            }
        }
    }

    /**
     * Section 의 parentDocument 설정 (Reflection 기반).
     *
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setParentDocument(section: Section, document: Document) {
        try {
            SECTION_PARENT_FIELD.set(section, document)
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Failed to restore parent document reference for section ${section.id}. " +
                    "Document structure may be corrupted.",
                e
            )
            throw DeserializationException(
                "Failed to restore parent document reference for section ${section.id}. " +
                    "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    /**
     * Paragraph 의 parentSection 설정 (Reflection 기반).
     *
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setParentSection(paragraph: Paragraph, section: Section) {
        try {
            PARAGRAPH_PARENT_FIELD.set(paragraph, section)
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Failed to restore parent section reference for paragraph ${paragraph.id}. " +
                    "Document structure may be corrupted.",
                e
            )
            throw DeserializationException(
                "Failed to restore parent section reference for paragraph ${paragraph.id}. " +
                    "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    /**
     * Run 의 parentParagraph 설정 (Reflection 기반).
     *
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setParentParagraph(run: Run, paragraph: Paragraph) {
        try {
            RUN_PARENT_FIELD.set(run, paragraph)
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Failed to restore parent paragraph reference for run ${run.id}. " +
                    "Document structure may be corrupted.",
                e
            )
            throw DeserializationException(
                "Failed to restore parent paragraph reference for run ${run.id}. " +
                    "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    /**
     * ShapeElement 의 parentParagraph 설정 (Reflection 기반).
     *
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setShapeParentParagraph(shape: ShapeElement, paragraph: Paragraph) {
        try {
            SHAPE_PARENT_FIELD.set(shape, paragraph)
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Failed to restore parent paragraph reference for shape ${shape.id}. " +
                    "Document structure may be corrupted.",
                e
            )
            throw DeserializationException(
                "Failed to restore parent paragraph reference for shape ${shape.id}. " +
                    "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    /**
     * ImageElement 의 parentParagraph 설정 (Reflection 기반).
     *
     * @throws DeserializationException Reflection 실패 시
     */
    private fun setImageParentParagraph(image: ImageElement, paragraph: Paragraph) {
        try {
            IMAGE_PARENT_FIELD.set(image, paragraph)
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Failed to restore parent paragraph reference for image ${image.id}. " +
                    "Document structure may be corrupted.",
                e
            )
            throw DeserializationException(
                "Failed to restore parent paragraph reference for image ${image.id}. " +
                    "This may indicate class structure changes or security policy restrictions.",
                e
            )
        }
    }

    companion object {
        private const val TAG = "ParentReferenceRestorer"

        /**
         * Reflection Field lazy 캐싱.
         *
         * 첫 호출 시 1회만 [Class.getDeclaredField] 수행하여 반복 오버헤드 제거.
         * `isAccessible = true` 도 캐싱 시점에 1회 설정.
         */
        private val SECTION_PARENT_FIELD by lazy {
            Section::class.java.getDeclaredField("parentDocument").apply { isAccessible = true }
        }

        private val PARAGRAPH_PARENT_FIELD by lazy {
            Paragraph::class.java.getDeclaredField("parentSection").apply { isAccessible = true }
        }

        private val RUN_PARENT_FIELD by lazy {
            Run::class.java.getDeclaredField("parentParagraph").apply { isAccessible = true }
        }

        private val SHAPE_PARENT_FIELD by lazy {
            ShapeElement::class.java.getDeclaredField("parentParagraph").apply { isAccessible = true }
        }

        private val IMAGE_PARENT_FIELD by lazy {
            ImageElement::class.java.getDeclaredField("parentParagraph").apply { isAccessible = true }
        }
    }
}
