package com.starpiece.docunote.data.serializer

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.SerializationException

/**
 * Document 직렬화/역직렬화 인터페이스
 *
 * Document 객체와 파일 형식 간의 변환을 추상화합니다.
 *
 * MVP Phase 1 구현:
 * - JsonDocumentSerializer: JSON 형식 직렬화 (Kotlinx Serialization 사용)
 *
 * Phase 2 추가:
 * - DocxDocumentSerializer: .docx 형식 직렬화 (ISO/IEC 29500 준수)
 *
 * Phase 3 추가:
 * - BinaryDocumentSerializer: 바이너리 형식 (성능 최적화)
 * - CompressedDocumentSerializer: 압축된 JSON 형식
 *
 * 직렬화 형식 선택 기준:
 * - MVP: JSON (단순성, 디버깅 용이성)
 * - Phase 2: .docx (호환성, 표준 준수)
 * - Phase 3: Binary (성능, 파일 크기)
 *
 * @see Document
 * @see com.starpiece.docunote.data.serializer.JsonDocumentSerializer
 */
interface DocumentSerializer {

    /**
     * Document를 바이트 배열로 직렬화
     *
     * Document 객체를 파일에 저장할 수 있는 바이트 배열로 변환합니다.
     * MVP Phase 1에서는 JSON 형식으로 직렬화합니다.
     *
     * 직렬화 과정:
     * 1. Document 객체 순회
     * 2. JSON 형식으로 변환 (Kotlinx Serialization)
     * 3. UTF-8 바이트 배열로 인코딩
     *
     * @param document 직렬화할 Document 객체
     * @return 직렬화된 데이터 (바이트 배열)
     * @throws SerializationException 직렬화 실패 시
     *
     * 예시:
     * ```kotlin
     * val document = Document.createEmpty()
     * try {
     *     val data = serializer.serialize(document)
     *     // data를 파일로 저장
     * } catch (e: SerializationException) {
     *     // 직렬화 실패 처리
     * }
     * ```
     */
    @Throws(SerializationException::class)
    fun serialize(document: Document): ByteArray

    /**
     * 바이트 배열을 Document로 역직렬화
     *
     * 파일에서 읽은 바이트 배열을 Document 객체로 변환합니다.
     * MVP Phase 1에서는 JSON 형식을 역직렬화합니다.
     *
     * 역직렬화 과정:
     * 1. 바이트 배열을 UTF-8 문자열로 디코딩
     * 2. JSON 파싱 (Kotlinx Serialization)
     * 3. Document 객체 생성
     * 4. 양방향 참조 복원 (parentDocument, parentSection 등)
     *
     * @param data 직렬화된 데이터 (바이트 배열)
     * @return Document 객체
     * @throws DeserializationException 역직렬화 실패 시
     *
     * 예시:
     * ```kotlin
     * val data = fileManager.readFile("/path/to/document.json")
     * try {
     *     val document = serializer.deserialize(data)
     *     // 로드 성공
     * } catch (e: DeserializationException) {
     *     // 역직렬화 실패 처리 (파일 손상 등)
     * }
     * ```
     */
    @Throws(DeserializationException::class)
    fun deserialize(data: ByteArray): Document
}
